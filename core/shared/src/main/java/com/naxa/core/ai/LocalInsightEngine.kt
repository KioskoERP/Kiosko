package com.naxa.core.ai

import kotlin.math.abs
import kotlin.math.sqrt
import java.time.LocalDate
import java.time.format.DateTimeParseException

data class DailyValue(val day:String,val value:Double)
data class StockForecast(
    val averageDailyUse:Double,
    val daysUntilEmpty:Double?,
    val estimatedEmptyDay:String?,
    val historyDays:Int,
    val seasonalityApplied:Boolean,
    val currentStock:Double,
    val explanationKey:String,
)
data class Anomaly(val day:String,val value:Double,val expected:Double,val zScore:Double,val explanationKey:String)
data class HealthWeights(val stock:Double=0.35,val sales:Double=0.30,val cash:Double=0.20,val operations:Double=0.15){init{require(listOf(stock,sales,cash,operations).all{it.isFinite()&&it>=0.0}&&stock+sales+cash+operations>0.0)}}
data class HealthScore(
    val score:Int,
    val bandKey:String,
    val stockScore:Int,
    val salesScore:Int,
    val cashScore:Int,
    val operationsScore:Int,
    val explanationKey:String,
)
data class CoachSuggestion(val titleKey:String,val explanationKey:String,val priority:String)
data class BusinessSignals(val stockCoverageDays:Double?,val salesTrendPercent:Double?,val cashVariancePercent:Double?,val overdueTasks:Int){
    init {
        require(stockCoverageDays == null || stockCoverageDays.isFinite())
        require(salesTrendPercent == null || salesTrendPercent.isFinite())
        require(cashVariancePercent == null || cashVariancePercent.isFinite())
    }
}
data class MetricFact(val key:String,val value:Double,val unit:String="count")

object LocalInsightEngine {
    fun forecastDepletion(history:List<DailyValue>,currentStock:Double,window:Int=7):StockForecast {
        require(currentStock.isFinite()&&currentStock>=0&&window>=2)
        require(history.all{it.value.isFinite()})
        val recent=history.takeLast(window).map{it.value.coerceAtLeast(0.0)}
        val avg=if(recent.isEmpty())0.0 else recent.average()
        val dates=history.mapNotNull { v -> try { LocalDate.parse(v.day).let { it to v.value.coerceAtLeast(0.0) } } catch (_: DateTimeParseException) { null } }
        val seasonalByWeekday=if(dates.size>=14) (1..7).associateWith { day -> dates.filter { it.first.dayOfWeek.value==day }.map { it.second }.average() } else emptyMap()
        if(avg<=0.0)return StockForecast(avg,null,null,recent.size,seasonalByWeekday.isNotEmpty(),currentStock,"insight.forecast.no_consumption")
        var remaining=currentStock
        var days=0
        var date=dates.lastOrNull()?.first?.plusDays(1)
        while(remaining>0 && days<3650){
            val seasonal=if(date!=null && seasonalByWeekday.isNotEmpty()) seasonalByWeekday[date.dayOfWeek.value] ?: avg else avg
            val projected=if(seasonalByWeekday.isNotEmpty() && avg>0.0 && seasonal>0.0) (avg*0.5+seasonal*0.5) else avg
            remaining-=projected.coerceAtLeast(0.0);days++;date=date?.plusDays(1)
        }
        val estimated=date?.minusDays(1)?.toString()
        return StockForecast(avg,days.toDouble(),estimated,recent.size,seasonalByWeekday.isNotEmpty(),currentStock,"insight.forecast.estimate")
    }
    fun detectAnomalies(history:List<DailyValue>,zThreshold:Double=2.5):List<Anomaly>{
        require(zThreshold.isFinite()&&zThreshold>0.0)
        if(history.size<5||history.any{!it.value.isFinite()})return emptyList()
        val values=history.map{it.value};val mean=values.average();val sd=sqrt(values.map{(it-mean)*(it-mean)}.average());if(sd==0.0)return emptyList()
        return history.mapNotNull{v->val z=(v.value-mean)/sd;if(abs(z)>=zThreshold)Anomaly(v.day,v.value,mean,z,"insight.anomaly.deviation")else null}
    }
    fun healthScore(signals:BusinessSignals,weights:HealthWeights=HealthWeights()):HealthScore{
        fun clamp(v:Double)=v.coerceIn(0.0,100.0)
        val stock=signals.stockCoverageDays?.let{clamp(it/30.0*100)}?:50.0
        val sales=signals.salesTrendPercent?.let{clamp(50.0+it*2)}?:50.0
        val cash=signals.cashVariancePercent?.let{clamp(100.0-abs(it)*2)}?:50.0
        val operations=clamp(100.0-signals.overdueTasks.coerceAtLeast(0)*10.0)
        val total=weights.stock+weights.sales+weights.cash+weights.operations
        val score=((stock*weights.stock+sales*weights.sales+cash*weights.cash+operations*weights.operations)/total).toInt().coerceIn(0,100)
        val band=when{score>=80->"insight.health.healthy";score>=60->"insight.health.watch";else->"insight.health.critical"}
        return HealthScore(score,band,stock.toInt(),sales.toInt(),cash.toInt(),operations.toInt(),"insight.health.explanation")
    }
    fun dailyCoach(score:HealthScore,anomalies:List<Anomaly>,forecast:StockForecast):List<CoachSuggestion>{
        val out=mutableListOf<CoachSuggestion>();if(score.score<60)out+=CoachSuggestion("insight.coach.weak_title",score.explanationKey,"high")
        if(anomalies.isNotEmpty())out+=CoachSuggestion("insight.coach.anomaly_title",anomalies.first().explanationKey,"high")
        if(forecast.daysUntilEmpty!=null&&forecast.daysUntilEmpty<7)out+=CoachSuggestion("insight.coach.restock_title",forecast.explanationKey,"medium")
        if(out.isEmpty())out+=CoachSuggestion("insight.coach.stable_title","insight.coach.stable_explanation","low")
        return out
    }
}
