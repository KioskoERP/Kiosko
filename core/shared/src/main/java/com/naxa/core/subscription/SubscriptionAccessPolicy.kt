package com.naxa.core.subscription

import java.time.Duration
import java.time.Instant
import kotlin.math.max

/** Status values intentionally match public.subscriptions.status. */
enum class SubscriptionStatus { PENDING, TRIALING, ACTIVE, PAST_DUE, EXPIRED, CANCELLED, SUSPENDED }
enum class SubscriptionAccessState { NOT_STARTED, ACTIVE, GRACE_PERIOD, PROVISIONAL_ACCESS, PAYMENT_BLOCKED, SUSPENDED, CLOCK_ROLLBACK }

data class SubscriptionSnapshot(
    val subscriptionId: String,
    val appKey: String,
    val status: SubscriptionStatus,
    val startsAt: Instant,
    val expiresAt: Instant,
    /** Server-configured subscriptions.grace_days. Never infer this from the plan tier. */
    val graceDays: Int,
    val captureLimitDays: Int = 60,
    /** Server-issued one-time temporary grant; null when not granted or expired. */
    val provisionalAccessUntil: Instant? = null,
) {
    init {
        require(subscriptionId.isNotBlank())
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        require(graceDays in 0..90)
        require(captureLimitDays in 0..60)
        require(!expiresAt.isBefore(startsAt))
    }
}

data class SubscriptionAccessDecision(
    val state: SubscriptionAccessState,
    val canUseDashboard: Boolean,
    val canSynchronize: Boolean,
    val canReceiveBusinessNotifications: Boolean,
    val canCaptureLocally: Boolean,
    val graceDeadline: Instant,
    val captureDeadline: Instant,
) {
    val isAllowed: Boolean get() = canUseDashboard
}

object SubscriptionAccessPolicy {
    private val fiveMinutes: Duration = Duration.ofMinutes(5)
    private val allowedStatuses = setOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIALING, SubscriptionStatus.PAST_DUE, SubscriptionStatus.EXPIRED)

    fun evaluate(
        snapshot: SubscriptionSnapshot,
        now: Instant,
        lastObservedWallClock: Instant? = null,
    ): SubscriptionAccessDecision {
        val graceDeadline = snapshot.expiresAt.plus(Duration.ofDays(snapshot.graceDays.toLong()))
        val captureDeadline = snapshot.expiresAt.plus(Duration.ofDays(snapshot.captureLimitDays.toLong()))
        var capture = snapshot.status in setOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.TRIALING, SubscriptionStatus.PAST_DUE, SubscriptionStatus.EXPIRED)
            && !now.isBefore(snapshot.startsAt) && !now.isAfter(captureDeadline)
        val state = when {
            lastObservedWallClock != null && now.isBefore(lastObservedWallClock.minus(fiveMinutes)) ->
                SubscriptionAccessState.CLOCK_ROLLBACK
            snapshot.status == SubscriptionStatus.SUSPENDED -> SubscriptionAccessState.SUSPENDED
            snapshot.status !in allowedStatuses -> SubscriptionAccessState.PAYMENT_BLOCKED
            now.isBefore(snapshot.startsAt) -> SubscriptionAccessState.NOT_STARTED
            !now.isAfter(snapshot.expiresAt) -> SubscriptionAccessState.ACTIVE
            // SQL predicate is inclusive: expires_at + grace_days >= p_at.
            !now.isAfter(graceDeadline) -> SubscriptionAccessState.GRACE_PERIOD
            snapshot.provisionalAccessUntil != null && !now.isAfter(snapshot.provisionalAccessUntil) -> SubscriptionAccessState.PROVISIONAL_ACCESS
            else -> SubscriptionAccessState.PAYMENT_BLOCKED
        }
        if (state == SubscriptionAccessState.CLOCK_ROLLBACK) capture = false
        val allowed = state == SubscriptionAccessState.ACTIVE || state == SubscriptionAccessState.GRACE_PERIOD || state == SubscriptionAccessState.PROVISIONAL_ACCESS
        return SubscriptionAccessDecision(
            state = state,
            canUseDashboard = allowed,
            canSynchronize = allowed,
            canReceiveBusinessNotifications = allowed,
            canCaptureLocally = capture,
            graceDeadline = graceDeadline,
            captureDeadline = captureDeadline,
        )
    }
}

/** Central fail-closed hook used by the sync and FCM workers after the authenticated app installs a snapshot provider. */
object SubscriptionRuntimeGate {
    @Volatile var decisionProvider: (() -> SubscriptionAccessDecision?)? = null

    fun currentDecision(): SubscriptionAccessDecision? = decisionProvider?.invoke()
    fun canSynchronize(): Boolean = currentDecision()?.canSynchronize ?: false
    fun canReceiveBusinessNotifications(): Boolean = currentDecision()?.canReceiveBusinessNotifications ?: false
}
