package com.naxa.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** Reads the installed APK signing certificate via PackageManager; never accepts a caller-supplied hash. */
data class AndroidBuildAttestation(val appCode: String, val versionCode: Long, val certificateSha256: String) {
    companion object {
        @Suppress("DEPRECATION")
        fun from(context: Context): AndroidBuildAttestation {
            val packageName=context.packageName
            val app=when(packageName){
                "com.naxa.kiosko"->"kiosko";"com.naxa.bootik"->"bootik";"com.naxa.zipple"->"zipple"
                "com.naxa.services"->"naxa_services";"com.naxa.cotiz"->"cotiz";"com.naxa.loyable"->"loyable"
                "com.naxa.hotel"->"naxa_hotel";else->error("Unsupported Kiosko application package")
            }
            val flags=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val info=context.packageManager.getPackageInfo(packageName,flags)
            val version=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
            val signatures=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures
            val certificate=signatures?.firstOrNull()?.toByteArray() ?: error("APK signing certificate unavailable")
            val fingerprint=MessageDigest.getInstance("SHA-256").digest(certificate).joinToString(""){"%02X".format(it)}
            return AndroidBuildAttestation(app,version,fingerprint)
        }
    }
}
