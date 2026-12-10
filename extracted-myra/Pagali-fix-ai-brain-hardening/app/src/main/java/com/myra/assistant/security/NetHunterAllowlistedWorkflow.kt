package com.myra.assistant.security

import java.net.URI
import java.util.Locale

data class NetHunterTaskSpec(val id: String, val title: String, val arguments: List<String>, val targetScope: String) {
    val commandPath = "/data/data/com.termux/files/usr/bin/nethunter"
    val workingDirectory = "/data/data/com.termux/files/home"
}

/** Fixed Kali CLI profiles via NetHunter Rootless (proot); not Android root or custom-kernel access. */
object NetHunterAllowlistedWorkflow {
    private const val DOWNLOAD_ROOT = "/sdcard/Download/"

    fun createTask(tool: String, target: String = "", rulesPath: String = "", apkPath: String = "", userConfirmedExactScope: Boolean): Result<NetHunterTaskSpec> = runCatching {
        require(userConfirmedExactScope) { "इस NetHunter task के लिए exact target/file की स्पष्ट पुष्टि आवश्यक है।" }
        when (tool.trim().lowercase(Locale.ROOT)) {
            "preflight" -> NetHunterTaskSpec(
                "nethunter_rootless_preflight",
                "NetHunter Rootless tool and storage preflight",
                listOf(
                    "sh", "-c",
                    "for t in sqlmap nikto yara apktool jadx; do if command -v \"\$t\" >/dev/null 2>&1; then printf 'AVAILABLE %s: ' \"\$t\"; command -v \"\$t\"; else printf 'MISSING %s\\n' \"\$t\"; fi; done; if test -d /sdcard/Download && test -r /sdcard/Download; then echo 'DOWNLOADS_READABLE yes'; else echo 'DOWNLOADS_READABLE no'; fi; if test -w /sdcard/Download; then echo 'DOWNLOADS_WRITABLE yes'; else echo 'DOWNLOADS_WRITABLE no'; fi; if test -d /sdcard/Download/MyraAnalysis && test -w /sdcard/Download/MyraAnalysis; then echo 'ANALYSIS_OUTPUT_WRITABLE yes'; else echo 'ANALYSIS_OUTPUT_WRITABLE no_or_not_created'; fi"
                ),
                "Kali Rootless command availability and shared Downloads access only"
            )
            "sqlmap" -> {
                val url = validateLabUrl(target)
                NetHunterTaskSpec("nethunter_sqlmap_lab", "SQLMap low-impact lab banner check",
                    verifiedToolArguments("sqlmap", listOf("--batch", "--risk=1", "--level=1", "--threads=1", "--timeout=5", "--retries=0", "--banner", "--url", url)), url)
            }
            "nikto" -> {
                val url = validateLabUrl(target)
                NetHunterTaskSpec("nethunter_nikto_lab", "Nikto bounded lab web-server check",
                    verifiedToolArguments("nikto", listOf("-host", url, "-nointeractive", "-maxtime", "2m", "-Tuning", "123b")), url)
            }
            "yara" -> {
                val rules = validateDownloadFile(rulesPath, setOf("yar", "yara"))
                val file = validateDownloadFile(target, null)
                NetHunterTaskSpec("nethunter_yara_rules_scan", "YARA rules scan of one local file",
                    verifiedToolArguments("yara", listOf("-a", "30", "-p", "1", rules, file), targetFile = file, maxTargetBytes = 50L * 1024L * 1024L),
                    "rules=$rules; target=$file; 30-second timeout; 50 MB max file")
            }
            "apktool" -> {
                val apk = validateDownloadFile(apkPath, setOf("apk"))
                val name = safeBaseName(apk)
                NetHunterTaskSpec("nethunter_apktool_local_apk", "Apktool local APK decode",
                    verifiedToolArguments("apktool", listOf("d", apk, "-o", "$DOWNLOAD_ROOT/MyraAnalysis/$name-apktool"), "$DOWNLOAD_ROOT/MyraAnalysis/$name-apktool", apk, 200L * 1024L * 1024L), apk)
            }
            "jadx" -> {
                val apk = validateDownloadFile(apkPath, setOf("apk"))
                val name = safeBaseName(apk)
                NetHunterTaskSpec("nethunter_jadx_local_apk", "JADX local APK source analysis",
                    verifiedToolArguments("jadx", listOf("-d", "$DOWNLOAD_ROOT/MyraAnalysis/$name-jadx", apk), "$DOWNLOAD_ROOT/MyraAnalysis/$name-jadx", apk, 200L * 1024L * 1024L), apk)
            }
            else -> error("केवल preflight, sqlmap, nikto, yara, apktool या jadx NetHunter profile स्वीकार हैं।")
        }
    }

