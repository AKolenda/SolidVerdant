/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.e2e.flows

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dev.tricked.solidverdant.data.local.db.SyncState
import dev.tricked.solidverdant.data.repository.TimeEntryRepository
import dev.tricked.solidverdant.data.repository.TimeEntryRepository.EntrySyncStatus
import dev.tricked.solidverdant.e2e.E2eFixture
import dev.tricked.solidverdant.e2e.E2eRule
import dev.tricked.solidverdant.e2e.robots.TrackRobot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PullConflictE2eTest {
    @get:Rule
    val e2e = E2eRule(this)

    @Inject
    lateinit var repository: TimeEntryRepository

    @Test
    fun pulls_clear_only_conflicting_writes_even_when_the_server_copy_is_unchanged() {
        e2e.requireMockBackend()
        val original = e2e.completedFixtureEntry()
        val other = e2e.completedFixtureEntry("other", start = Instant.parse(original.start).minusSeconds(7_200))
        val fixture = e2e.prepare(E2eFixture.Completed(original))
        val pending = e2e.createOnServer(other)
        val id = requireNotNull(fixture.serverId)
        val pendingId = requireNotNull(pending.serverId)
        val org = e2e.session.organizationId
        // Await the real pull itself. The history container can mount before any rows arrive.
        runBlocking { repository.refreshAll(org, e2e.session.membershipId).getOrThrow() }
        e2e.awaitLocalEntry(id, 15_000L) { it.syncState == SyncState.SYNCED }
        e2e.awaitLocalEntry(pendingId, 15_000L) { it.syncState == SyncState.SYNCED }

        runBlocking {
            repository.updateEntry(original.copy(id = id, description = "Local"), emptyList())
            repository.updateEntry(other.copy(id = pendingId, description = "Pending"), emptyList())
        }
        e2e.updateOnServer(original.id) { it.copy(description = "Remote") }

        fun pullAndCheck() = runBlocking {
            repository.refreshAll(org, e2e.session.membershipId).getOrThrow()
            val operations = repository.observeSyncOperations(org).first()
            assertEquals(
                mapOf(id to EntrySyncStatus.CONFLICT, pendingId to EntrySyncStatus.PENDING),
                operations.associate { it.entryId to it.status },
            )
        }

        pullAndCheck()
        // A queued failure would hide an existing conflict in Review, even without a snapshot write.
        e2e.seedFailedSync(id)
        pullAndCheck()
        assertTrue(e2e.localEntry(fixture)?.description == "Local")
        assertTrue(e2e.serverSnapshot().entry(fixture)?.description == "Remote")

        e2e.launchApp()
        TrackRobot(e2e.composeRule).waitForHistory().assertEntryVisible("Local")
    }
}
