package org.splashform.wb

import java.io.File
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import org.splashform.appUtils.JsonConfigFile
import org.splashform.awbGui.AwbConfig
import org.splashform.bmmWorkbench.WorkbenchConfig
import org.splashform.grammarUtils.config.SplashConfig
import org.splashform.workbenchUi.WindowPlacement

/**
 * The config of the SPLASH WorkBench, the config file of all the SPLASH tools (see
 * [SplashConfig], [DEFAULT_FILE]): the logging level, the Home window (`home`: whether it was open
 * when the application last ended, and its placement), and the sections of the kinds of windows:
 * [models] (the Model windows) and [libraries] (the Library windows). The command-line tools read
 * the same file.
 */
class SplashWbConfig(file: File) : JsonConfigFile(file) {

    /** The config of the Model windows. */
    val models: WorkbenchConfig = WorkbenchConfig(this)

    /** The config of the Library windows. */
    val libraries: AwbConfig = AwbConfig(this)

    /** The placement of the Home window when last closed; null if never shown. */
    var homePlacement: WindowPlacement? = null

    /** True if the Home window was open when the application last ended. */
    var isHomeOpen: Boolean = false

    override val knownMembers: Set<String> = setOf(HOME)

    init {
        load()
    }

    override fun readMembers(root: JsonObject) {
        val home = root[HOME] as? JsonObject
        fun int(key: String): Int? = (home?.get(key) as? JsonPrimitive)?.intOrNull
        isHomeOpen = (home?.get(OPEN) as? JsonPrimitive)?.booleanOrNull ?: false
        homePlacement = home?.let { _ -> WindowPlacement(int(X), int(Y), int(WIDTH) ?: HOME_WIDTH, int(HEIGHT) ?: HOME_HEIGHT) }
    }

    override fun writeMembers(members: MutableMap<String, JsonElement>) {
        val placement = homePlacement
        val home = linkedMapOf<String, JsonElement>(OPEN to JsonPrimitive(isHomeOpen))
        placement?.x?.let { it -> home[X] = JsonPrimitive(it) }
        placement?.y?.let { it -> home[Y] = JsonPrimitive(it) }
        placement?.let { it ->
            home[WIDTH] = JsonPrimitive(it.width)
            home[HEIGHT] = JsonPrimitive(it.height)
        }
        members[HOME] = JsonObject(home)
    }

    companion object {
        /** The config file of the SPLASH tools: `~/.config/splash/splash-wb.cfg.json`. */
        val DEFAULT_FILE: File = SplashConfig.DEFAULT_FILE

        const val HOME_WIDTH: Int = 760
        const val HOME_HEIGHT: Int = 560

        private const val HOME: String = SplashConfig.HOME
        private const val OPEN: String = "open"
        private const val X: String = "x"
        private const val Y: String = "y"
        private const val WIDTH: String = "width"
        private const val HEIGHT: String = "height"
    }
}
