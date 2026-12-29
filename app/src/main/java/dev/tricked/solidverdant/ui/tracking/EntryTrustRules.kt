/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.ui.tracking

import dev.tricked.solidverdant.data.model.Client
import dev.tricked.solidverdant.data.model.Project
import dev.tricked.solidverdant.data.model.Task
import dev.tricked.solidverdant.data.model.TimeEntry
import dev.tricked.solidverdant.data.repository.TimeEntryRepository
import dev.tricked.solidverdant.domain.time.isBreakTimeEntry
import dev.tricked.solidverdant.domain.time.isRunningTimeEntry
import dev.tricked.solidverdant.domain.time.resolveTimeEntryInterval
import dev.tricked.solidverdant.domain.time.timeEntryOverlapsLocalDateRange
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.PriorityQueue

data class HistoryFilter(
    val query: String = "",
    val billable: Boolean? = null,
    val projectId: String? = null,
    val clientId: String? = null,
    val taskId: String? = null,
    val tagId: String? = null,
    val runningOnly: Boolean = false,
    val missingProjectOnly: Boolean = false,
    val missingDescriptionOnly: Boolean = false,
    val needsCategorization: Boolean = false,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val syncStatus: TimeEntryRepository.EntrySyncStatus? = null,
)

/** Deterministic, local checks. Server policy remains authoritative. */
object EntryTrustRules {
    fun overlapCount(entries: List<TimeEntry>, now: Instant = Instant.now()): Int =
        entries.groupBy { it.organizationId }.values.sumOf { organizationEntries ->
            val intervals = organizationEntries.mapNotNull { entry ->
                resolveTimeEntryInterval(entry, now)
            }.sortedBy { it.first }
            val activeEnds = PriorityQueue<Instant>()
            var count = 0
            intervals.forEach { (start, end) ->
                while (activeEnds.peek()?.let { !it.isAfter(start) } == true) activeEnds.poll()
                count += activeEnds.size
                activeEnds += end
            }
            count
        }

    fun overlaps(first: TimeEntry, second: TimeEntry, now: Instant = Instant.now()): Boolean {
        if (first.organizationId != second.organizationId ||
            first.id == second.id ||
            isBreakTimeEntry(first) ||
            isBreakTimeEntry(second)
        ) {
            return false
        }
        val (firstStart, firstEnd) = resolveTimeEntryInterval(first, now) ?: return false
        val (secondStart, secondEnd) = resolveTimeEntryInterval(second, now) ?: return false
        return firstStart < secondEnd && secondStart < firstEnd
    }

    fun isLongRunning(entry: TimeEntry, threshold: Duration, now: Instant = Instant.now()): Boolean {
        if (!isRunningTimeEntry(entry) || threshold.isNegative || threshold.isZero) return false
        val start = entry.start.toInstantOrNull() ?: return false
        return Duration.between(start, now) >= threshold
    }

    fun filter(
        entries: List<TimeEntry>,
        filter: HistoryFilter,
        projects: List<Project>,
        tasks: List<Task>,
        clients: List<Client> = emptyList(),
        syncOperations: List<TimeEntryRepository.SyncOperation> = emptyList(),
        zone: ZoneId,
        now: Instant = Instant.now(),
    ): List<TimeEntry> {
        if (filter == HistoryFilter()) return entries

        val query = filter.query.trim()
        val projectsById = if (query.isNotEmpty() || filter.clientId != null) projects.associateBy { it.id } else null
        val tasksById = if (query.isNotEmpty()) tasks.associateBy { it.id } else emptyMap()
        val clientsById = if (query.isNotEmpty()) clients.associateBy { it.id } else emptyMap()
        // History uses the last operation for each entry, even if an earlier status was more severe.
        val lastOperationByEntryId = if (filter.syncStatus != null) syncOperations.associateBy { it.entryId } else emptyMap()

        fun String?.matchesQuery() = this?.contains(query, ignoreCase = true) == true

        return entries.filter { entry ->
            val project = projectsById?.get(entry.projectId)
            val matchesSearch = query.isEmpty() ||
                entry.description.matchesQuery() ||
                project?.name.matchesQuery() ||
                tasksById[entry.taskId]?.name.matchesQuery() ||
                clientsById[project?.clientId]?.name.matchesQuery() ||
                entry.tags.any { it.name.matchesQuery() }
            matchesSearch &&
                (filter.billable == null || entry.billable == filter.billable) &&
                (filter.projectId == null || entry.projectId == filter.projectId) &&
                (filter.clientId == null || project?.clientId == filter.clientId) &&
                (filter.taskId == null || entry.taskId == filter.taskId) &&
                (filter.tagId == null || entry.tags.any { it.id == filter.tagId }) &&
                (!filter.runningOnly || isRunningTimeEntry(entry)) &&
                (!filter.missingProjectOnly || entry.projectId == null) &&
                (!filter.missingDescriptionOnly || entry.description.isNullOrBlank()) &&
                (!filter.needsCategorization || entry.projectId == null || entry.description.isNullOrBlank()) &&
                timeEntryOverlapsLocalDateRange(
                    entry = entry,
                    startDate = filter.startDate,
                    endDate = filter.endDate,
                    zone = zone,
                    now = now,
                ) &&
                (filter.syncStatus == null || lastOperationByEntryId[entry.id]?.status == filter.syncStatus)
        }
    }

    private fun String.toInstantOrNull(): Instant? = runCatching { Instant.parse(this) }.getOrNull()
}
