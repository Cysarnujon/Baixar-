package com.cysarnujon.baixar

import android.net.Uri

enum class MediaKind {
    VIDEO,
    AUDIO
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
 * This initial implementation intentionally accepts direct media files only;
 * it does not inspect streaming pages, manifests, DRM, or protected players.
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
