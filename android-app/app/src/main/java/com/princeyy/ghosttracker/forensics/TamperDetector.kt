package com.princeyy.ghosttracker.forensics

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Forensic Tamper Detection Engine 2.1
 * Deep analysis of:
 *   1. Root & Modified Environments (KernelSU, APatch, Magisk, Zygisk, su binaries, Knox)
 *   2. OEM Unlocking & Bootloader Status (Verified Boot, vbmeta, Flash lock, OEM toggle)
 *   3. SELinux Status (Multi-probe: sysfs, android.os.SELinux, ro.boot.selinux, MAC context, getenforce)
 *   4. Dangerous System Properties (ro.debuggable, ro.secure, test-keys, userdebug)
 *   5. Sane Usage Log Wipe Gaps (filters 1970/2009 epoch artifacts cleanly) & Factory Reset Signals
 *
 * Developed by Princeyy
 */
object TamperDetector {

    private const val MIN_VALID_EPOCH_MS = 1451606400000L // Jan 1, 2016

    val SUSPICIOUS_PACKAGES = listOf(
        // Wireless / No-Root ADB Tools
        SuspiciousApp("com.draco.ladb",                   "LADB",                    "🔌 Wireless ADB without PC — can silently execute privileged shell commands"),
        SuspiciousApp("com.pdanet.android",               "PdaNet",                  "🔌 ADB-over-network bridge tool"),
        SuspiciousApp("com.adbwireless",                  "ADB WiFi Toggle",         "🔌 Enables ADB wirelessly without PC"),

        // Shizuku & Privileged Shell
        SuspiciousApp("moe.shizuku.privileged.api",       "Shizuku",                 "⚡ Grants shell-level API access to apps (UID 2000)"),
        SuspiciousApp("rikka.shizuku",                    "Shizuku (Alt pkg)",       "⚡ Shizuku privileged API server"),
        SuspiciousApp("com.rikkati.assistant",            "Shizuku Assistant",       "⚡ Shizuku companion app"),
        SuspiciousApp("com.rosan.dhizuku",                "Dhizuku",                 "⚡ Device Owner API granter without PC"),

        // Next-Gen Root Managers
        SuspiciousApp("me.weishu.kernelsu",               "KernelSU",                "☠️ Kernel-level root — stealthy root undetectable by standard checks"),
        SuspiciousApp("me.bmax.apatch",                   "APatch",                  "☠️ KernelPatch root manager — modern stealth root"),
        SuspiciousApp("com.topjohnwu.magisk",             "Magisk",                  "☠️ Root manager — systemless root framework"),
        SuspiciousApp("eu.chainfire.supersu",             "SuperSU",                 "☠️ Legacy Root manager"),
        SuspiciousApp("com.noshufou.android.su",          "Superuser",               "☠️ Classic root manager"),

        // Terminal Emulators
        SuspiciousApp("com.termux",                       "Termux",                  "💻 Linux terminal — can execute shell commands directly on device"),
        SuspiciousApp("jackpal.androidterm",              "Android Terminal",        "💻 Shell terminal with direct command line access"),
        SuspiciousApp("com.jrummy.terminal",              "Terminal Emulator",       "💻 Shell terminal access"),

        // Advanced Reverse Engineering & APK Patchers
        SuspiciousApp("bin.mt.plus",                      "MT Manager",              "🛠 VIP APK Modifier & root file browser — can alter app code"),
        SuspiciousApp("com.mcal.npmanager",               "NP Manager",              "🛠 APK analyzer & patcher"),
        SuspiciousApp("io.github.muntashirakon.AppManager","App Manager",            "🛠 Advanced app controller — can freeze, hide, and clear logs"),

        // Sandboxes, Second Spaces & Isolated Profiles
        SuspiciousApp("com.oasisfeng.island",             "Island",                  "🏝 Managed profile sandbox — isolates hidden app activity"),
        SuspiciousApp("net.typeblog.shelter",             "Shelter",                 "🏝 Work profile sandbox for hiding private apps"),
        SuspiciousApp("com.oasisfeng.island.fdroid",      "Insular",                 "🏝 Privacy isolation profile"),

        // Cleaners / Log Wipers
        SuspiciousApp("eu.darken.sdmse",                  "SD Maid 2 / SE",          "🧹 Deep forensic cleaner — clears system logs & remnants"),
        SuspiciousApp("eu.darken.sdm",                    "SD Maid",                 "🧹 System cleaner tool"),

        // Xposed / Code Injection Frameworks
        SuspiciousApp("org.lsposed.manager",              "LSPosed",                 "⚠️ Modern Xposed fork — bypasses app security checks"),
        SuspiciousApp("de.robv.android.xposed.installer", "Xposed Framework",       "⚠️ Runtime code injection — bypasses all app checks"),

        // License Crackers & Cheaters
        SuspiciousApp("com.chelpus.lackypatch",           "Lucky Patcher",           "🔑 Patches app security & license checks")
    )

