/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.tricked.solidverdant.data.local.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta WHERE organizationId = :orgId")
    suspend fun get(orgId: String): SyncMetaEntity?

    /** Reactive freshness for an org, for the sync-center screen (#33). Emits NULL until first sync. */
    @Query("SELECT * FROM sync_meta WHERE organizationId = :orgId")
    fun observe(orgId: String): Flow<SyncMetaEntity?>

    @Upsert
    suspend fun upsert(meta: SyncMetaEntity)

    @Query(
        "INSERT INTO sync_meta (organizationId, lastFullSyncAtMs, lastPushAtMs) " +
            "VALUES (:orgId, :lastFullSyncAtMs, :lastPushAtMs)",
    )
    suspend fun insert(orgId: String, lastFullSyncAtMs: Long, lastPushAtMs: Long?)

    @Query("UPDATE sync_meta SET lastFullSyncAtMs = :ts WHERE organizationId = :orgId")
    suspend fun updateFullSyncAt(orgId: String, ts: Long): Int

    @Query("UPDATE sync_meta SET lastPushAtMs = :ts WHERE organizationId = :orgId")
    suspend fun updatePushAt(orgId: String, ts: Long): Int

    /** Preserve the last push timestamp, or leave it null on the first pull. */
    @Transaction
    suspend fun stampFullSync(orgId: String, ts: Long) {
        if (updateFullSyncAt(orgId, ts) == 0) {
            insert(orgId, lastFullSyncAtMs = ts, lastPushAtMs = null)
        }
    }

    /** Preserve the last full sync timestamp, or use zero if no pull has happened yet. */
    @Transaction
    suspend fun stampPush(orgId: String, ts: Long) {
        if (updatePushAt(orgId, ts) == 0) {
            insert(orgId, lastFullSyncAtMs = 0L, lastPushAtMs = ts)
        }
    }
}
