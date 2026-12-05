package com.cysarnujon.baixar

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Handles Spotify share URLs separately from media downloads.
 * Spotify-protected tracks are not downloaded or converted by this app.
 */
object SpotifyLinkHandler {

    fun isSpotifyLink(value: String): Boolean {
        val uri = runCatching { Uri.parse(value.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false

        if (scheme != "https" && scheme != "http") return false
        return host == "spotify.com" ||
            host.endsWith(".spotify.com")
    }

    fun open(context: Context, value: String) {
        require(isSpotifyLink(value)) { "Link do Spotify inválido." }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(value.trim())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
