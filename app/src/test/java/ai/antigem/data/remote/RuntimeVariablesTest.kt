package ai.antigem.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class RuntimeVariablesTest {
    private val env = RuntimeVariables.Environment(
        now = Instant.parse("2026-05-09T14:05:00Z"),
        zone = ZoneId.of("Asia/Kolkata"),
        language = "en",
        country = "IN",
        deviceModel = "V2352GA"
    )

    @Test fun resolvesBuiltInVariables() {
        val input = "Sent {{sent_date}} at {{time}} ({{timezone}}, {{lang}}/{{country}}, {{device}})."
        assertEquals(
            "Sent 2026-05-09 Sat at 19:35 (Asia/Kolkata, en/IN, V2352GA).",
            RuntimeVariables.resolve(input, env)
        )
    }

    @Test fun replacesEveryOccurrenceAndAcceptsCaseAndSpaces() {
        assertEquals(
            "2026-05-09 Sat / 2026-05-09 Sat / 19:35 / Asia/Kolkata",
            RuntimeVariables.resolve("{{ sent_date }} / {{SENT_DATE}} / {{Time}} / {{ timezone }}", env)
        )
    }

    @Test fun supportsAliases() {
        assertEquals(
            "19:35 en IN V2352GA",
            RuntimeVariables.resolve("{{sent_time}} {{language}} {{region}} {{device_model}}", env)
        )
    }

    @Test fun leavesUnknownTokensAndNormalBracesUntouched() {
        val input = """{"a": 1} {{unknown}} {{}} {single} {{ sent_date {{time}} {{city}}"""
        assertEquals(
            """{"a": 1} {{unknown}} {{}} {single} {{ sent_date 19:35 {{city}}""",
            RuntimeVariables.resolve(input, env)
        )
        assertEquals("{{unknown}}", RuntimeVariables.resolve("{{unknown}}", env))
    }

    @Test fun blankOptionalValuesLeaveTheirTokens() {
        val sparse = env.copy(country = "", deviceModel = "")
        assertEquals("2026-05-09 Sat {{country}} {{device}}", RuntimeVariables.resolve("{{sent_date}} {{country}} {{device}}", sparse))
    }

    @Test fun textWithoutVariableBracesIsReturnedUnchanged() {
        val input = "plain text / with { braces }"
        assertEquals(input, RuntimeVariables.resolve(input, env))
    }

    @Test fun hintListsCanonicalTokens() {
        assertEquals("{{sent_date}}, {{time}}, {{timezone}}, {{lang}}, {{country}}, {{device}}", RuntimeVariables.hint)
    }
}
