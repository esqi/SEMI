package id.aktiadi.semi.core.model

import kotlin.random.Random

/**
 * Generates human-friendly 6-character invite codes (excluding ambiguous 0/O/1/I/L)
 * and shareable deep-link messages using `https://semi.aktiadi.id/join/{code}`.
 */
object InviteCodeGenerator {
    const val ALPHABET: String = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val DEFAULT_LENGTH: Int = 6
    const val INVITE_TTL_DAYS: Int = 7
    const val INVITE_BASE_URL: String = "https://semi.aktiadi.id/join/"

    fun generate(
        length: Int = DEFAULT_LENGTH,
        random: Random = Random.Default,
    ): String {
        require(length in 4..32) { "Invite code length must be between 4 and 32" }
        return buildString(length) {
            repeat(length) {
                append(ALPHABET[random.nextInt(ALPHABET.length)])
            }
        }
    }

    fun normalize(raw: String): String = raw.trim().uppercase()

    fun buildInviteUrl(code: String): String = "$INVITE_BASE_URL${normalize(code)}"

    fun buildShareMessage(householdName: String, code: String): String {
        val normalized = normalize(code)
        val url = buildInviteUrl(normalized)
        return "Join \"$householdName\" on SEMI! Open $url (or enter code $normalized in the app)."
    }
}
