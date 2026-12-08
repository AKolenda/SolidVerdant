/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.nextstep

import dev.tricked.solidverdant.data.model.TimeEntry
import dev.tricked.solidverdant.data.model.TimeEntryType

/** A work entry that just stopped on a project, the only kind a calendar part can be linked to. */
data class StoppedEntry(val entryId: String, val projectId: String, val taskId: String?, val stoppedAtMs: Long)

/**
 * Where every stop path reports a stopped entry: Track, Review and the widget stop through
 * `TimeEntryRepository`, which publishes after its Room commit; the Quick Settings tile and the
 * tracking notification stop on the server directly and publish once it answers. The sync upload
 * of a queued stop does not publish, so a stop made offline is asked about once, not again later.
 *
 * It is a process-wide hook rather than an injected collaborator because those stops also run in
 * receivers and services started without any UI. [NextStepPrompter] installs the listener from
 * `Application.onCreate`, which runs before any of them, and synchronously, so no stop is missed
 * the way an early emission into a not-yet-collected flow would be.
 */
object StoppedEntries {
    @Volatile
    var listener: ((StoppedEntry) -> Unit)? = null

    fun publish(entry: TimeEntry, nowMs: Long = System.currentTimeMillis()) {
        if (entry.type != TimeEntryType.WORK) return
        val projectId = entry.projectId?.takeIf { it.isNotBlank() } ?: return
        listener?.invoke(StoppedEntry(entry.id, projectId, entry.taskId?.takeIf { it.isNotBlank() }, nowMs))
    }
}
