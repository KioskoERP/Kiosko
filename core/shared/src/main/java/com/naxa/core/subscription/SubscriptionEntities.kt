package com.naxa.core.subscription

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.ColumnInfo
import java.time.Instant

@Entity(tableName = "subscription_access_snapshot", indices = [androidx.room.Index(value = ["subscription_id"])])
data class SubscriptionAccessSnapshotEntity(
    @androidx.room.PrimaryKey @ColumnInfo(name = "app_key") val appKey: String,
    @ColumnInfo(name = "subscription_id") val subscriptionId: String,
    val status: String,
    @ColumnInfo(name = "starts_at_epoch_ms") val startsAtEpochMs: Long,
    @ColumnInfo(name = "expires_at_epoch_ms") val expiresAtEpochMs: Long,
    @ColumnInfo(name = "grace_days") val graceDays: Int,
    @ColumnInfo(name = "capture_limit_days") val captureLimitDays: Int = 60,
    @ColumnInfo(name = "provisional_access_until_epoch_ms") val provisionalAccessUntilEpochMs: Long? = null,
    @ColumnInfo(name = "last_observed_wall_ms") val lastObservedWallMs: Long?,
    @ColumnInfo(name = "refreshed_at_epoch_ms") val refreshedAtEpochMs: Long,
) {
    fun toSnapshot(): SubscriptionSnapshot = SubscriptionSnapshot(
        subscriptionId = subscriptionId,
        appKey = appKey,
        status = SubscriptionStatus.valueOf(status.uppercase()),
        startsAt = Instant.ofEpochMilli(startsAtEpochMs),
        expiresAt = Instant.ofEpochMilli(expiresAtEpochMs),
        graceDays = graceDays,
        captureLimitDays = captureLimitDays,
        provisionalAccessUntil = provisionalAccessUntilEpochMs?.let(Instant::ofEpochMilli),
    )
}

@Dao
interface SubscriptionAccessSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(snapshot: SubscriptionAccessSnapshotEntity)

    @Query("SELECT * FROM subscription_access_snapshot WHERE app_key=:appKey LIMIT 1")
    fun get(appKey: String): SubscriptionAccessSnapshotEntity?

    @Query("UPDATE subscription_access_snapshot SET last_observed_wall_ms = CASE WHEN last_observed_wall_ms IS NULL OR last_observed_wall_ms < :wallMs THEN :wallMs ELSE last_observed_wall_ms END WHERE app_key=:appKey")
    fun advanceWallClockHighWater(appKey: String, wallMs: Long)

    @Query("DELETE FROM subscription_access_snapshot WHERE app_key=:appKey")
    fun clear(appKey: String)
}

object SubscriptionAccessRuntime {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, SubscriptionAccessDecision>()

    /** Install the fail-closed in-memory gate. Refresh it from a background thread after auth/snapshot sync. */
    fun install(appKey: String) {
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        SubscriptionRuntimeGate.decisionProvider = { cache[appKey] }
    }

    /** Room access must occur on an IO/background thread; this method advances the persistent clock guard. */
    fun refresh(database: com.naxa.core.offline.KioskoOfflineDatabase, appKey: String, nowMs: Long = System.currentTimeMillis()) {
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        val dao = database.subscriptionAccessSnapshotDao()
        val row = dao.get(appKey)
        if (row == null) {
            cache.remove(appKey)
            return
        }
        val previous = row.lastObservedWallMs?.let(Instant::ofEpochMilli)
        cache[appKey] = SubscriptionAccessPolicy.evaluate(row.toSnapshot(), Instant.ofEpochMilli(nowMs), previous)
        dao.advanceWallClockHighWater(appKey, nowMs)
    }

    fun clear() { cache.clear(); SubscriptionRuntimeGate.decisionProvider = null }
}

object LocalCapturePolicy {
    fun canCapture(snapshot: SubscriptionSnapshot, now: Instant, lastObservedWallClock: Instant? = null): Boolean =
        SubscriptionAccessPolicy.evaluate(snapshot, now, lastObservedWallClock).canCaptureLocally

    fun absenceCounterLabel(count: Long): String {
        require(count >= 0)
        return count.toString()
    }
}
