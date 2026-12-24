package id.aktiadi.semi.core.ui.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InviteDeepLink(
    val code: String,
    val rawUrl: String,
)

/**
 * Parses `semi://join/{code}`, `https://semi.aktiadi.id/join/{code}`, and `https://aktiadi.id/semi/join/{code}` deep links.
 */
object DeepLinkHandler {
    private val _pendingInvite = MutableStateFlow<InviteDeepLink?>(null)
    val pendingInvite: StateFlow<InviteDeepLink?> = _pendingInvite.asStateFlow()

    fun handleUrl(url: String) {
        val code = parseInviteCode(url) ?: return
        _pendingInvite.value = InviteDeepLink(code = code, rawUrl = url)
    }

    fun consume() {
        _pendingInvite.value = null
    }

    fun parseInviteCode(url: String): String? {
        val normalized = url.trim().substringBefore("?").substringBefore("#").trimEnd('/')
        val markers = listOf(
            "semi://join/",
            "https://semi.aktiadi.id/join/",
            "http://semi.aktiadi.id/join/",
            "https://aktiadi.id/semi/join/",
            "http://aktiadi.id/semi/join/",
        )
        for (marker in markers) {
            if (normalized.startsWith(marker, ignoreCase = true)) {
                val candidate = normalized.substring(marker.length).takeWhile { it != '/' }
                if (candidate.length in 4..32 && candidate.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }) {
                    return candidate.uppercase()
                }
            }
        }
        return null
    }
}
