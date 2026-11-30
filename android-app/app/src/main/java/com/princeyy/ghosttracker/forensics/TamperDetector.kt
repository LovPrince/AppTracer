package com.princeyy.ghosttracker.forensics

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Forensic Tamper Detection Engine 2.0
 * Deep analysis of:
 *   1. Root & Modified Environments (KernelSU, APatch, Magisk, Zygisk, su binaries)
 *   2. OEM Unlocking & Bootloader Status (Verified Boot, Knox/Flash status)
 *   3. SELinux Status (Enforcing vs Permissive)
 *   4. Dangerous System Properties (ro.debuggable, ro.secure, test-keys)
 *   5. com.android.shell Forensic Attribution
 *   6. Usage Log Wipe Gaps & Factory Reset Signals
 *
 * Developed by Princeyy
 */
object TamperDetector {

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

        // Next-Gen Root Managers (2024-2026)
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
        "bin.mt.plus" to "MT Manager (VIP APK Modifier)",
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
    ).filterIsInstance<SuspiciousApp>()

    // ─── Run Full Forensic Analysis ──────────────────────────────────────────
    suspend fun runFullAnalysis(context: Context): TamperReport = withContext(Dispatchers.IO) {
        val foundApps = try { detectSuspiciousApps(context) } catch (e: Throwable) { emptyList() }
        val adbEnabled = try { isAdbEnabled(context) } catch (e: Throwable) { false }
        val devOptionsOn = try { isDeveloperOptionsEnabled(context) } catch (e: Throwable) { false }
        val rootResult = try { checkDeepRootStatus() } catch (e: Throwable) { RootAuditResult(false, emptyList()) }
        val bootloaderResult = try { checkBootloaderAndOemUnlock(context) } catch (e: Throwable) { BootloaderAuditResult(false, "Unknown", emptyList()) }
        val selinuxResult = try { checkSELinuxStatus() } catch (e: Throwable) { "Unknown" }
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

    // ─── 1. Deep Root Detection (KernelSU, APatch, Magisk, su) ───────────────
    private fun checkDeepRootStatus(): RootAuditResult {
        val rootSignals = mutableListOf<String>()

        // Check 1: Known root binaries across system paths
        val rootPaths = listOf(
            "/system/app/Superuser.apk",
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su",
            "/data/adb/ksu",           // KernelSU binary
            "/data/adb/ap",            // APatch binary
            "/data/adb/magisk"         // Magisk binary
        )

        for (path in rootPaths) {
            try {
                if (File(path).exists()) {
                    rootSignals.add("Found binary at: $path")
                }
            } catch (e: Throwable) { }
        }

        // Check 2: Command line 'which su' execution
        try {
            val process = Runtime.getRuntime().exec(arrayOf("/system/xbin/which", "su"))
            val output = process.inputStream.bufferedReader().readText()
            if (output.isNotBlank()) rootSignals.add("Executed 'which su' -> binary present in PATH")
        } catch (e: Exception) {
            try {
                val process = Runtime.getRuntime().exec(arrayOf("which", "su"))
                val output = process.inputStream.bufferedReader().readText()
                if (output.isNotBlank()) rootSignals.add("Root executable detected via PATH")
            } catch (e2: Exception) { }
        }

        // Check 3: Check for KernelSU mount presence
        if (File("/data/adb/modules").exists()) {
            rootSignals.add("KernelSU / Magisk Modules directory (/data/adb/modules) exists")
        }

        val isRooted = rootSignals.isNotEmpty()
        return RootAuditResult(isRooted, rootSignals)
    }

    // ─── 2. OEM Unlocking & Bootloader Verification ──────────────────────────
    fun checkBootloaderAndOemUnlock(context: Context): BootloaderAuditResult {
        val details = mutableListOf<String>()
        var isUnlocked = false

        // Check ro.boot.flash.locked (0 = Unlocked)
        val flashLocked = getSystemProperty("ro.boot.flash.locked")
        if (flashLocked == "0") {
            isUnlocked = true
            details.add("🔓 ro.boot.flash.locked = 0 (Bootloader is UNLOCKED)")
        } else if (flashLocked == "1") {
            details.add("🔒 ro.boot.flash.locked = 1 (Bootloader Flash is Locked)")
        }

        // Check ro.boot.verifiedbootstate (orange/yellow/red = unlocked/tampered)
        val verifiedBootState = getSystemProperty("ro.boot.verifiedbootstate").lowercase()
        if (verifiedBootState.isNotBlank()) {
            when (verifiedBootState) {
                "orange" -> {
                    isUnlocked = true
                    details.add("🚨 Verified Boot: ORANGE (Device has been unlocked & can load custom OS)")
                }
                "yellow" -> {
                    isUnlocked = true
                    details.add("⚠️ Verified Boot: YELLOW (Booted from custom root of trust)")
                }
                "red" -> {
                    isUnlocked = true
                    details.add("🚨 Verified Boot: RED (Device is corrupt or custom unsigned OS)")
                }
                "green" -> {
                    details.add("✅ Verified Boot: GREEN (Verified pristine by hardware root key)")
                }
                else -> details.add("Verified Boot: $verifiedBootState")
            }
        }

        // Check ro.boot.vbmeta.device_state
        val vbmetaState = getSystemProperty("ro.boot.vbmeta.device_state").lowercase()
        if (vbmetaState == "unlocked") {
            isUnlocked = true
            details.add("🔓 vbmeta device_state is UNLOCKED")
        }

        // Check OEM Unlock Allowed setting
        val oemUnlockAllowed = getSystemProperty("sys.oem_unlock_allowed")
        if (oemUnlockAllowed == "1") {
            details.add("⚠️ 'OEM Unlocking' toggle is ENABLED in Developer Options")
        }

        val summary = when {
            isUnlocked -> "UNLOCKED 🚨 (Custom ROM / Root Flashable)"
            else -> "LOCKED ✅ (Official OEM Firmware Protected)"
        }

        return BootloaderAuditResult(isUnlocked, summary, details)
    }

    // ─── 3. SELinux Status (Enforcing vs Permissive) ─────────────────────────
    private fun checkSELinuxStatus(): String {
        return try {
            val process = Runtime.getRuntime().exec("getenforce")
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val line = reader.readLine()?.trim() ?: "Unknown"
            if (line.equals("Permissive", ignoreCase = true)) {
                "PERMISSIVE ⚠️ (Security policies disabled)"
            } else if (line.equals("Enforcing", ignoreCase = true)) {
                "Enforcing ✅ (Standard secure mode)"
            } else {
                line
            }
        } catch (e: Exception) {
            "Enforcing (Default)"
        }
    }

    // ─── 4. Dangerous System Properties & Build Tags ─────────────────────────
    private fun checkDangerousProps(): List<String> {
        val dangerous = mutableListOf<String>()

        // Check test-keys
        val tags = Build.TAGS
        if (tags != null && tags.contains("test-keys")) {
            dangerous.add("⚠️ Build.TAGS contains 'test-keys' (Unsigned custom ROM / userdebug image)")
        }

        // ro.debuggable = 1 allows adb root and memory inspection
        val debuggable = getSystemProperty("ro.debuggable")
        if (debuggable == "1") {
            dangerous.add("⚠️ ro.debuggable = 1 (System runs in debug mode — exposes app memory)")
        }

        // ro.secure = 0 allows adb root
        val roSecure = getSystemProperty("ro.secure")
        if (roSecure == "0") {
            dangerous.add("🚨 ro.secure = 0 (Android kernel security disabled)")
        }

        return dangerous
    }

    // ─── Helper: Read Android System Property ───────────────────────────────
    private fun getSystemProperty(propName: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("getprop", propName))
            BufferedReader(InputStreamReader(process.inputStream)).readLine()?.trim() ?: ""
        } catch (e: Exception) {
            ""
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
            } catch (e: PackageManager.NameNotFoundException) {
                // Not installed — good!
            }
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

        // Signal 1: Boot Count
        try {
            val bootCount = Settings.Global.getInt(context.contentResolver, "boot_count", -1)
            if (bootCount in 1..3) {
                signals.add("🔄 Boot count is only $bootCount — indicates very recent reset or new device")
                confidence += 30
            }
        } catch (e: Exception) { }

        // Signal 2: System Apps Same Install Time
        try {
            val systemApps = listOf("com.android.settings", "com.android.phone", "com.android.contacts")
            val installTimes = systemApps.mapNotNull { pkg ->
                try { context.packageManager.getPackageInfo(pkg, 0).firstInstallTime } catch (e: Throwable) { null }
            }
            if (installTimes.size >= 2) {
                val maxDiff = (installTimes.maxOrNull() ?: 0L) - (installTimes.minOrNull() ?: 0L)
                if (maxDiff in 1..TimeUnit.HOURS.toMillis(1)) {
                    signals.add("📱 System apps re-installed at exactly the same minute — fresh factory wipe signal")
                    confidence += 40
                }
            }
        } catch (e: Throwable) { }

        // Signal 3: Usage logs started recently
        try {
            val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usageStatsManager != null) {
                val now = System.currentTimeMillis()
                val stats = usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_YEARLY,
                    now - TimeUnit.DAYS.toMillis(365), now
                )
                val oldestLog = stats?.filter { it.firstTimeStamp > 0 }?.minOfOrNull { it.firstTimeStamp } ?: now
                val logAgeDays = TimeUnit.MILLISECONDS.toDays(now - oldestLog)
                if (logAgeDays < 7) {
                    signals.add("📅 Oldest usage log is only ${logAgeDays}d old — previous activity logs were wiped")
                    confidence += 25
                }
            }
        } catch (e: Exception) { }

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

    // ─── Usage Log Gap Analysis ──────────────────────────────────────────────
    private fun analyzeUsageLogGap(context: Context): LogGapResult {
        return try {
            val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return LogGapResult(false, 0, "Could not access usage stats")

            val now = System.currentTimeMillis()
            val stats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_YEARLY, now - TimeUnit.DAYS.toMillis(365), now
            ) ?: return LogGapResult(false, 0, "No usage stats available")

            val validLogs = stats.filter { it.firstTimeStamp > 0 }
            val earliestLogMs = validLogs.minOfOrNull { it.firstTimeStamp } ?: now

            val osInstallTime = try {
                context.packageManager.getPackageInfo("android", 0).firstInstallTime
            } catch (e: Throwable) {
                Build.TIME
            }

            val deviceAgeDays = TimeUnit.MILLISECONDS.toDays(now - osInstallTime).coerceAtLeast(1)
            val logHistoryDays = TimeUnit.MILLISECONDS.toDays(now - earliestLogMs)
            val gapDays = (deviceAgeDays - logHistoryDays).coerceAtLeast(0)

            when {
                deviceAgeDays > 60 && gapDays > 120 -> LogGapResult(
                    suspicious = true,
                    gapDays = gapDays,
                    description = "Device OS has run for ${deviceAgeDays}d, but usage logs only go back ${logHistoryDays}d (${gapDays}d missing) → High probability logs were cleared via ADB or cleaner tool!"
                )
                deviceAgeDays > 45 && gapDays > 45 -> LogGapResult(
                    suspicious = true,
                    gapDays = gapDays,
                    description = "Moderate gap of ${gapDays} days found in usage history relative to device age."
                )
                else -> LogGapResult(
                    suspicious = false,
                    gapDays = gapDays,
                    description = "Usage log history appears consistent with device lifespan (${logHistoryDays} days of logs)."
                )
            }
        } catch (e: Exception) {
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
        if (selinux.contains("PERMISSIVE", ignoreCase = true)) score += 30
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
