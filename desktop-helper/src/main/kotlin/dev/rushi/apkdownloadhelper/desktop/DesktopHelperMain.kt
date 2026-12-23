package dev.rushi.apkdownloadhelper.desktop

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.File
import kotlin.system.exitProcess

/** JSON for the Morphe Desktop helper protocol; unknown fields are ignored, nulls are omitted. */
internal val helperJson: Gson = GsonBuilder().disableHtmlEscaping().create()

fun main(args: Array<String>) {
    val code = when {
        "--morphe-describe" in args -> describe()
        "--morphe-request" in args -> {
            val path = args.getOrNull(args.indexOf("--morphe-request") + 1)
            if (path == null) {
                System.err.println("Missing request file after --morphe-request")
                1
            } else {
                DesktopHelperRunner.run(File(path))
            }
        }
        else -> register()
    }
    exitProcess(code)
}

private fun describe(): Int {
    println(helperJson.toJson(helperRegistration(launch = null)))
    return 0
}

private fun register(): Int = try {
    val jarPath = ownJarPath() ?: error("Cannot find the path of this helper JAR.")
    val dir = desktopHelpersDir().apply { mkdirs() }
    writeAtomically(
        File(dir, "$HELPER_ID.json"),
        helperJson.toJson(helperRegistration(HelperLaunch("jar", jarPath)))
    )
    println("$HELPER_NAME ${helperVersion()} registered in ${dir.absolutePath}")
    0
} catch (error: Throwable) {
    System.err.println("Could not register the helper: ${error.message ?: error.javaClass.simpleName}")
    1
}
