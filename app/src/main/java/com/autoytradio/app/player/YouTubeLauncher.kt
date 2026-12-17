package com.autoytradio.app.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder

object YouTubeLauncher {

    private const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    fun playVideo(context: Context, videoId: String): Boolean {
        val watchUri = Uri.parse("https://www.youtube.com/watch?v=$videoId")

        val appIntent = Intent(Intent.ACTION_VIEW, watchUri).apply {
            setPackage(YOUTUBE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        if (tryStart(context, appIntent)) {
            return true
        }

        val fallbackIntent = Intent(Intent.ACTION_VIEW, watchUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStart(context, fallbackIntent)
    }

    fun openSearchFallback(context: Context, query: String): Boolean {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val searchUri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        val appIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            setPackage(YOUTUBE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, appIntent)) return true

        val fallbackIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStart(context, fallbackIntent)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
