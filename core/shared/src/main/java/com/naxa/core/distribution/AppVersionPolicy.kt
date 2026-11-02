package com.naxa.core.distribution

data class RemoteAppVersion(val latestVersionCode:Long,val minSupportedVersionCode:Long,val mandatory:Boolean,val downloadUrl:String?,val apkSha256:String?)
data class VersionDecision(
    val updateAvailable:Boolean,
    val updateRequired:Boolean,
    val downloadUrl:String?,
    val reason:String,
    val latestVersionCode:Long,
    val minSupportedVersionCode:Long,
    val mandatory:Boolean,
    val apkSha256:String?,
)
fun evaluateVersion(current:Long,remote:RemoteAppVersion):VersionDecision {
    require(current>0&&remote.latestVersionCode>0&&remote.minSupportedVersionCode>0)
    require(remote.minSupportedVersionCode<=remote.latestVersionCode)
    val required=current<remote.minSupportedVersionCode||(remote.mandatory&&current<remote.latestVersionCode)
    return VersionDecision(
        current<remote.latestVersionCode,required,remote.downloadUrl,
        if(required) "UPDATE_REQUIRED" else if(current<remote.latestVersionCode) "UPDATE_AVAILABLE" else "CURRENT",
        remote.latestVersionCode,remote.minSupportedVersionCode,remote.mandatory,remote.apkSha256,
    )
}