    /**
     * Static shell wrapper: checks the exact allowlisted binary before execution and,
     * for APK analyzers, verifies the expected output directory after a zero exit.
     * All user-controlled values remain separate argv entries, never shell source.
     */
    private fun verifiedToolArguments(
        tool: String,
        arguments: List<String>,
        expectedOutputDirectory: String = "",
        targetFile: String = "",
        maxTargetBytes: Long = 0L,
    ): List<String> {
        val script = "tool=\"\\$1\"; expected=\"\\$2\"; target_file=\"\\$3\"; max_bytes=\"\\$4\"; shift 4; " +
            "if ! command -v \"\\$tool\" >/dev/null 2>&1; then echo \"MISSING_TOOL:\\$tool\"; exit 127; fi; " +
            "if [ -n \"\\$target_file\" ]; then if [ ! -f \"\\$target_file\" ]; then echo \"TARGET_FILE_MISSING:\\$target_file\"; exit 6; fi; " +
            "if [ \"\\$max_bytes\" -gt 0 ]; then size=\$(wc -c < \"\\$target_file\"); if [ \"\\$size\" -gt \"\\$max_bytes\" ]; then echo \"TARGET_TOO_LARGE:\\$size bytes; max \\$max_bytes\"; exit 7; fi; fi; fi; " +
            "if [ -n \"\\$expected\" ]; then parent=\"\\${expected%/*}\"; if [ ! -d \"\\$parent\" ] && ! mkdir -p \"\\$parent\"; then echo \"OUTPUT_PARENT_NOT_WRITABLE:\\$parent\"; exit 5; fi; if [ ! -w \"\\$parent\" ]; then echo \"OUTPUT_PARENT_NOT_WRITABLE:\\$parent\"; exit 5; fi; fi; " +
            "if [ -n \"\\$expected\" ] && [ -e \"\\$expected\" ]; then echo \"OUTPUT_ALREADY_EXISTS:\\$expected\"; exit 3; fi; " +
            "\"\\$tool\" \"\\$@\"; rc=\\$?; if [ \\"\\$rc\\" -ne 0 ]; then echo \"TOOL_EXIT:\\$rc\"; exit \\"\\$rc\\"; fi; " +
            "if [ -n \"\\$expected\" ]; then if [ -d \"\\$expected\" ]; then echo \"OUTPUT_VERIFIED_DIR:\\$expected\"; else echo \"OUTPUT_MISSING_DIR:\\$expected\"; exit 4; fi; fi; " +
            "echo \"TOOL_EXECUTION_VERIFIED:\\$tool\"; exit 0"
        return listOf("sh", "-c", script, "myra-verified-runner", tool, expectedOutputDirectory, targetFile, maxTargetBytes.toString()) + arguments
    }

    private fun validateLabUrl(raw: String): String {
        val value = raw.trim()
        require(value.length in 10..240) { "Lab URL 10 से 240 characters का होना चाहिए।" }
        val uri = URI(value)
        require(uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https")) { "केवल http/https lab URL स्वीकार है।" }
        require(uri.userInfo.isNullOrBlank() && uri.rawFragment.isNullOrBlank()) { "Lab URL में credentials या fragment स्वीकार नहीं हैं।" }
        val host = uri.host?.lowercase(Locale.ROOT) ?: error("Lab URL में valid host नहीं है।")
        require(isPrivateOrLoopbackIpv4(host)) { "केवल localhost या private RFC1918 IPv4 lab target स्वीकार है; public/domain target blocked है।" }
        require(uri.port == -1 || uri.port in setOf(80, 443, 3000, 5000, 8000, 8080, 8443, 8888)) { "Lab port allowlist में नहीं है।" }
        return uri.toASCIIString()
    }

    private fun isPrivateOrLoopbackIpv4(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1") return true
        val parts = host.split(".")
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 } || parts.zip(octets).any { (s, n) -> s != n.toString() }) return false
        val (a, b) = octets
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    private fun validateDownloadFile(raw: String, extensions: Set<String>?): String {
        val value = raw.trim()
        require(value.startsWith(DOWNLOAD_ROOT) && value.length <= 220) { "File path केवल /sdcard/Download/ के अंदर स्वीकार है।" }
        require(!value.contains("..") && !value.contains('\\') && value.matches(Regex("/sdcard/Download/[A-Za-z0-9._/-]+"))) {
            "File path में unsafe characters या traversal स्वीकार नहीं है।"
        }
        val leaf = value.substringAfterLast('/')
        require(leaf.isNotBlank() && leaf != "." && leaf != "..") { "File name invalid है।" }
        if (extensions != null) {
            val extension = leaf.substringAfterLast('.', "").lowercase(Locale.ROOT)
            require(extension in extensions) { "File extension ${extensions.joinToString("/")} होना चाहिए।" }
        }
        return value
    }

    private fun safeBaseName(path: String): String = path.substringAfterLast('/').substringBeforeLast('.').take(80).ifBlank { "local-app" }
}
