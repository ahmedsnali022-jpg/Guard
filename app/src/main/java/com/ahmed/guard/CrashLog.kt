package com.ahmed.guard

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records the last uncaught exception in the app's own storage and keeps it
 * until the app is opened again, so a crash that never reaches the screen can
 * still be read and copied instead of guessed at.
 */
object CrashLog {
    private const val NAME = "last-crash.txt"

    private fun file(ctx: Context): File = File(ctx.filesDir, NAME)

    private fun stageFile(ctx: Context): File = File(ctx.filesDir, "last-stage.txt")

    /**
     * A breadcrumb at each step of starting up. A crash already writes itself down; an
     * app that is killed or frozen writes nothing, so this is what is left to read.
     */
    fun stage(ctx: Context, what: String) {
        runCatching {
            val at = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            stageFile(ctx).writeText("$at  $what")
        }
    }

    /** The last step reached, when the app never got to the end of a start. */
    fun lastStage(ctx: Context): String? = runCatching {
        val f = stageFile(ctx)
        if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    /** The app is up and drew its screen, so the breadcrumbs are no longer a fault. */
    fun started(ctx: Context) {
        runCatching { stageFile(ctx).delete() }
    }

    /** Call first thing in Application.onCreate, before anything else can throw. */
    fun install(ctx: Context) {
        val app = ctx.applicationContext ?: ctx
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val handler = Thread.UncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            // Hand back to the system so the process still dies normally.
            if (previous != null) previous.uncaughtException(thread, error)
        }
        Thread.setDefaultUncaughtExceptionHandler(handler)
    }

    private fun write(ctx: Context, thread: Thread, error: Throwable) {
        val trace = StringWriter().also { sw -> error.printStackTrace(PrintWriter(sw)) }.toString()
        val version = runCatching {
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        }.getOrDefault("?")
        val head = buildString {
            append("When: ").append(
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            ).append('\n')
            append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append(", Android ").append(Build.VERSION.RELEASE)
            append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("Device owner: ").append(version).append('\n')
            append("Thread: ").append(thread.name).append("\n\n")
        }
        runCatching { file(ctx).writeText(head + trace) }
    }

    fun last(ctx: Context): String? = runCatching {
        val f = file(ctx)
        if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    fun clear(ctx: Context) {
        runCatching { file(ctx).delete() }
    }
}
