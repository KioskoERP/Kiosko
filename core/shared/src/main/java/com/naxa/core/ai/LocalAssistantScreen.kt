package com.naxa.core.ai

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import kotlinx.coroutines.launch

/** Reusable offline Q&A surface. It never writes data or executes a suggested action. */
@Composable
fun LocalAssistantScreen(
    appKey: String,
    metrics: Map<String, Double>,
    languageTag: String,
    onlineProvider: (suspend (Map<String, Double>) -> RemoteAssistantDraft?)? = null,
) {
    val context = LocalContext.current
    val adapter = remember(appKey) { ProductMetricAdapters.forApp(appKey) }
    val safeMetrics = remember(appKey, metrics) { adapter.normalize(metrics) }
    var draft by remember(appKey) { mutableStateOf<AssistantAnswerDraft?>(null) }
    var transcript by remember(appKey) { mutableStateOf("") }
    var confirmed by remember(appKey) { mutableStateOf(false) }
    var remoteDraft by remember(appKey) { mutableStateOf<RemoteAssistantDraft?>(null) }
    var onlineError by remember(appKey) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val voicePhrases = OfflineQuestionCatalog.questions.map { question ->
        question.id to Normalizer.normalize(stringResource(questionTextResource(question.id)).lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    }
    val unavailableValue = stringResource(com.naxa.core.R.string.assistant_value_unavailable)
    fun answer(id: String) {
        draft = OfflineQuestionAnswerer.answer(id, safeMetrics, languageTag)
        confirmed = false
        remoteDraft = null
        onlineError = false
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val recognized = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        transcript = recognized
        val normalized = Normalizer.normalize(recognized.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val match = voicePhrases.firstOrNull { (_, phrase) ->
            phrase.isNotBlank() && (normalized.contains(phrase.take(22)) || phrase.contains(normalized.take(22)))
        }
        if (match != null) answer(match.first) else { draft = null; confirmed = false }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(com.naxa.core.R.string.assistant_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(com.naxa.core.R.string.assistant_privacy), style = MaterialTheme.typography.bodySmall)
            OfflineQuestionCatalog.questions.forEach { question ->
                OutlinedButton(onClick = { answer(question.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(questionTextResource(question.id)))
                }
            }
            Button(onClick = { voice.launch(AndroidVoiceQuestionInput.intent(context, languageTag)) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(com.naxa.core.R.string.assistant_voice))
            }
            if (onlineProvider != null) {
                OutlinedButton(onClick = {
                    scope.launch {
                        remoteDraft = runCatching { onlineProvider.invoke(safeMetrics) }.getOrNull()
                        onlineError = remoteDraft == null
                        confirmed = false
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(com.naxa.core.R.string.assistant_online)) }
            }
            if (transcript.isNotBlank()) Text("${stringResource(com.naxa.core.R.string.assistant_transcript)}: $transcript")
            if (onlineError) Text(stringResource(com.naxa.core.R.string.assistant_online_unavailable), color = MaterialTheme.colorScheme.error)
            remoteDraft?.let { result ->
                Text(result.text, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(com.naxa.core.R.string.assistant_confirmation_required), color = MaterialTheme.colorScheme.primary)
                Button(onClick = { confirmed = true }, enabled = !confirmed, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (confirmed) com.naxa.core.R.string.assistant_confirmed else com.naxa.core.R.string.assistant_confirm))
                }
            }
            draft?.let { result ->
                val number = { key: String -> result.metrics[key]?.let { java.text.NumberFormat.getNumberInstance(if (languageTag.startsWith("en", true)) java.util.Locale.US else java.util.Locale.FRANCE).format(it) } ?: unavailableValue }
                val answer = when (result.questionId) {
                    "sales_today" -> stringResource(com.naxa.core.R.string.assistant_answer_sales, number("daily_sales_xaf"), number("daily_orders"))
                    "stock_risk" -> stringResource(com.naxa.core.R.string.assistant_answer_stock, number("stock_units"), number("stock_coverage_days"))
                    "cash_variance" -> stringResource(com.naxa.core.R.string.assistant_answer_cash, number("cash_variance_percent"))
                    else -> stringResource(com.naxa.core.R.string.assistant_answer_tasks, number("overdue_tasks"))
                }
                val explanation = stringResource(when (result.questionId) {
                    "sales_today" -> com.naxa.core.R.string.assistant_explanation_sales
                    "stock_risk" -> com.naxa.core.R.string.assistant_explanation_stock
                    "cash_variance" -> com.naxa.core.R.string.assistant_explanation_cash
                    else -> com.naxa.core.R.string.assistant_explanation_tasks
                })
                Text(answer, style = MaterialTheme.typography.bodyLarge)
                Text(explanation, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(com.naxa.core.R.string.assistant_confirmation_required), color = MaterialTheme.colorScheme.primary)
                Button(onClick = { confirmed = true }, enabled = !confirmed, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (confirmed) com.naxa.core.R.string.assistant_confirmed else com.naxa.core.R.string.assistant_confirm))
                }
            }
        }
    }
}


private fun questionTextResource(id: String): Int = when (id) {
    "sales_today" -> com.naxa.core.R.string.assistant_question_sales
    "stock_risk" -> com.naxa.core.R.string.assistant_question_stock
    "cash_variance" -> com.naxa.core.R.string.assistant_question_cash
    else -> com.naxa.core.R.string.assistant_question_tasks
}
