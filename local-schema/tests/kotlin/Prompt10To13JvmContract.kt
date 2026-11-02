import com.naxa.core.ai.*
import com.naxa.core.distribution.*
import com.naxa.core.exports.*
import com.naxa.core.security.*
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipInputStream

private fun checkThat(value: Boolean, message: String) { check(value) { message } }

private data class SimulatedServerRelease(
    val versionCode: Long,
    val minSupportedVersionCode: Long,
    val certificateSha256: String,
)
private data class SimulatedServerDecision(val accepted: Boolean, val reason: String)

/** In-memory mirror of the sync-batch signature/version rejection sequence. */
private fun simulateSyncBatchServerPolicy(
    installedVersionCode: Long,
    reportedCertificate: String,
    allowedSigningCertificates: Set<String>,
    releases: List<SimulatedServerRelease>,
): SimulatedServerDecision {
    if (!reportedCertificate.matches(Regex("^[0-9A-Fa-f]{64}$"))) return SimulatedServerDecision(false, "BUILD_ATTESTATION_REQUIRED")
    if (allowedSigningCertificates.none { it.equals(reportedCertificate, ignoreCase = true) }) return SimulatedServerDecision(false, "UNKNOWN_APK_SIGNATURE")
    val registered = releases.firstOrNull { it.versionCode == installedVersionCode }
        ?: return SimulatedServerDecision(false, "UNREGISTERED_APP_VERSION")
    if (!registered.certificateSha256.equals(reportedCertificate, ignoreCase = true)) return SimulatedServerDecision(false, "APK_VERSION_CERTIFICATE_MISMATCH")
    val latest = releases.maxByOrNull { it.versionCode } ?: return SimulatedServerDecision(false, "UNREGISTERED_APP_VERSION")
    if (installedVersionCode < latest.minSupportedVersionCode) return SimulatedServerDecision(false, "MINIMUM_VERSION_REQUIRED")
    return SimulatedServerDecision(true, "ACCEPTED")
}

