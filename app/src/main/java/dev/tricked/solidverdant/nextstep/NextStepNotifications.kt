/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.nextstep

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import dev.tricked.solidverdant.MainActivity
import dev.tricked.solidverdant.R
import kotlinx.serialization.json.Json
import timber.log.Timber

/**
 * The prompt as a notification, for a stop made away from the app, and the report of an answer the
 * calendar did not take. Android shows at most three actions, which is as many choices as a part
 * ever has; swiping the prompt away is "not yet".
 */
object NextStepNotifications {
    private const val CHANNEL_ID = "next_step"
    private const val FAILURE_NOTIFICATION_ID = 3002
    private const val PROMPT_ID_BASE = 10_000
    private const val PROMPT_ID_SPAN = 0xFFFF
    private const val MAX_ACTIONS = 3
    private const val REQ_OPEN_APP = 30
    private const val REQ_OPEN_CALENDAR = 31

    /** One notification per stopped entry, so a second stop never replaces the first question. */
    fun promptNotificationId(entryId: String): Int = PROMPT_ID_BASE + (entryId.hashCode() and PROMPT_ID_SPAN)

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.next_step_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.next_step_channel_description) }
        manager.createNotificationChannel(channel)
    }

    fun showPrompt(context: Context, prompt: NextStepPrompt) {
        ensureChannel(context)
        val resources = context.resources
        val part = prompt.part
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(NextStepText.title(resources, part))
            .setContentText(NextStepText.jobLine(resources, part))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            // Part numbers and customers are work data; keep them off the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_timer)
                    .setContentTitle(resources.getString(R.string.next_step_title_unnamed))
                    .build(),
            )
        val notificationId = promptNotificationId(prompt.entryId)
        prompt.choices.take(MAX_ACTIONS).forEachIndexed { index, choice ->
            builder.addAction(
                R.drawable.ic_timer,
                NextStepText.choice(resources, choice),
                // Distinct per prompt and choice, so posting one prompt never rewrites another's actions.
                choiceIntent(context, prompt, choice, requestCode = notificationId * MAX_ACTIONS + index),
            )
        }
        notify(context, notificationId, builder)
    }

    fun showFailure(context: Context, partNumber: String, reason: String?, baseUrl: String) {
        ensureChannel(context)
        val title = if (partNumber.isBlank()) {
            context.getString(R.string.next_step_failed_title_unnamed)
        } else {
            context.getString(R.string.next_step_failed_title, partNumber)
        }
        val body = reason?.takeIf { it.isNotBlank() } ?: context.getString(R.string.next_step_failed_text)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openCalendarIntent(context, baseUrl) ?: openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        notify(context, FAILURE_NOTIFICATION_ID, builder)
    }

    fun cancelPrompt(context: Context, entryId: String) {
        NotificationManagerCompat.from(context).cancel(promptNotificationId(entryId))
    }

    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: SecurityException) {
            Timber.w(e, "Next-step notification suppressed: notification permission missing")
        }
    }

    private fun choiceIntent(context: Context, prompt: NextStepPrompt, choice: NextStepChoice, requestCode: Int): PendingIntent {
        val part = prompt.part
        val intent = Intent(context, NextStepActionReceiver::class.java).apply {
            action = NextStepActionReceiver.ACTION_CHOOSE
            putExtra(NextStepActionReceiver.EXTRA_ENTRY_ID, prompt.entryId)
            putExtra(NextStepActionReceiver.EXTRA_BASE_URL, prompt.baseUrl)
            putExtra(NextStepActionReceiver.EXTRA_EVENT_ID, part.eventId)
            putExtra(NextStepActionReceiver.EXTRA_ITEM_ID, part.itemId)
            putExtra(NextStepActionReceiver.EXTRA_PART_NUMBER, part.partNumber)
            putExtra(NextStepActionReceiver.EXTRA_CHANGE, Json.encodeToString(NextStepChange.serializer(), choice.change))
            // Fixed now, so pressing the action twice still changes the part once.
            putExtra(NextStepActionReceiver.EXTRA_IDEMPOTENCY_KEY, NextStepPrompter.newIdempotencyKey())
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQ_OPEN_APP,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openCalendarIntent(context: Context, baseUrl: String): PendingIntent? {
        val base = ShopCalendarClient.parseBaseUrl(baseUrl) ?: return null
        val calendar = base.newBuilder().addPathSegment("calendar").build().toString().toUri()
        return PendingIntent.getActivity(
            context,
            REQ_OPEN_CALENDAR,
            Intent(Intent.ACTION_VIEW, calendar).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
