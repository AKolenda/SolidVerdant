/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.nextstep

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.tricked.solidverdant.data.local.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** Sends the choice tapped on the prompt notification, then clears the prompt. */
@AndroidEntryPoint
class NextStepActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var settingsDataStore: SettingsDataStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CHOOSE) return
        val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        val key = intent.getStringExtra(EXTRA_IDEMPOTENCY_KEY)
        val change = intent.getStringExtra(EXTRA_CHANGE)
            ?.let { runCatching { Json.decodeFromString(NextStepChange.serializer(), it) }.getOrNull() }
        NextStepNotifications.cancelPrompt(context)
        if (eventId < 0 || itemId < 0 || key == null || change == null) return

        val pendingResult = goAsync()
        scope.launch {
            try {
                NextStepApplyWorker.enqueue(
                    context = context,
                    baseUrl = settingsDataStore.shopCalendarUrl.first(),
                    eventId = eventId,
                    itemId = itemId,
                    partNumber = intent.getStringExtra(EXTRA_PART_NUMBER).orEmpty(),
                    change = change,
                    idempotencyKey = key,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CHOOSE = "dev.tricked.solidverdant.nextstep.CHOOSE"
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_PART_NUMBER = "part_number"
        const val EXTRA_CHANGE = "change"
        const val EXTRA_IDEMPOTENCY_KEY = "idempotency_key"
    }
}
