import org.splashform.workbenchUi.teeLoggerTo
import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.Logger
import org.splashform.grammarUtils.LoggerSink
import org.splashform.workbenchUi.ConsoleLineKind
import org.splashform.workbenchUi.ConsoleLog
import kotlin.test.Test
import kotlin.test.assertEquals

/** The copy of the output of [Logger] to a [ConsoleLog]. */
class LoggerConsoleTest {

    @Test
    fun teeKeepsPreviousSink() {
        val savedSink = Logger.sink
        val savedLevel = Logger.level
        try {
            val previous = mutableListOf<Pair<LogLevel, String>>()
            Logger.sink = LoggerSink { level, message -> previous.add(level to message()) }
            Logger.level = LogLevel.WARN
            val console = ConsoleLog(capacity = 2)
            teeLoggerTo(console)

            var built = 0
            Logger.error { built++; "e1" }
            Logger.warn { "w1" }
            Logger.trace { "t1" }
            Logger.warn { "w2" }

            assertEquals(1, built, "message built once")
            // the previous sink gets every message, as before
            assertEquals(listOf(LogLevel.ERROR to "e1", LogLevel.WARN to "w1", LogLevel.TRACE to "t1", LogLevel.WARN to "w2"), previous)
            // the console only those enabled, and only the last [capacity] of them
            assertEquals(listOf(ConsoleLineKind.WARNING to "[WARN] w1", ConsoleLineKind.WARNING to "[WARN] w2"),
                console.lines.value.map { it -> it.kind to it.text })
            assertEquals(listOf(2L, 3L), console.lines.value.map { it -> it.number })
        } finally {
            Logger.sink = savedSink
            Logger.level = savedLevel
        }
    }
}
