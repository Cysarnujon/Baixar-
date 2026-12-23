package com.cysarnujon.baixar

import android.net.Uri

enum class MediaKind {
    VIDEO,
    AUDIO,
    IMAGE,
    FILE
}

data class DirectMediaDescriptor(
    val kind: MediaKind,
    val extension: String,
    val mimeType: String,
    val fileName: String
)

/**
 * Registry for media sources.
 *
 * Share links from apps such as Seekee enter through Android's ACTION_SEND
 * flow. A source-specific adapter can be added here when its public share-link
 * format and permitted download endpoint are known.
 *
 * 2.4: alem do YouTube e de arquivos diretos, o mesmo campo aceita links
 * de outros sites (o motor yt-dlp reconhece cada um). O Spotify e tratado
 * a parte no MainActivity: le nome/artista e baixa o audio do YouTube.
 * Nada de DRM: site protegido ou que exige login devolve erro curto.
 */
object MediaSourceRegistry {

    private val sharedUrlPattern = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    private val videoTypes = mapOf(
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo"
    )

    private val imageTypes = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif"
    )

    private val fileTypes = mapOf(
        "pdf" to "application/pdf",
        "apk" to "application/vnd.android.package-archive",
        "zip" to "application/zip"
    )

    private val audioTypes = mapOf(
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus"
    )

    fun extractUrl(sharedText: String): String? {
        val candidate = sharedUrlPattern.find(sharedText)?.value
            ?.trimEnd('.', ',', ';', ')', ']', '}', '>')
            ?: return null

        val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        return candidate.takeIf {
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        }
    }

    fun isYouTubeUrl(value: String): Boolean {
        val uri = runCatching { Uri.parse(value.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return host == "youtu.be" ||
            host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" ||
            host.endsWith(".youtube-nocookie.com")
    }

    private fun hostDe(value: String): String? =
        runCatching { Uri.parse(value.trim()).host?.lowercase() }.getOrNull()

    private fun hostEh(host: String, vararg dominios: String): Boolean =
        dominios.any { host == it || host.endsWith(".$it") }

    fun isSpotifyUrl(value: String): Boolean {
        val host = hostDe(value) ?: return false
        return hostEh(host, "open.spotify.com", "spotify.link")
    }

    // Nome do site para as mensagens e para decidir o tipo do download.
    // Null = site nao listado; mesmo assim o motor tenta (podcast e
    // outros sites que o yt-dlp conhece), com erro curto se nao der.
    fun nomeFonte(value: String): String? {
        val host = hostDe(value) ?: return null
        return when {
            isYouTubeUrl(value) -> "YouTube"
            isSpotifyUrl(value) -> "Spotify"
            hostEh(host, "instagram.com") -> "Instagram"
            hostEh(host, "tiktok.com") -> "TikTok"
            hostEh(host, "facebook.com", "fb.watch", "fb.com") -> "Facebook"
            hostEh(host, "x.com", "twitter.com") -> "X"
            hostEh(host, "soundcloud.com") -> "SoundCloud"
            hostEh(host, "vimeo.com") -> "Vimeo"
            hostEh(host, "twitch.tv") -> "Twitch"
            hostEh(host, "reddit.com", "redd.it") -> "Reddit"
            hostEh(host, "pinterest.com", "pin.it") ||
                host.contains(".pinterest.") -> "Pinterest"
            hostEh(host, "dailymotion.com", "dai.ly") -> "Dailymotion"
            hostEh(host, "bandcamp.com") -> "Bandcamp"
            hostEh(host, "kwai.com", "kw.ai") -> "Kwai"
            hostEh(host, "threads.net", "threads.com") -> "Threads"
            hostEh(host, "podcasts.apple.com") -> "Podcast"
            else -> null
        }
    }

    // Site so de audio: mesmo tocando em MP4, baixa MP3.
    fun fonteSoAudio(value: String): Boolean =
        nomeFonte(value) in setOf("Spotify", "SoundCloud", "Bandcamp", "Podcast")

    fun resolveDirectMedia(value: String): DirectMediaDescriptor? {
        val uri = runCatching { Uri.parse(value.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        if (uri.userInfo != null) return null

        val segment = uri.lastPathSegment ?: return null
        val extension = segment.substringAfterLast('.', "").lowercase()
        if (extension.isBlank()) return null

        val kind: MediaKind
        val mime: String
        when {
            videoTypes.containsKey(extension) -> {
                kind = MediaKind.VIDEO
                mime = videoTypes.getValue(extension)
            }
            audioTypes.containsKey(extension) -> {
                kind = MediaKind.AUDIO
                mime = audioTypes.getValue(extension)
            }
            imageTypes.containsKey(extension) -> {
                kind = MediaKind.IMAGE
                mime = imageTypes.getValue(extension)
            }
            fileTypes.containsKey(extension) -> {
                kind = MediaKind.FILE
                mime = fileTypes.getValue(extension)
            }
            else -> return null
        }

        val decodedName = Uri.decode(segment)
        val safeName = decodedName
            .replace(Regex("""[/\\:*?"<>|]"""), "_")
            .take(120)
            .ifBlank { "midia.$extension" }

        return DirectMediaDescriptor(
            kind = kind,
            extension = extension,
            mimeType = mime,
            fileName = safeName
        )
    }
}
