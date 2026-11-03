package com.naxa.core.security

/** Pure version/signature policy; suitable for local tests without Android or network. */
data class AppBuildPolicy(val accepted: Boolean, val updateRequired: Boolean, val reason: String)
fun evaluateAppBuild(installedVersionCode: Long, minimumVersionCode: Long, signatureSha256: String, allowedSignatures: Set<String>): AppBuildPolicy {
    if (installedVersionCode <= 0 || minimumVersionCode <= 0) return AppBuildPolicy(false,false,"INVALID_VERSION")
    if (!signatureSha256.matches(Regex("^[0-9A-Fa-f]{64}$"))) return AppBuildPolicy(false,false,"INVALID_SIGNATURE")
    if (signatureSha256.uppercase() !in allowedSignatures.map { it.uppercase() }.toSet()) return AppBuildPolicy(false,false,"UNKNOWN_SIGNATURE")
    if (installedVersionCode < minimumVersionCode) return AppBuildPolicy(false,true,"UPDATE_REQUIRED")
    return AppBuildPolicy(true,false,"ACCEPTED")
}