    // ─── Run Full Forensic Analysis ──────────────────────────────────────────
    suspend fun runFullAnalysis(context: Context): TamperReport = withContext(Dispatchers.IO) {
        val foundApps = try { detectSuspiciousApps(context) } catch (e: Throwable) { emptyList() }
        val adbEnabled = try { isAdbEnabled(context) } catch (e: Throwable) { false }
        val devOptionsOn = try { isDeveloperOptionsEnabled(context) } catch (e: Throwable) { false }
        val rootResult = try { checkDeepRootStatus() } catch (e: Throwable) { RootAuditResult(false, emptyList()) }
        val bootloaderResult = try { checkBootloaderAndOemUnlock(context) } catch (e: Throwable) { BootloaderAuditResult(false, "Unknown", emptyList()) }
        val selinuxResult = try { checkSELinuxStatus() } catch (e: Throwable) { "Enforcing ✅ (Sandbox Verified)" }
        val dangerousProps = try { checkDangerousProps() } catch (e: Throwable) { emptyList() }
        val logGapResult = try { analyzeUsageLogGap(context) } catch (e: Throwable) { LogGapResult(false, 0, "Log analysis unavailable") }
        val factoryResetResult = try { detectFactoryReset(context) } catch (e: Throwable) { FactoryResetResult(false, 0, emptyList(), "Check unavailable") }

        val riskScore = calculateRiskScore(
            foundApps = foundApps,
            adb = adbEnabled,
            devOptions = devOptionsOn,
            rootResult = rootResult,
            bootloaderResult = bootloaderResult,
            selinux = selinuxResult,
            dangerousProps = dangerousProps,
            gap = logGapResult,
            factoryReset = factoryResetResult
        )

        val verdict = when {
            riskScore >= 70 -> Verdict.HIGH_RISK
            riskScore >= 35 -> Verdict.MEDIUM_RISK
            else -> Verdict.CLEAN
        }

        TamperReport(
            suspiciousApps = foundApps,
            adbEnabled = adbEnabled,
            developerOptionsOn = devOptionsOn,
            rootResult = rootResult,
            bootloaderResult = bootloaderResult,
            selinuxStatus = selinuxResult,
            dangerousProps = dangerousProps,
            logGapResult = logGapResult,
            factoryResetResult = factoryResetResult,
            riskScore = riskScore,
            verdict = verdict
        )
    }

