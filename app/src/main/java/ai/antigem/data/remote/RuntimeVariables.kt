package ai.antigem.data.remote

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Built-in runtime variables (`{{sent_date}}`, `{{time}}`, `{{timezone}}`, `{{lang}}`, `{{country}}`, `{{device}}`)
 * that the app fills in when a message is sent. Only known tokens are replaced; every other `{{...}}` and normal brace
 * text is left exactly as typed.
 */
object RuntimeVariables {
    data class Environment(
        val now: Instant,
        val zone: ZoneId,
        val language: String,
        val country: String = "",
        val deviceModel: String = ""
    )

    /** Canonical token names, in the order shown in the composer hint. */
    val tokens: List<String> = listOf("sent_date", "time", "timezone", "lang", "country", "device")

    /** Natural aliases mapped to their canonical token. */
    val aliases: Map<String, String> = mapOf(
        "sent_time" to "time",
        "language" to "lang",
        "region" to "country",
        "device_model" to "device"
    )

    /** The tokens as users type them, for help text. */
    val hint: String = tokens.joinToString(", ") { "{{$it}}" }

    private val TOKEN = Regex("\\{\\{\\s*([A-Za-z][A-Za-z0-9_]*)\\s*\\}\\}")
    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd EEE", Locale.ENGLISH)
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    /** Replaces known variables in [text] using [environment]; unknown tokens and other braces stay as they are. */
    fun resolve(text: String, environment: Environment): String {
        if (!text.contains("{{")) return text
        val values = values(environment)
        return TOKEN.replace(text) { match ->
            val key = canonical(match.groupValues[1].lowercase(Locale.ROOT)) ?: return@replace match.value
            values[key]?.takeIf { it.isNotEmpty() } ?: match.value
        }
    }

    /** Resolved values of the built-in variables; unavailable values are omitted so their token stays untouched. */
    fun values(environment: Environment): Map<String, String> {
        val dateTime = environment.now.atZone(environment.zone)
        return buildMap {
            put("sent_date", DATE.format(dateTime))
            put("time", TIME.format(dateTime))
            put("timezone", environment.zone.id)
            if (environment.language.isNotBlank()) put("lang", environment.language)
            if (environment.country.isNotBlank()) put("country", environment.country)
            if (environment.deviceModel.isNotBlank()) put("device", environment.deviceModel)
        }
    }

    private fun canonical(name: String): String? = when {
        name in tokens -> name
        else -> aliases[name]
    }
}
