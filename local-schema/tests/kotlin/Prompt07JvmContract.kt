import com.naxa.core.briefing.*
import java.net.URLDecoder
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

private fun checkThat(condition: Boolean, message: String) {
    if (!condition) error(message)
}

fun main() {
    var count = 0
    fun test(name: String, block: () -> Unit) {
        block(); count++; println("PASS $name")
    }

    test("wa.me percent-encodes UTF-8, spaces and reserved characters; no recipient path") {
        val message = "Bonjour équipe, bilan à 07:00 & merci !"
        val link = WhatsAppLinkBuilder.build(message)
        checkThat(link.startsWith("https://wa.me/?text="), "Invalid wa.me URL")
        checkThat("+" !in link && "%20" in link && "%C3%A0" in link, "Bad URL encoding")
        val encoded = link.substringAfter("text=")
        checkThat(URLDecoder.decode(encoded, "UTF-8") == message, "Round-trip mismatch")
        checkThat("+237" !in link && "237" !in link.substringBefore("?"), "Phone number leaked into URL")
    }

    test("French and English credential filter") {
        listOf("Votre PIN est 1234", "OTP: 837291", "code de vérification : 4412", "one-time code 123456", "security code: 1234", "mot de passe temporaire").forEach {
            checkThat(!WhatsAppMessageSecurity.isSafe(it), "Accepted secret: $it")
        }
        checkThat(!WhatsAppMessageSecurity.isSafe("Référence opération 483920"), "Bare numeric code accepted")
        checkThat(!WhatsAppMessageSecurity.isSafe("Contact : +237 699 00 11 22"), "Phone number accepted")
        checkThat(!WhatsAppMessageSecurity.isSafe("Téléphone : 6 99 00 11 22"), "Locally formatted phone number accepted")
        checkThat(WhatsAppMessageSecurity.isSafe("Caisse : 45 000 F — date : 2 novembre 2026"), "Rejected normal business text")
    }

    test("template supports name, amount, date, app and summary") {
        val rendered = WhatsAppTemplateEngine.render(
            "Bonjour {{name}}, {{amount}} au {{date}} pour {{app}}.\n{{summary}}",
            mapOf("name" to "Amina", "amount" to "45 000 F", "date" to "2 novembre 2026", "app" to "Kiosko", "summary" to "Caisse stable"),
        )
        checkThat("Amina" in rendered && "45 000 F" in rendered && "Kiosko" in rendered, "Variables not expanded")
    }

    test("template rejects missing, unknown and secret variables") {
        checkThat(runCatching { WhatsAppTemplateEngine.render("Bonjour {{name}}", emptyMap()) }.isFailure, "Missing value accepted")
        checkThat(runCatching { WhatsAppTemplateEngine.render("{{account_number}}", mapOf("account_number" to "safe")) }.isFailure, "Unknown var accepted")
        checkThat(runCatching { WhatsAppTemplateEngine.render("Votre OTP {{name}}", mapOf("name" to "123456")) }.isFailure, "Secret accepted")
    }

    test("XAF integer formatting avoids decimals and floating point") {
        checkThat(WhatsAppTemplateEngine.formatXaf(45000, Locale.FRANCE).replace('\u202f', ' ') == "45 000 F", "Unexpected XAF format")
        checkThat(runCatching { WhatsAppTemplateEngine.formatXaf(-1, Locale.FRANCE) }.isFailure, "Negative amount accepted")
    }

    test("morning and evening briefing sections compose in stable order") {
        val sections = listOf(
            BriefingSection("tasks", BriefingSectionKind.TASKS, "Tâches", listOf("Ranger la caisse"), 2),
            BriefingSection("metrics", BriefingSectionKind.KEY_METRICS, "Chiffres", listOf("45 000 F"), 0),
            BriefingSection("alerts", BriefingSectionKind.ALERTS, "Alertes", emptyList(), 1),
            BriefingSection("deadlines", BriefingSectionKind.DEADLINES, "Échéances", listOf("Demain"), 3),
        )
        val message = BriefingEngine.compose("Kiosko", BriefingKind.MORNING, LocalDate.of(2026, 11, 2), sections, Locale.FRENCH,
            BriefingLabels("Briefing du matin", "Briefing du soir", "Date", "Aucune activité"))
        checkThat(message.indexOf("Chiffres") < message.indexOf("Alertes") && message.indexOf("Alertes") < message.indexOf("Tâches"), "Section order incorrect")
        checkThat("2 novembre 2026" in message && "Aucune activité" in message, "Briefing missing content")
    }

    test("briefing composer rejects sensitive values and duplicate section keys") {
        val labels = BriefingLabels("Morning", "Evening", "Date", "No activity")
        checkThat(runCatching { BriefingEngine.compose("App", BriefingKind.MORNING, LocalDate.now(), listOf(BriefingSection("a", BriefingSectionKind.ALERTS, "Alerts", listOf("OTP 123456"))), Locale.ENGLISH, labels) }.isFailure, "Sensitive section accepted")
        checkThat(runCatching { BriefingEngine.compose("App", BriefingKind.MORNING, LocalDate.now(), listOf(BriefingSection("a", BriefingSectionKind.ALERTS, "A", emptyList()), BriefingSection("a", BriefingSectionKind.TASKS, "B", emptyList())), Locale.ENGLISH, labels) }.isFailure, "Duplicate section accepted")
    }

    test("each of the seven apps declares all four briefing section types") {
        checkThat(AppBriefingContracts.all.keys == KIOSKO_APP_KEYS, "Missing app contract")
        AppBriefingContracts.all.values.forEach { contract ->
            checkThat(contract.sections.size == 4, "${contract.appKey} must declare four sections")
            checkThat(contract.sections.map { it.kind }.toSet() == BriefingSectionKind.entries.toSet(), "${contract.appKey} section kinds incomplete")
        }
    }

    test("briefing schedule selects the next local occurrence") {
        val zone = ZoneId.of("Africa/Douala")
        val before = ZonedDateTime.of(2026, 11, 2, 6, 59, 0, 0, zone)
        checkThat(BriefingSchedule.nextRun(before, "07:00").hour == 7, "Morning schedule wrong")
        checkThat(BriefingSchedule.nextRun(before, "07:00").dayOfMonth == 2, "Morning scheduled tomorrow prematurely")
        val after = ZonedDateTime.of(2026, 11, 2, 7, 0, 0, 0, zone)
        val next = BriefingSchedule.nextRun(after, "07:00")
        checkThat(next.dayOfMonth == 3 && next.hour == 7, "Past time must move to tomorrow")
        checkThat(BriefingSchedule.nextRun(before, "19:45").hour == 19, "Configured evening time ignored")
    }

    test("time parser rejects impossible and malformed values") {
        listOf("24:00", "7:00", "12:60", "ab:cd", "07:000").forEach {
            checkThat(runCatching { BriefingSchedule.parseTime(it) }.isFailure, "Invalid time accepted: $it")
        }
    }

    println("PROMPT_07_JVM_ASSERTIONS=$count")
}
