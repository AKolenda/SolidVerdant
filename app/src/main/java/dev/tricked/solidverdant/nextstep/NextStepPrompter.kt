/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.nextstep

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.tricked.solidverdant.data.local.SettingsDataStore
import dev.tricked.solidverdant.data.local.db.CatalogDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val RECENT_ENTRY_LIMIT = 32

/**
 * Asks, after a timer on a shop calendar part stops, what happens to the part next.
 *
 * With the app on screen the question is the in-app sheet ([prompt]); otherwise, as after a stop
 * from the tile or the notification, it is a notification with the choices as actions. Looking the
 * part up needs the calendar, so a stop made offline or in the background is looked up by
 * [NextStepLookupWorker] once the network is there. An answer is sent by [NextStepApplyWorker],
 * which keeps retrying through a lost connection and reports a refusal.
 *
 * Nothing is changed on the calendar without a tap, and dismissing leaves the part as it was.
 */
@Singleton
class NextStepPrompter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsDataStore,
    private val catalogDao: CatalogDao,
    private val client: ShopCalendarClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _prompt = MutableStateFlow<NextStepPrompt?>(null)
    private val recentEntryIds = LinkedHashSet<String>()

    /** The question the app shows as a sheet, or null when there is none. */
    val prompt: StateFlow<NextStepPrompt?> = _prompt.asStateFlow()

    @Volatile
    var isUiVisible: Boolean = false
        private set

    init {
        // Created from Application.onCreate, before any receiver, service or tile can stop a timer.
        StoppedEntries.listener = ::onStopped
    }

    fun setUiVisible(visible: Boolean) {
        isUiVisible = visible
    }

    internal fun onStopped(stopped: StoppedEntry) {
        // A stop can be reported twice, for example when the UI resolves a retired local id.
        synchronized(recentEntryIds) {
            if (!recentEntryIds.add(stopped.entryId)) return
            if (recentEntryIds.size > RECENT_ENTRY_LIMIT) recentEntryIds.remove(recentEntryIds.first())
        }
        if (!isUiVisible) {
            NextStepLookupWorker.enqueue(context, stopped)
            return
        }
        scope.launch {
            val prompt = try {
                buildPrompt(stopped)
            } catch (e: IOException) {
                Timber.d(e, "Shop calendar unreachable after a stop; looking the part up later")
                NextStepLookupWorker.enqueue(context, stopped)
                return@launch
            }
            prompt?.let(::deliver)
        }
    }

    /**
     * The question for a stopped entry, or null when the prompt is off, the project is on no
     * calendar part, or the part has nothing left to decide. Throws [IOException] when the calendar
     * cannot be reached.
     */
    suspend fun buildPrompt(stopped: StoppedEntry): NextStepPrompt? {
        if (!settings.nextStepEnabled.first()) return null
        val baseUrl = settings.shopCalendarUrl.first()
        if (ShopCalendarClient.parseBaseUrl(baseUrl) == null) return null
        val part = client.findPart(baseUrl, stopped.projectId) ?: return null
        val taskName = stopped.taskId?.let { catalogDao.getTaskName(it) }
        val choices = NextStepRules.choicesFor(part, taskName)
        if (choices.isEmpty()) return null
        return NextStepPrompt(stopped.entryId, part, choices)
    }

    /** Shows [prompt] as the sheet while the app is on screen, otherwise as a notification. */
    fun deliver(prompt: NextStepPrompt) {
        if (isUiVisible) {
            _prompt.value = prompt
        } else {
            NextStepNotifications.showPrompt(context, prompt)
        }
    }

    fun choose(prompt: NextStepPrompt, choice: NextStepChoice) {
        _prompt.compareAndSet(prompt, null)
        scope.launch {
            NextStepApplyWorker.enqueue(
                context = context,
                baseUrl = settings.shopCalendarUrl.first(),
                eventId = prompt.part.eventId,
                itemId = prompt.part.itemId,
                partNumber = prompt.part.partNumber,
                change = choice.change,
                idempotencyKey = newIdempotencyKey(),
            )
        }
    }

    fun dismiss(prompt: NextStepPrompt) {
        _prompt.compareAndSet(prompt, null)
    }

    companion object {
        /** One key per answer, kept across retries so the calendar applies it once. */
        fun newIdempotencyKey(): String = "solidverdant:${UUID.randomUUID()}"
    }
}
