package com.naxa.core.ai

/** A localized view formats these allow-listed facts from Android string resources. */
data class AssistantAnswerDraft(
    val questionId:String,
    val metrics:Map<String,Double>,
    val requiresHumanConfirmation:Boolean=true,
)

object OfflineQuestionAnswerer {
    fun answer(questionId:String,metrics:Map<String,Double>,languageTag:String):AssistantAnswerDraft {
        require(languageTag.startsWith("fr",true)||languageTag.startsWith("en",true)){"UNSUPPORTED_ASSISTANT_LANGUAGE"}
        val question=OfflineQuestionCatalog.questions.firstOrNull{it.id==questionId}?:throw IllegalArgumentException("UNKNOWN_OFFLINE_QUESTION")
        val safe=AssistantPayloadSanitizer.sanitize(metrics).filterKeys{it in question.metricKeys}
        return AssistantAnswerDraft(questionId,safe,requiresHumanConfirmation=true)
    }
}
