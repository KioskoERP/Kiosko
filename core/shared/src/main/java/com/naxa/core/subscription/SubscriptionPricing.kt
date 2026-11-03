package com.naxa.core.subscription

import java.security.SecureRandom
import java.time.Duration
import java.time.Instant

object SubscriptionPricing {
    fun planPriceXaf(monthlyPriceXaf: Long, months: Int): Long {
        require(monthlyPriceXaf > 0) { "Monthly price must be positive" }
        return when (months) {
            1 -> monthlyPriceXaf
            3 -> Math.multiplyExact(Math.multiplyExact(monthlyPriceXaf, 3L), 90L)
                .div(100L).div(100L).times(100L)
            6 -> Math.multiplyExact(monthlyPriceXaf, 5L)
            12 -> Math.multiplyExact(monthlyPriceXaf, 10L)
            else -> throw IllegalArgumentException("Only 1, 3, 6 or 12-month plans are supported")
        }
    }

    /** Ceil to the next XAF so an integer division never undercharges; enforce the 100 F minimum. */
    fun upgradeProrataXaf(oldMonthlyXaf: Long, newMonthlyXaf: Long, daysRemaining: Int): Long {
        require(oldMonthlyXaf >= 0 && newMonthlyXaf > oldMonthlyXaf) { "Target tier must be more expensive" }
        require(daysRemaining in 0..366) { "Days remaining must be 0..366" }
        val diff = newMonthlyXaf - oldMonthlyXaf
        val numerator = Math.multiplyExact(diff, daysRemaining.toLong())
        val roundedUp = if (numerator == 0L) 0L else numerator / 30L + if (numerator % 30L == 0L) 0L else 1L
        return maxOf(100L, roundedUp)
    }

    fun welcomeGiftMonths(paidAt: Instant, periodEndedAt: Instant): Int =
        if (!paidAt.isBefore(periodEndedAt) && !paidAt.isAfter(periodEndedAt.plus(Duration.ofHours(48)))) 1 else 0
}

data class GiftBudget(var consumedMonths: Int = 0, var reservedMonths: Int = 0) {
    @Synchronized fun reserve(months: Int): Boolean {
        require(months > 0)
        if (consumedMonths + reservedMonths + months > 3) return false
        reservedMonths += months
        return true
    }
    @Synchronized fun consume(months: Int) {
        require(months in 1..reservedMonths)
        reservedMonths -= months
        consumedMonths += months
    }
    @Synchronized fun release(months: Int) {
        require(months in 1..reservedMonths)
        reservedMonths -= months
    }
}

object PaymentReferenceGenerator {
    private val random = SecureRandom()
    private const val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    fun newReference(appKey: String): String {
        require(appKey in setOf("kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"))
        val suffix = buildString(10) { repeat(10) { append(alphabet[random.nextInt(alphabet.length)]) } }
        return "KSK-${appKey.uppercase()}-$suffix"
    }
}
