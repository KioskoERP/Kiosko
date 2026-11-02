package com.naxa.core.ai

/** Each application exposes business data through this privacy-safe numeric contract. */
interface ProductMetricAdapter {
    val appKey: String
    val metricKeys: Set<String>
    fun normalize(source: Map<String, Double>): Map<String, Double> =
        source.filterKeys { it in metricKeys }
}

private class StandardProductMetricAdapter(
    override val appKey: String,
    override val metricKeys: Set<String>,
) : ProductMetricAdapter

/** The app-specific adapters deliberately expose aggregates, never customer or device records. */
object ProductMetricAdapters {
    private val sales = setOf("daily_sales_xaf", "daily_orders")
    private val stock = setOf("stock_units", "stock_coverage_days")
    private val finance = setOf("cash_variance_percent")
    private val operations = setOf("overdue_tasks")
    private val subscriptions = setOf("active_subscriptions")

    val all: Map<String, ProductMetricAdapter> = listOf(
        StandardProductMetricAdapter("kiosko", sales + stock + finance + operations),
        StandardProductMetricAdapter("bootik", sales + stock + finance + operations),
        StandardProductMetricAdapter("zipple", sales + finance + operations),
        StandardProductMetricAdapter("naxa_services", sales + finance + operations),
        StandardProductMetricAdapter("cotiz", sales + finance + operations + subscriptions),
        StandardProductMetricAdapter("loyable", sales + finance + operations),
        StandardProductMetricAdapter("naxa_hotel", sales + stock + finance + operations),
    ).associateBy { it.appKey }

    fun forApp(appKey: String): ProductMetricAdapter =
        all[appKey] ?: throw IllegalArgumentException("UNKNOWN_PRODUCT_METRIC_ADAPTER")
}
