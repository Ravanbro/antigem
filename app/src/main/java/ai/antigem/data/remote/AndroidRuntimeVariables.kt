package ai.antigem.data.remote

import android.os.Build
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Values of the built-in runtime variables for this device and the current time. */
object AndroidRuntimeVariables {
    fun environment(now: Instant = Instant.now()): RuntimeVariables.Environment {
        val locale = Locale.getDefault()
        return RuntimeVariables.Environment(
            now = now,
            zone = ZoneId.systemDefault(),
            language = locale.language,
            country = locale.country,
            deviceModel = Build.MODEL.orEmpty()
        )
    }

    fun resolve(text: String): String = RuntimeVariables.resolve(text, environment())
}