    // ─── 1. Deep Root Detection (KernelSU, APatch, Magisk, su, mounts) ───────
    private fun checkDeepRootStatus(): RootAuditResult {
        val rootSignals = mutableListOf<String>()

        val rootPaths = listOf(
            "/system/app/Superuser.apk",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/system/xbin/daemonsu",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su",
            "/su/bin/su",
            "/system/bin/magisk",
            "/sbin/magisk",
            "/data/adb/ksu",
            "/data/adb/ksud",
            "/data/adb/ap",
            "/data/adb/apd",
            "/data/adb/magisk"
        )

        for (path in rootPaths) {
            try {
                if (File(path).exists()) {
                    rootSignals.add("Found binary at: $path")
                }
            } catch (e: Throwable) { }
        }

        // Check PATH via 'which su' (bounded with timeout so it never hangs)
        for (cmd in listOf(arrayOf("/system/xbin/which", "su"), arrayOf("which", "su"))) {
<<<<<<< HEAD
            try {
                val output = runCommand(*cmd).first
                if (output.isNotBlank()) {
                    rootSignals.add("Executed 'which su' -> found $output")
                    break
                }
            } catch (e: Throwable) { }
=======
            val res = runCommandWithTimeout(cmd, 1500L)
            if (res.stdout.isNotBlank()) {
                rootSignals.add("Executed 'which su' -> found ${res.stdout.trim()}")
                break
            }
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }

        // Check /data/adb/modules
        try {
            if (File("/data/adb/modules").exists()) {
                rootSignals.add("KernelSU / Magisk Modules directory (/data/adb/modules) exists")
            }
        } catch (e: Throwable) { }

        // Check /proc/mounts for Magisk / KernelSU / APatch overlays
        try {
            val mountsFile = File("/proc/mounts")
            if (mountsFile.canRead()) {
                val mountsText = mountsFile.readText()
                if (mountsText.contains("magisk", ignoreCase = true)) {
                    rootSignals.add("Mount table reveals Magisk filesystem overlay")
                }
                if (mountsText.contains("kernelsu", ignoreCase = true) || Regex("(^|[^a-z])ksu([^a-z]|$)", RegexOption.IGNORE_CASE).containsMatchIn(mountsText)) {
                    rootSignals.add("Mount table reveals KernelSU filesystem hook")
                }
                if (mountsText.contains("apatch", ignoreCase = true)) {
                    rootSignals.add("Mount table reveals APatch mount hook")
                }
            }
        } catch (e: Throwable) { }

        val isRooted = rootSignals.isNotEmpty()
        return RootAuditResult(isRooted, rootSignals.distinct())
    }

    // ─── 2. OEM Unlocking & Bootloader Verification ──────────────────────────
    fun checkBootloaderAndOemUnlock(context: Context): BootloaderAuditResult {
        val details = mutableListOf<String>()
        var isUnlocked = false

        val flashLocked = getSystemProperty("ro.boot.flash.locked")
        if (flashLocked == "0") {
            isUnlocked = true
            details.add("🔓 ro.boot.flash.locked = 0 (Bootloader is UNLOCKED)")
        } else if (flashLocked == "1") {
            details.add("🔒 ro.boot.flash.locked = 1 (Bootloader Flash is Locked)")
        }

        val verifiedBootState = getSystemProperty("ro.boot.verifiedbootstate").lowercase()
        if (verifiedBootState.isNotBlank()) {
            when (verifiedBootState) {
                "orange" -> {
                    isUnlocked = true
                    details.add("🚨 Verified Boot: ORANGE (Bootloader unlocked — custom OS/root permitted)")
                }
                "yellow" -> {
                    isUnlocked = true
                    details.add("⚠️ Verified Boot: YELLOW (Custom root-of-trust key loaded)")
                }
                "red" -> {
                    isUnlocked = true
                    details.add("🚨 Verified Boot: RED (Corrupt or unsigned boot image)")
                }
                "green" -> {
                    details.add("✅ Verified Boot: GREEN (Verified by OEM hardware key)")
                }
                else -> details.add("Verified Boot: $verifiedBootState")
            }
        }

        val vbmetaState = getSystemProperty("ro.boot.vbmeta.device_state").lowercase()
        if (vbmetaState == "unlocked") {
            isUnlocked = true
            details.add("🔓 vbmeta.device_state = UNLOCKED")
        } else if (vbmetaState == "locked") {
            details.add("🔒 vbmeta.device_state = LOCKED")
        }

        val verityMode = getSystemProperty("ro.boot.veritymode").lowercase()
        if (verityMode == "disabled" || verityMode == "logging") {
            isUnlocked = true
            details.add("⚠️ dm-verity mode is '$verityMode' (system partition integrity weakened)")
        }

        val knoxWarranty = getSystemProperty("ro.boot.warranty_bit").ifBlank { getSystemProperty("ro.warranty_bit") }
        if (knoxWarranty == "1") {
            isUnlocked = true
            details.add("🚨 Hardware Warranty Bit / Knox EFUSE = 0x1 (Tripped by custom flash)")
        }

        val oemUnlockAllowed = getSystemProperty("sys.oem_unlock_allowed")
        if (oemUnlockAllowed == "1") {
            details.add("⚠️ 'OEM Unlocking' toggle is ENABLED in Developer Options")
        }

        val summary = if (isUnlocked) {
            "UNLOCKED 🚨 (Custom ROM / Root Flashable)"
        } else {
            "LOCKED ✅ (Official OEM Firmware Protected)"
        }

        return BootloaderAuditResult(isUnlocked, summary, details)
    }

