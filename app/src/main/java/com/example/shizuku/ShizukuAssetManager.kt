package com.example.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.uhid.UhidBusEngine
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class BuiltInScript(
    val assetName: String,
    val displayName: String,
    val summary: String
) {
    RISH("rish", "rish", "Rikka Shell (rish) interactive wrapper & UHID bridge"),
    SHIZUKU_SH("shizuku.sh", "shizuku.sh", "Shizuku environment check, /dev/uhid probe & starter script")
}

data class ScriptMetadata(
    val script: BuiltInScript,
    val provisionedPath: String,
    val executable: Boolean,
    val sizeBytes: Long,
    val sha256Short: String,
    val content: String
)

data class ShellEnvironmentStatus(
    val shizukuInstalled: Boolean,
    val shizukuPackageFound: String?,
    val devUhidExists: Boolean,
    val devUhidWritable: Boolean,
    val binDirPath: String,
    val scripts: List<ScriptMetadata>
)

data class ShellExecutionResult(
    val command: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val durationMs: Long
)

class ShizukuAssetManager(private val context: Context) {

    private val binDir: File
        get() = File(context.filesDir, "bin").apply { mkdirs() }

    suspend fun ensureProvisionedAndInspect(): ShellEnvironmentStatus = withContext(Dispatchers.IO) {
        val loadedScripts = BuiltInScript.entries.map { script ->
            val assetBytes = context.assets.open(script.assetName).use { it.readBytes() }
            val outFile = File(binDir, script.assetName)
            outFile.writeBytes(assetBytes)
            outFile.setReadable(true, false)
            outFile.setExecutable(true, false)

            ScriptMetadata(
                script = script,
                provisionedPath = outFile.absolutePath,
                executable = outFile.canExecute(),
                sizeBytes = outFile.length(),
                sha256Short = sha256(assetBytes).take(16),
                content = assetBytes.toString(Charsets.UTF_8)
            )
        }

        val shizukuCandidates = listOf("moe.shizuku.privileged.api", "rikka.shizuku")
        val foundPkg = shizukuCandidates.firstOrNull { isPackageInstalled(it) }
        val devUhid = File("/dev/uhid")

        ShellEnvironmentStatus(
            shizukuInstalled = foundPkg != null,
            shizukuPackageFound = foundPkg,
            devUhidExists = devUhid.exists(),
            devUhidWritable = devUhid.canRead() && devUhid.canWrite(),
            binDirPath = binDir.absolutePath,
            scripts = loadedScripts
        )
    }

    suspend fun runScriptCommand(rawCommand: String): ShellExecutionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        ensureProvisionedAndInspect()
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return@withContext ShellExecutionResult(trimmed, "", "Empty command", 1, 0L)
        }

        // Rewrite leading "rish" or "shizuku.sh" to invoke the provisioned executable inside binDir
        val resolvedCmd = when {
            trimmed == "rish" || trimmed.startsWith("rish ") ->
                "sh \"${File(binDir, "rish").absolutePath}\" ${trimmed.removePrefix("rish").trim()}"
            trimmed == "shizuku.sh" || trimmed.startsWith("shizuku.sh ") ->
                "sh \"${File(binDir, "shizuku.sh").absolutePath}\" ${trimmed.removePrefix("shizuku.sh").trim()}"
            else -> trimmed
        }

        val pb = ProcessBuilder("/system/bin/sh", "-c", resolvedCmd)
        pb.directory(binDir)
        pb.environment()["RISH_APPLICATION_ID"] = context.packageName
        pb.environment()["PATH"] = "${binDir.absolutePath}:${System.getenv("PATH") ?: "/system/bin:/vendor/bin"}"

        val result = runCatching {
            val process = pb.start()
            val stdout = process.inputStream.bufferedReader().readText()
            val stderr = process.errorStream.bufferedReader().readText()
            val exitCode = process.waitFor()

            // Bridge UHID_EMIT lines from rish directly into UhidBusEngine
            stdout.lineSequence().forEach { line ->
                if (line.startsWith("UHID_EMIT:")) {
                    parseAndDispatchUhidEmit(line)
                }
            }

            ShellExecutionResult(
                command = trimmed,
                stdout = stdout.trimEnd(),
                stderr = stderr.trimEnd(),
                exitCode = exitCode,
                durationMs = System.currentTimeMillis() - start
            )
        }.getOrElse { err ->
            ShellExecutionResult(
                command = trimmed,
                stdout = "",
                stderr = err.message ?: "Process execution failed",
                exitCode = 127,
                durationMs = System.currentTimeMillis() - start
            )
        }
        result
    }

    fun getScriptBytes(script: BuiltInScript): ByteArray {
        return context.assets.open(script.assetName).use { it.readBytes() }
    }

    private fun parseAndDispatchUhidEmit(line: String) {
        val parts = line.split(":")
        var dx = 0
        var dy = 0
        var btn = 0
        parts.forEach { token ->
            when {
                token.startsWith("DX=") -> dx = token.removePrefix("DX=").toIntOrNull() ?: 0
                token.startsWith("DY=") -> dy = token.removePrefix("DY=").toIntOrNull() ?: 0
                token.startsWith("BTN=") -> btn = token.removePrefix("BTN=").toIntOrNull() ?: 0
            }
        }
        UhidBusEngine.emitDirectUhidDelta(dx, dy, btn)
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
