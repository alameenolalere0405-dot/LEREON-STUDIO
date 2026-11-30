package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri

object ExternalLinks {
    const val LEREON_WEBSITE_URL = "https://lereontech.netlify.app"
    const val LEREON_WEBSITE_LABEL = "lereontech.netlify.app"

    fun openLereonWebsite(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(LEREON_WEBSITE_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
