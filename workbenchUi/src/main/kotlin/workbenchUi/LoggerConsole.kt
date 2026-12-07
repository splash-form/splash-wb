package org.splashform.workbenchUi

import org.splashform.grammarUtils.LogLevel
import org.splashform.grammarUtils.Logger
import org.splashform.grammarUtils.LoggerSink

/**
 * Copy the output of [Logger] to [log] as well, at the levels enabled by [Logger.level]. This
 * only adds to whatever sink [Logger] was routed to already (e.g. by `LoggerConfig.autoDetect`:
 * the console, or IntelliJ's log), which still gets every message as before; so it is to be
 * called after that routing is set up. Returns the sink installed.
 */
fun teeLoggerTo(log: ConsoleLog): LoggerSink = teeLoggerTo { listOf(log) }

/**
 * Copy the output of [Logger] to the consoles [logs] (those of the moment of each message) as
 * well, as for one by [teeLoggerTo]. Returns the sink installed.
 */
fun teeLoggerTo(logs: () -> List<ConsoleLog>): LoggerSink {
    val previous = Logger.sink
    val sink = LoggerSink { level, message ->
        // the message is built at most once, and only if needed
        val text by lazy(message)
        if (level != LogLevel.OFF && level.ordinal <= Logger.level.ordinal)
            logs().forEach { it -> it.append(consoleLineKind(level), "[${level.name}] $text") }
        previous?.log(level) { text }
    }
    Logger.sink = sink
    return sink
}

/**
 * Do [action], with the output of [Logger] copied to [log] as well meanwhile (see
 * [teeLoggerTo]); then route it as before.
 */
fun <T> withLoggerTee(log: ConsoleLog, action: () -> T): T {
    val previous = Logger.sink
    teeLoggerTo(log)
    return try {
        action()
    } finally {
        Logger.sink = previous
    }
}

/**
 * A logger whose messages go to [log] only (e.g. the compiler messages of a repository, to the
 * console of the window showing it), not to the process-wide [Logger].
 */
fun consoleLogger(log: ConsoleLog): Logger =
    Logger(LoggerSink { level, message ->
        if (level != LogLevel.OFF)
            log.append(consoleLineKind(level), "[${level.name}] ${message()}")
    })

private fun consoleLineKind(level: LogLevel): ConsoleLineKind =
    when (level) {
        LogLevel.ERROR -> ConsoleLineKind.ERROR
        LogLevel.WARN -> ConsoleLineKind.WARNING
        else -> ConsoleLineKind.INFO
    }