fun main() {
    val certificate = "A".repeat(64)
    val releases = listOf(
        SimulatedServerRelease(1, 2, certificate),
        SimulatedServerRelease(2, 2, certificate),
    )
    checkThat(simulateSyncBatchServerPolicy(2, "B".repeat(64), setOf(certificate), releases).reason == "UNKNOWN_APK_SIGNATURE", "simulated server rejects an APK modified/re-signed by an unknown key")
    checkThat(simulateSyncBatchServerPolicy(2, certificate, setOf(certificate), releases).accepted, "simulated server accepts a registered version and certificate")
    checkThat(simulateSyncBatchServerPolicy(1, certificate, setOf(certificate), releases).reason == "MINIMUM_VERSION_REQUIRED", "simulated server rejects a build below the minimum version")
    val mismatched = releases.map { if (it.versionCode == 2L) it.copy(certificateSha256 = "C".repeat(64)) else it }
    checkThat(simulateSyncBatchServerPolicy(2, certificate, setOf(certificate), mismatched).reason == "APK_VERSION_CERTIFICATE_MISMATCH", "simulated server binds release version to its exact certificate")
    val accepted = evaluateAppBuild(3, 2, certificate, setOf(certificate.lowercase()))
    checkThat(accepted.accepted && !accepted.updateRequired, "valid signing certificate should be accepted")
    val tampered = evaluateAppBuild(3, 2, "B".repeat(64), setOf(certificate))
    checkThat(!tampered.accepted && tampered.reason == "UNKNOWN_SIGNATURE", "unknown signature must be rejected")
    val oldBuild = evaluateAppBuild(1, 2, certificate, setOf(certificate))
    checkThat(!oldBuild.accepted && oldBuild.updateRequired, "old APK must be blocked")

    val optionalUpdate = evaluateVersion(1, RemoteAppVersion(2, 1, false, "https://download.example/app.apk", "C".repeat(64)))
    checkThat(optionalUpdate.updateAvailable && !optionalUpdate.updateRequired, "optional update policy")
    val mandatoryUpdate = evaluateVersion(1, RemoteAppVersion(2, 2, true, "https://download.example/app.apk", "C".repeat(64)))
    checkThat(mandatoryUpdate.updateRequired, "mandatory update policy")

    val history = (1..14).map { DailyValue("2026-10-${it.toString().padStart(2, '0')}", 2.0) }
    val forecast = LocalInsightEngine.forecastDepletion(history, currentStock = 10.0)
    checkThat(forecast.daysUntilEmpty?.let { it in 4.0..6.0 } == true, "moving-average depletion forecast")
    val anomalies = LocalInsightEngine.detectAnomalies(
        listOf(10.0, 10.0, 10.0, 10.0, 10.0, 10.0, 100.0).mapIndexed { i, v -> DailyValue("d$i", v) },
        zThreshold = 1.8,
    )
    checkThat(anomalies.any { it.value == 100.0 }, "outlier should be detected")
    val score = LocalInsightEngine.healthScore(BusinessSignals(5.0, -15.0, 20.0, 4), HealthWeights(0.4,0.3,0.2,0.1))
    checkThat(score.score in 0..100 && score.explanationKey.isNotBlank(), "configurable weighted health score")
    checkThat(score.explanationKey.isNotBlank() && forecast.explanationKey.isNotBlank(), "insight explanations must resolve through localized resources")
    checkThat(LocalInsightEngine.dailyCoach(score, anomalies, forecast).all { it.explanationKey.isNotBlank() && it.titleKey.isNotBlank() }, "every coach suggestion must explain why")

    val normalized = ProductMetricAdapters.forApp("kiosko").normalize(mapOf("daily_sales_xaf" to 12000.0, "raw_phone" to 123.0))
    checkThat(normalized.keys == setOf("daily_sales_xaf"), "app adapter must discard unsupported fields")
    val draft = OfflineQuestionAnswerer.answer("sales_today", mapOf("daily_sales_xaf" to 12000.0, "daily_orders" to 8.0), "fr")
    checkThat(draft.requiresHumanConfirmation && draft.metrics["daily_sales_xaf"] == 12000.0, "offline answer must return only the requested aggregate for localized display")
    checkThat(runCatching { AssistantPayloadSanitizer.sanitize(mapOf("phone_number" to 237600000000.0)) }.isFailure, "personal data must be rejected")
    checkThat(runCatching { AssistantPayloadSanitizer.sanitize(mapOf("unapproved_metric" to 1.0)) }.isFailure, "unknown metrics must be rejected")
    checkThat(runCatching { AssistantPayloadSanitizer.sanitize(mapOf("daily_sales_xaf" to Double.NaN)) }.isFailure, "NaN must be rejected")
    checkThat(runCatching { AssistantPayloadSanitizer.sanitize(mapOf("daily_sales_xaf" to Double.POSITIVE_INFINITY)) }.isFailure, "infinite values must be rejected")

    val output = ByteArrayOutputStream()
    XlsxExportWriter.write(output, listOf("Article", "Quantité"), listOf(listOf("Café & thé", "2")), ExportStamp("Point Central", Instant.parse("2026-11-02T10:00:00Z")))
    val entries = mutableMapOf<String, String>()
    ZipInputStream(output.toByteArray().inputStream()).use { zip ->
        while (true) {
            val item = zip.nextEntry ?: break
            entries[item.name] = zip.readBytes().toString(Charsets.UTF_8)
        }
    }
    val sheet = entries["xl/worksheets/sheet1.xml"] ?: error("XLSX sheet missing")
    checkThat(sheet.contains("Point Central") && sheet.contains("02/11/2026") && sheet.contains("Café &amp; thé"), "XLSX footer and XML escaping")
    checkThat(entries.containsKey("xl/workbook.xml"), "XLSX workbook should be complete")

    val stamp = ExportStamp("Point Central", Instant.parse("2026-11-02T10:00:00Z"))
    checkThat(stamp.footer("fr").contains("Point de vente: Point Central") && stamp.footer("en").contains("Outlet: Point Central"), "localized export footer")
    println("Prompt 0.10–0.13 pure JVM contract: PASS")
}