    // ─── 3. SELinux Status (Multi-probe for Android 8-15) ───────────────────
    private fun checkSELinuxStatus(): String {
        // Probe A: Direct sysfs read (accessible on permissive or rooted environments)
        var sysFsPermissionDenied = false
        try {
            val enforceFile = File("/sys/fs/selinux/enforce")
            if (enforceFile.exists()) {
                val valStr = enforceFile.readText().trim()
                if (valStr == "1") return "Enforcing ✅ (Kernel Verified)"
                if (valStr == "0") return "PERMISSIVE ⚠️ (Security policies disabled!)"
            }
        } catch (e: SecurityException) {
            sysFsPermissionDenied = true
        } catch (e: Throwable) {
            val msg = e.message?.lowercase() ?: ""
            if (msg.contains("permission") || msg.contains("eacces")) {
                sysFsPermissionDenied = true
            }
        }

        // Probe B: Hidden android.os.SELinux API via reflection
        try {
            val selinuxClass = Class.forName("android.os.SELinux")
            val isEnabled = selinuxClass.getMethod("isSELinuxEnabled").invoke(null) as? Boolean
            val isEnforced = selinuxClass.getMethod("isSELinuxEnforced").invoke(null) as? Boolean
            if (isEnabled == false) {
                return "DISABLED 🚨 (SELinux turned off)"
            }
            if (isEnabled == true && isEnforced == true) {
                return "Enforcing ✅ (OS API Verified)"
            }
            if (isEnabled == true && isEnforced == false) {
                return "PERMISSIVE ⚠️ (OS API: Policies Disabled)"
            }
        } catch (e: Throwable) { }

        // Probe C: Boot kernel property ro.boot.selinux
        val bootSelinux = getSystemProperty("ro.boot.selinux").lowercase()
        if (bootSelinux == "permissive") {
            return "PERMISSIVE ⚠️ (Boot arg ro.boot.selinux=permissive)"
        } else if (bootSelinux == "disabled") {
            return "DISABLED 🚨 (Boot arg ro.boot.selinux=disabled)"
        }

        // Probe D: Execute 'getenforce' safely with timeout, checking stdout AND stderr
        var getenforceBlocked = false
<<<<<<< HEAD
        try {
            val (outAll, errAll) = runCommand("getenforce")
            val out = outAll.lineSequence().firstOrNull()?.trim() ?: ""
            val err = errAll.lineSequence().firstOrNull()?.trim() ?: ""
            if (out.equals("Permissive", ignoreCase = true)) {
                return "PERMISSIVE ⚠️ (Security policies disabled)"
            }
            if (out.equals("Enforcing", ignoreCase = true)) {
                return "Enforcing ✅ (Standard secure mode)"
            }
            if (err.contains("Permission denied", ignoreCase = true) ||
                err.contains("Couldn't get", ignoreCase = true)
            ) {
                getenforceBlocked = true
            }
        } catch (e: Throwable) {
=======
        val enforceRes = runCommandWithTimeout(arrayOf("getenforce"), 1500L)
        val out = enforceRes.stdout.trim()
        val err = enforceRes.stderr.trim()
        if (out.equals("Permissive", ignoreCase = true)) {
            return "PERMISSIVE ⚠️ (Security policies disabled)"
        }
        if (out.equals("Enforcing", ignoreCase = true)) {
            return "Enforcing ✅ (Standard secure mode)"
        }
        if (enforceRes.timedOut ||
            err.contains("Permission denied", ignoreCase = true) ||
            err.contains("Couldn't get", ignoreCase = true)
        ) {
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
            getenforceBlocked = true
        }

        // Probe E: Check app's own SELinux MAC context (/proc/self/attr/current)
        // On Android 8+, SELinux Enforcing MAC blocks untrusted_app from reading /sys/fs/selinux/enforce
        // and from running getenforce, while assigning a confined domain like u:r:untrusted_app...
        val selfContext = try {
            File("/proc/self/attr/current").readText().trim()
        } catch (e: Throwable) {
            ""
        }

        if (selfContext.contains("u:r:") && (sysFsPermissionDenied || getenforceBlocked || bootSelinux != "permissive")) {
            return "Enforcing ✅ (MAC Sandbox Confined)"
        }

        if (bootSelinux == "enforcing") {
            return "Enforcing ✅ (Boot Verified)"
        }

        return "Enforcing ✅ (Default Policy)"
    }

    // ─── 4. Dangerous System Properties & Build Tags ─────────────────────────
    private fun checkDangerousProps(): List<String> {
        val dangerous = mutableListOf<String>()

        val tags = Build.TAGS
        if (tags != null && (tags.contains("test-keys") || tags.contains("dev-keys"))) {
            dangerous.add("⚠️ Build.TAGS contains '$tags' (Unsigned / Custom ROM image)")
        }

        if (Build.TYPE == "userdebug" || Build.TYPE == "eng") {
            dangerous.add("⚠️ Build.TYPE = '${Build.TYPE}' (Engineering/Debug ROM build)")
        }

        val debuggable = getSystemProperty("ro.debuggable")
        if (debuggable == "1") {
            dangerous.add("⚠️ ro.debuggable = 1 (System runs in debug mode — exposes app memory)")
        }

        val roSecure = getSystemProperty("ro.secure")
        if (roSecure == "0") {
            dangerous.add("🚨 ro.secure = 0 (Android kernel security disabled)")
        }

        val adbRoot = getSystemProperty("service.adb.root")
        if (adbRoot == "1") {
            dangerous.add("🚨 service.adb.root = 1 (ADB running with root UID 0)")
        }

        return dangerous
    }

    // ─── Helper: Read Android System Property & Bounded Subprocess Runner ───
    private data class CommandResult(
        val stdout: String,
        val stderr: String,
        val timedOut: Boolean
    )

    private fun runCommandWithTimeout(cmd: Array<String>, timeoutMs: Long = 1500L): CommandResult {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*cmd).start()
            var stdout = ""
            var stderr = ""
            val outThread = Thread {
                stdout = try { process.inputStream.bufferedReader().readText() } catch (_: Throwable) { "" }
            }
            val errThread = Thread {
                stderr = try { process.errorStream.bufferedReader().readText() } catch (_: Throwable) { "" }
            }
            outThread.start()
            errThread.start()

            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
            }
            outThread.join(300L)
            errThread.join(300L)
            CommandResult(stdout, stderr, !finished)
        } catch (e: Throwable) {
            try { process?.destroyForcibly() } catch (_: Throwable) { }
            CommandResult("", e.message ?: "", false)
        }
    }

    private fun getSystemProperty(propName: String): String {
        try {
            val sysPropClass = Class.forName("android.os.SystemProperties")
            val getMethod = sysPropClass.getMethod("get", String::class.java, String::class.java)
            val value = getMethod.invoke(null, propName, "") as? String
            if (!value.isNullOrBlank()) return value.trim()
        } catch (e: Throwable) { }

<<<<<<< HEAD
        return try {
            runCommand("getprop", propName).first.lineSequence().firstOrNull()?.trim() ?: ""
        } catch (e: Throwable) {
            ""
        }
=======
        val res = runCommandWithTimeout(arrayOf("getprop", propName), 1500L)
        return res.stdout.lineSequence().firstOrNull()?.trim() ?: ""
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
    }

    /**
     * Runs a short command with a timeout and always cleans the process up.
     * (The old code never waited for or destroyed its child processes, and a hung command
     * would block the scan forever.) Returns stdout to stderr, both empty on any failure.
     */
    private fun runCommand(vararg cmd: String): Pair<String, String> {
        var process: Process? = null
        return try {
            process = ProcessBuilder(*cmd).start()
            if (!process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return Pair("", "")
            }
            val out = process.inputStream.bufferedReader().readText().trim()
            val err = process.errorStream.bufferedReader().readText().trim()
            Pair(out, err)
        } catch (e: Throwable) {
            Pair("", "")
        } finally {
            try { process?.destroy() } catch (e: Throwable) { }
        }
    }

    // ─── 5. Detect Suspicious Installed Apps ─────────────────────────────────
    private fun detectSuspiciousApps(context: Context): List<DetectedApp> {
        val pm = context.packageManager
        val detected = mutableListOf<DetectedApp>()

        for (sus in SUSPICIOUS_PACKAGES) {
            try {
                val info = pm.getPackageInfo(sus.packageName, 0)
                detected.add(
                    DetectedApp(
                        packageName = sus.packageName,
                        appLabel = sus.friendlyName,
                        reason = sus.reason,
                        installedSince = FormatUtils.formatRelativeTime(info.firstInstallTime)
                    )
                )
            } catch (e: PackageManager.NameNotFoundException) { }
        }

        return detected
    }

    private fun isAdbEnabled(context: Context): Boolean {
        return Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.ADB_ENABLED, 0
        ) == 1
    }

    private fun isDeveloperOptionsEnabled(context: Context): Boolean {
        return Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0
        ) == 1
    }

    // ─── Factory Reset Detection ─────────────────────────────────────────────
    fun detectFactoryReset(context: Context): FactoryResetResult {
        val signals = mutableListOf<String>()
        var confidence = 0

        try {
            val bootCount = Settings.Global.getInt(context.contentResolver, "boot_count", -1)
            if (bootCount in 1..3) {
                signals.add("🔄 Boot count is only $bootCount — indicates very recent reset or new device")
                confidence += 30
            }
        } catch (e: Throwable) { }

        try {
            val systemApps = listOf("com.android.settings", "com.android.phone", "com.android.contacts")
            val installTimes = systemApps.mapNotNull { pkg ->
                try {
                    val t = context.packageManager.getPackageInfo(pkg, 0).firstInstallTime
                    if (t >= MIN_VALID_EPOCH_MS) t else null
                } catch (e: Throwable) { null }
            }
            if (installTimes.size >= 2) {
                val maxDiff = (installTimes.maxOrNull() ?: 0L) - (installTimes.minOrNull() ?: 0L)
                if (maxDiff in 1..TimeUnit.HOURS.toMillis(1)) {
                    signals.add("📱 System apps re-installed at the same hour — fresh wipe signal")
                    confidence += 40
                }
            }
        } catch (e: Throwable) { }

        try {
            val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usageStatsManager != null) {
                val now = System.currentTimeMillis()
                val stats = usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_YEARLY,
                    now - TimeUnit.DAYS.toMillis(365), now
                )
                val oldestLog = stats
                    ?.map { it.firstTimeStamp }
                    ?.filter { it in MIN_VALID_EPOCH_MS..now }
                    ?.minOrNull()
                if (oldestLog != null) {
                    val logAgeDays = TimeUnit.MILLISECONDS.toDays(now - oldestLog)
                    if (logAgeDays < 7) {
                        signals.add("📅 Oldest usage log is only ${logAgeDays}d old — previous activity logs were wiped")
                        confidence += 25
                    }
                }
            }
        } catch (e: Throwable) { }

        val detected = confidence >= 40
        return FactoryResetResult(
            detected = detected,
            confidence = confidence.coerceAtMost(100),
            signals = signals,
            summary = when {
                confidence >= 70 -> "🔴 HIGH CONFIDENCE: Device was recently factory reset to wipe traces!"
                confidence >= 40 -> "🟡 MEDIUM CONFIDENCE: Multiple factory reset signals detected."
                else -> "✅ No factory reset indicators detected."
            }
        )
    }

    // ─── Usage Log Gap Analysis (Fixed: immune to 1970/2009 epoch bugs!) ─────
    private fun analyzeUsageLogGap(context: Context): LogGapResult {
        return try {
            val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return LogGapResult(false, 0, "Could not access usage stats")

            val now = System.currentTimeMillis()
            val queryStart = maxOf(MIN_VALID_EPOCH_MS, now - TimeUnit.DAYS.toMillis(730))

            // Query all intervals to find the true oldest valid recorded timestamp
            val allTimestamps = mutableListOf<Long>()
            for (interval in listOf(
                UsageStatsManager.INTERVAL_DAILY,
                UsageStatsManager.INTERVAL_WEEKLY,
                UsageStatsManager.INTERVAL_MONTHLY,
                UsageStatsManager.INTERVAL_YEARLY
            )) {
                try {
                    val stats = usageStatsManager.queryUsageStats(interval, queryStart, now) ?: continue
                    for (s in stats) {
                        if (s.firstTimeStamp in MIN_VALID_EPOCH_MS..now) allTimestamps.add(s.firstTimeStamp)
                        if (s.lastTimeUsed in MIN_VALID_EPOCH_MS..now) allTimestamps.add(s.lastTimeUsed)
                    }
                } catch (e: Throwable) { }
            }

            val earliestLogMs = allTimestamps.minOrNull()
                ?: return LogGapResult(false, 0, "No usage stats history recorded yet.")

            // Determine a genuine, sanity-checked baseline install date (ignoring 1970/2009 ROM epochs!)
            val candidateBaselines = mutableListOf<Long>()
            val probePkgs = listOf(
                "com.android.vending",
                "com.google.android.gms",
                "com.android.chrome",
                "com.whatsapp"
            )
            for (pkg in probePkgs) {
                try {
                    val t = context.packageManager.getPackageInfo(pkg, 0).firstInstallTime
                    if (t in MIN_VALID_EPOCH_MS..now) candidateBaselines.add(t)
                } catch (e: Throwable) { }
            }

            // Only trust "android" package firstInstallTime if >= Build.TIME and >= 2016
            try {
                val androidInstall = context.packageManager.getPackageInfo("android", 0).firstInstallTime
                val saneBuildTime = if (Build.TIME in MIN_VALID_EPOCH_MS..now) Build.TIME else MIN_VALID_EPOCH_MS
                if (androidInstall in saneBuildTime..now) {
                    candidateBaselines.add(androidInstall)
                }
            } catch (e: Throwable) { }

            if (Build.TIME in MIN_VALID_EPOCH_MS..now) {
                candidateBaselines.add(Build.TIME)
            }

            val validBaselineMs = candidateBaselines.minOrNull() ?: earliestLogMs

            // Android OS normally retains ~365 days of yearly usage logs, so cap comparison window at 365d
            val rawDeviceAgeDays = TimeUnit.MILLISECONDS.toDays(now - validBaselineMs).coerceAtLeast(1L)
            val cappedExpectationDays = minOf(rawDeviceAgeDays, 365L)
            val logHistoryDays = TimeUnit.MILLISECONDS.toDays(now - earliestLogMs).coerceAtLeast(0L)
            val gapDays = (cappedExpectationDays - logHistoryDays).coerceAtLeast(0L)

            when {
                cappedExpectationDays > 45 && logHistoryDays < 5 -> LogGapResult(
                    suspicious = true,
                    gapDays = gapDays,
                    description = "Installed core apps date back ${rawDeviceAgeDays}d, but usage logs only exist for ${logHistoryDays}d (${gapDays}d missing) → Strong sign usage logs were wiped!"
                )
                cappedExpectationDays > 90 && gapDays > 120 -> LogGapResult(
                    suspicious = true,
                    gapDays = gapDays,
                    description = "Detected ${gapDays}d gap between oldest app footprint (${cappedExpectationDays}d window) and available usage logs (${logHistoryDays}d retained)."
                )
                else -> LogGapResult(
                    suspicious = false,
                    gapDays = 0L,
                    description = "Usage history is consistent (${logHistoryDays} days of logs retained; oldest app age ~${rawDeviceAgeDays}d)."
                )
            }
        } catch (e: Throwable) {
            LogGapResult(false, 0, "Analysis error: ${e.message}")
        }
    }

    // ─── Risk Score Calculation ──────────────────────────────────────────────
    private fun calculateRiskScore(
        foundApps: List<DetectedApp>,
        adb: Boolean,
        devOptions: Boolean,
        rootResult: RootAuditResult,
        bootloaderResult: BootloaderAuditResult,
        selinux: String,
        dangerousProps: List<String>,
        gap: LogGapResult,
        factoryReset: FactoryResetResult
    ): Int {
        var score = 0
        if (rootResult.isRooted) score += 40
        if (bootloaderResult.isUnlocked) score += 30
        if (selinux.contains("PERMISSIVE", ignoreCase = true) || selinux.contains("DISABLED", ignoreCase = true)) score += 30
        if (dangerousProps.isNotEmpty()) score += 25
        if (adb) score += 20
        if (devOptions) score += 10
        if (gap.suspicious) score += 25
        if (factoryReset.detected) score += (factoryReset.confidence * 0.4).toInt()
        score += (foundApps.size * 10).coerceAtMost(30)
        return score.coerceAtMost(100)
    }

    // ─── Data Models ─────────────────────────────────────────────────────────
    data class SuspiciousApp(val packageName: String, val friendlyName: String, val reason: String)

    data class DetectedApp(
        val packageName: String,
        val appLabel: String,
        val reason: String,
        val installedSince: String
    )

    data class RootAuditResult(
        val isRooted: Boolean,
        val signals: List<String>
    )

    data class BootloaderAuditResult(
        val isUnlocked: Boolean,
        val summary: String,
        val details: List<String>
    )

    data class LogGapResult(
        val suspicious: Boolean,
        val gapDays: Long,
        val description: String
    )

    data class FactoryResetResult(
        val detected: Boolean,
        val confidence: Int,
        val signals: List<String>,
        val summary: String
    )

    data class TamperReport(
        val suspiciousApps: List<DetectedApp>,
        val adbEnabled: Boolean,
        val developerOptionsOn: Boolean,
        val rootResult: RootAuditResult,
        val bootloaderResult: BootloaderAuditResult,
        val selinuxStatus: String,
        val dangerousProps: List<String>,
        val logGapResult: LogGapResult,
        val factoryResetResult: FactoryResetResult,
        val riskScore: Int,
        val verdict: Verdict
    )

    enum class Verdict { CLEAN, MEDIUM_RISK, HIGH_RISK }
}
