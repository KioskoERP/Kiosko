package com.naxa.core.ai

data class OfflineQuestion(val id:String,val frenchResourceKey:String,val englishResourceKey:String,val metricKeys:Set<String>)
object OfflineQuestionCatalog {
    val questions=listOf(
        OfflineQuestion("sales_today","assistant_question_sales","assistant_question_sales",setOf("daily_sales_xaf","daily_orders")),
        OfflineQuestion("stock_risk","assistant_question_stock","assistant_question_stock",setOf("stock_units","stock_coverage_days")),
        OfflineQuestion("cash_variance","assistant_question_cash","assistant_question_cash",setOf("cash_variance_percent")),
        OfflineQuestion("tasks_late","assistant_question_tasks","assistant_question_tasks",setOf("overdue_tasks"))
    )
}
