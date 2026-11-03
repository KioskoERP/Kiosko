package com.naxa.services

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.naxa.services.R
import com.naxa.core.ui.ProductAppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val productTitle = getString(R.string.app_name)
        setContent { ProductAppRoot(appKey = "naxa_services", appTitle = productTitle, currentVersionCode = BuildConfig.VERSION_CODE.toLong(), supabaseUrl = BuildConfig.SUPABASE_URL, publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY) }
    }
}
