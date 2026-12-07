package org.splashform.appUtils

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.Desktop
import java.io.File
import javax.swing.JFileChooser
import org.jetbrains.skia.Image as SkiaImage

/**
 * The services of the platform (macOS, Windows, Linux) used by the windows: opening files in the
 * editor, showing them in the file manager, choosing directories, and the icon of the
 * application. Where AWT's [Desktop] does not support an action (e.g. on some Linux desktops),
 * `xdg-open` (and the freedesktop.org D-Bus `FileManager1` interface) are tried.
 */
object Platform {

    /** The icon of the application (the SPLASH logo), shown by the window manager and in the About dialog. */
    fun appIcon(): Painter =
        BitmapPainter(
            SkiaImage.makeFromEncoded(Platform::class.java.getResourceAsStream(APP_ICON)!!.use { it -> it.readBytes() }).toComposeImageBitmap()
        )

    /**
     * Open [file] in the editor of the platform (or failing that, the application it is opened with).
     * Returns why it could not be; null if it was.
     */
    fun openInEditor(file: File): String? {
        val desktop = desktop()
        return firstSuccess(
            listOfNotNull(
                desktop?.takeIf { it -> it.isSupported(Desktop.Action.EDIT) }?.let { it -> { it.edit(file) } },
                desktop?.takeIf { it -> it.isSupported(Desktop.Action.OPEN) }?.let { it -> { it.open(file) } },
                { xdgOpen(file) }
            )
        )
    }

    /**
     * Show [file] in the file manager of the platform: a directory opened, a file selected in its
     * directory (by the platform, else by a file manager of the freedesktop.org `FileManager1` D-Bus
     * interface, e.g. Nautilus or Dolphin), or failing that its directory opened. Returns why it
     * could not be; null if it was.
     */
    fun showInFileManager(file: File): String? {
        val desktop = desktop()
        val directory = if (file.isDirectory) file.absoluteFile else file.absoluteFile.parentFile
        return firstSuccess(
            listOfNotNull(
                desktop?.takeIf { it -> !file.isDirectory && it.isSupported(Desktop.Action.BROWSE_FILE_DIR) }?.let { it -> { it.browseFileDirectory(file) } },
                { -> showItemByDbus(file) }.takeIf { _ -> !file.isDirectory },
                desktop?.takeIf { it -> it.isSupported(Desktop.Action.OPEN) }?.let { it -> { it.open(directory) } },
                { xdgOpen(directory) }
            )
        )
    }

    /** Directory chosen by the user in a dialog titled [title], starting in [startPath]; null if cancelled. */
    fun chooseDirectory(startPath: String?, title: String): String? {
        val chooser = JFileChooser(startPath?.takeIf { it -> it.isNotBlank() }).apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
        return when (chooser.showOpenDialog(null)) {
            JFileChooser.APPROVE_OPTION -> chooser.selectedFile.absolutePath
            else -> null
        }
    }

    // ---- Implementation ----

    private fun desktop(): Desktop? = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null

    /** Do the first of [attempts] that does not fail; returns why the last one failed; null if one succeeded. */
    private fun firstSuccess(attempts: List<() -> Unit>): String? {
        var error: String? = null
        for (attempt in attempts) {
            error = try {
                attempt()
                return null
            } catch (e: Exception) {
                e.message ?: e.toString()
            }
        }
        return error
    }

    private fun xdgOpen(file: File) {
        ProcessBuilder(XDG_OPEN, file.absolutePath).start()
    }

    /** Select [file] in a file manager, by the freedesktop.org `FileManager1` D-Bus interface; throws if there is none. */
    private fun showItemByDbus(file: File) {
        val process = ProcessBuilder(
            "dbus-send", "--session", "--print-reply", "--dest=org.freedesktop.FileManager1", "--type=method_call",
            "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems",
            "array:string:${file.absoluteFile.toURI()}", "string:"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it -> it.readText() }
        check(process.waitFor() == 0) { output.trim() }
    }

    private const val XDG_OPEN: String = "xdg-open"
    private const val APP_ICON: String = "/icons/app/splash-logo.png"
}
