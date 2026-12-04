package com.princeyy.ghosttracker.engine

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStats
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import com.princeyy.ghosttracker.model.AppCategory
import com.princeyy.ghosttracker.model.AppUsageInfo
import com.princeyy.ghosttracker.model.InstallerOrigin
import com.princeyy.ghosttracker.model.UsageSession
import com.princeyy.ghosttracker.receiver.PackageUninstallReceiver
import com.princeyy.ghosttracker.util.FormatUtils
import com.princeyy.ghosttracker.util.KnownAppsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Core Forensic Engine for detecting ALL Uninstalled (Ghost) and Installed apps,
 * Installer Origins (Play Store vs Chrome/WhatsApp/Telegram/Package Installer/Unknown),
 * Active & Recent Background Running Packages via UsageEvents & ForegroundService telemetry,
 * and System Shell (com.android.shell) Attribution.
 *
 * Designed and engineered by Princeyy.
 */
class UsageAnalyzer(appContext: Context) {

    // Always the application context: this object is kept by the ViewModel / outlives Activities.
    private val context: Context = appContext.applicationContext
    private val packageManager: PackageManager = context.packageManager
    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val activityManager: ActivityManager? =
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    companion object {
        // Minimum sane epoch (Jan 1, 2016) to ignore Android 1970/2009 placeholder timestamps
        private const val MIN_VALID_EPOCH_MS = 1451606400000L

        // Android UsageEvents event type constants (compatible across API 26-34)
        private const val EVENT_MOVE_TO_FOREGROUND = 1
        private const val EVENT_MOVE_TO_BACKGROUND = 2
        private const val EVENT_USER_INTERACTION = 7
        private const val EVENT_SHORTCUT_INVOCATION = 8
        private const val EVENT_STANDBY_BUCKET_CHANGED = 11
        private const val EVENT_NOTIFICATION_SEEN = 10
        private const val EVENT_SLICE_PINNED = 14
        private const val EVENT_FOREGROUND_SERVICE_START = 19
        private const val EVENT_FOREGROUND_SERVICE_STOP = 20
        private const val EVENT_ACTIVITY_STOPPED = 23
        private const val EVENT_DEVICE_SHUTDOWN = 26
    }

    /**
     * Checks whether the user has granted Usage Access permission
     * (PACKAGE_USAGE_STATS) via Settings -> Special App Access.
     */
    fun hasUsagePermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Scans Android system usage database across ALL intervals (Daily, Weekly, Monthly, Yearly,
     * Aggregated, UsageEvents, PackageManager residual uninstalled records, UninstallReceiver log,
     * and Snapshot Cache) to capture the COMPLETE list of uninstalled & installed packages.
     *
     * Pass startTime = 0L to scan Whole Uninstalled / Full Device History.
     */
    suspend fun analyzeAppUsage(
        startTime: Long = 0L,
        endTime: Long = System.currentTimeMillis()
    ): List<AppUsageInfo> = withContext(Dispatchers.IO) {
        if (!hasUsagePermission() || usageStatsManager == null) {
            return@withContext emptyList()
        }

        val now = System.currentTimeMillis()
        val isWholeHistory = startTime <= 0L
        val effectiveStartTime = if (isWholeHistory) {
            maxOf(0L, endTime - TimeUnit.DAYS.toMillis(365L * 3L))
        } else {
            startTime
        }

        // 1. Gather currently installed packages + residual uninstalled packages (MATCH_UNINSTALLED_PACKAGES)
        data class InstalledAppRecord(
            val label: String,
            val icon: Drawable?,
            val installerPackage: String?,
            val isSystemApp: Boolean
        )

        val installedPackageMap = mutableMapOf<String, InstalledAppRecord>()
        val residualUninstalledMap = mutableMapOf<String, InstalledAppRecord>()

        try {
            val installedList = packageManager.getInstalledPackages(0)
            for (pkg in installedList) {
                val appInfo = pkg.applicationInfo ?: continue
                val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val label = safeLoadLabel(appInfo, pkg.packageName)
                val icon = safeLoadIcon(appInfo)
                val rawInstaller = safeGetInstallerPackage(pkg.packageName)

                installedPackageMap[pkg.packageName] = InstalledAppRecord(
                    label = label,
                    icon = icon,
                    installerPackage = rawInstaller,
                    isSystemApp = isSys
                )
            }
        } catch (e: Throwable) { }

        if (installedPackageMap.isEmpty()) {
            // Without the installed list we cannot tell installed from uninstalled; reporting
            // everything as a "ghost" would be wrong, so fail loudly instead.
            throw IllegalStateException("Could not read the installed app list")
        }

        // Check MATCH_UNINSTALLED_PACKAGES for packages uninstalled with KEEP_DATA or residual states
        try {
            @Suppress("DEPRECATION")
            val matchFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                PackageManager.MATCH_UNINSTALLED_PACKAGES
            } else {
                PackageManager.GET_UNINSTALLED_PACKAGES
            }
            val allWithUninstalled = packageManager.getInstalledPackages(matchFlag)
            for (pkg in allWithUninstalled) {
                val pkgName = pkg.packageName ?: continue
                if (installedPackageMap.containsKey(pkgName)) continue

                val appInfo = pkg.applicationInfo
                val isActuallyInstalled = appInfo != null &&
                    (appInfo.flags and ApplicationInfo.FLAG_INSTALLED) != 0
                if (isActuallyInstalled) continue

                val label = if (appInfo != null) safeLoadLabel(appInfo, pkgName) else KnownAppsCatalog.resolveAppName(pkgName)
                val rawInstaller = safeGetInstallerPackage(pkgName)
                residualUninstalledMap[pkgName] = InstalledAppRecord(
                    label = label,
                    icon = null,
                    installerPackage = rawInstaller,
                    isSystemApp = false
                )
            }
        } catch (e: Throwable) { }

        // 2. Accumulator across all Android UsageStats buckets
        class PackageAccumulator(
            val packageName: String,
            var dailyTimeMs: Long = 0L,
            var weeklyTimeMs: Long = 0L,
            var monthlyTimeMs: Long = 0L,
            var yearlyTimeMs: Long = 0L,
            var aggTotalTimeMs: Long = 0L,
            var eventsTotalTimeMs: Long = 0L,
            var firstTimeStamp: Long = Long.MAX_VALUE,
            var lastTimeUsed: Long = 0L,
            var lastTimeVisibleMs: Long = 0L,
            var lastFgServiceUsedMs: Long = 0L,
            var latestBucketStampMs: Long = 0L,
            var sessionCount: Int = 0,
            var uninstalledAtMs: Long = 0L,
            var cachedInstaller: String? = null,
            var sawAnyUsageStat: Boolean = false,
            val sessions: MutableList<UsageSession> = mutableListOf()
        ) {
            fun getEffectiveTotalTime(): Long {
                return maxOf(dailyTimeMs, weeklyTimeMs, monthlyTimeMs, yearlyTimeMs, aggTotalTimeMs, eventsTotalTimeMs)
            }

            fun ingestUsageStat(stat: UsageStats, interval: Int) {
                sawAnyUsageStat = true
                when (interval) {
                    UsageStatsManager.INTERVAL_DAILY -> dailyTimeMs += stat.totalTimeInForeground
                    UsageStatsManager.INTERVAL_WEEKLY -> weeklyTimeMs += stat.totalTimeInForeground
                    UsageStatsManager.INTERVAL_MONTHLY -> monthlyTimeMs += stat.totalTimeInForeground
                    UsageStatsManager.INTERVAL_YEARLY -> yearlyTimeMs += stat.totalTimeInForeground
                }

                if (stat.firstTimeStamp in MIN_VALID_EPOCH_MS until firstTimeStamp) {
                    firstTimeStamp = stat.firstTimeStamp
                }
                if (stat.lastTimeUsed in MIN_VALID_EPOCH_MS..now && stat.lastTimeUsed > lastTimeUsed) {
                    lastTimeUsed = stat.lastTimeUsed
                }
                if (stat.lastTimeStamp in MIN_VALID_EPOCH_MS..now && stat.lastTimeStamp > latestBucketStampMs) {
                    latestBucketStampMs = stat.lastTimeStamp
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        val vis = stat.lastTimeVisible
                        if (vis in MIN_VALID_EPOCH_MS..now && vis > lastTimeVisibleMs) {
                            lastTimeVisibleMs = vis
                            if (vis > lastTimeUsed) lastTimeUsed = vis
                        }
                        val fgSvc = stat.lastTimeForegroundServiceUsed
                        if (fgSvc in MIN_VALID_EPOCH_MS..now && fgSvc > lastFgServiceUsedMs) {
                            lastFgServiceUsedMs = fgSvc
                        }
                    } catch (e: Throwable) { }
                }
            }
        }

        val accumulators = mutableMapOf<String, PackageAccumulator>()

        // 2a. Query ALL UsageStats intervals so no aged-out ghost app is missed!
        // Note: INTERVAL_DAILY (~7-10d), WEEKLY (~4w), MONTHLY (~6m), YEARLY (~1-2y).
        val intervalsToQuery = if (isWholeHistory || endTime - effectiveStartTime > TimeUnit.DAYS.toMillis(14)) {
            listOf(
                UsageStatsManager.INTERVAL_DAILY,
                UsageStatsManager.INTERVAL_WEEKLY,
                UsageStatsManager.INTERVAL_MONTHLY,
                UsageStatsManager.INTERVAL_YEARLY
            )
        } else {
            listOf(UsageStatsManager.INTERVAL_DAILY, UsageStatsManager.INTERVAL_WEEKLY)
        }

        for (interval in intervalsToQuery) {
            try {
                val stats = usageStatsManager.queryUsageStats(interval, effectiveStartTime, endTime) ?: continue
                for (stat in stats) {
                    val pkg = stat.packageName ?: continue
                    val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                    item.ingestUsageStat(stat, interval)
                }
            } catch (e: Throwable) { }
        }

        // 2b. Query aggregated stats
        try {
            val aggStats = usageStatsManager.queryAndAggregateUsageStats(effectiveStartTime, endTime) ?: emptyMap()
            for ((pkg, stat) in aggStats) {
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                item.sawAnyUsageStat = true
                if (stat.totalTimeInForeground > item.aggTotalTimeMs) {
                    item.aggTotalTimeMs = stat.totalTimeInForeground
                }
                if (stat.firstTimeStamp in MIN_VALID_EPOCH_MS until item.firstTimeStamp) {
                    item.firstTimeStamp = stat.firstTimeStamp
                }
                if (stat.lastTimeUsed in MIN_VALID_EPOCH_MS..now && stat.lastTimeUsed > item.lastTimeUsed) {
                    item.lastTimeUsed = stat.lastTimeUsed
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        val fgSvc = stat.lastTimeForegroundServiceUsed
                        if (fgSvc in MIN_VALID_EPOCH_MS..now && fgSvc > item.lastFgServiceUsedMs) {
                            item.lastFgServiceUsedMs = fgSvc
                        }
                    } catch (e: Throwable) { }
                }
            }
        } catch (e: Throwable) { }

        // 2c. Query fine-grained UsageEvents (up to 14 days for sessions, active FG services & shell triggers)
        val shellEventTimestamps = mutableListOf<Long>()
        val recentEventAppOrder = mutableListOf<Pair<String, Long>>()

        // Background tracking maps from UsageEvents (works on Android 8-15 without getRunningAppProcesses!)
        val lastFgServiceStartMap = mutableMapOf<String, Long>()
        val lastFgServiceStopMap = mutableMapOf<String, Long>()
        val recentBgActivityEventMap = mutableMapOf<String, Long>()
        var lastShutdownMs = 0L
        var currentTopForegroundPkg: String? = null

        try {
            val eventStartTime = maxOf(effectiveStartTime, endTime - TimeUnit.DAYS.toMillis(14))
            val usageEvents = usageStatsManager.queryEvents(eventStartTime, endTime)
            val event = UsageEvents.Event()
            val resumeTimestamps = mutableMapOf<String, Long>()

            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(event)
                val pkg = event.packageName ?: continue
                val ts = event.timeStamp
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }

                if (ts in MIN_VALID_EPOCH_MS until item.firstTimeStamp) {
                    item.firstTimeStamp = ts
                }
                if (ts in MIN_VALID_EPOCH_MS..now && ts > item.lastTimeUsed &&
                    event.eventType != EVENT_STANDBY_BUCKET_CHANGED
                ) {
                    item.lastTimeUsed = ts
                }

                when (event.eventType) {
                    EVENT_MOVE_TO_FOREGROUND -> {
                        item.sessionCount++
                        resumeTimestamps[pkg] = ts
                        currentTopForegroundPkg = pkg
                        recentEventAppOrder.add(Pair(pkg, ts))
                        if (pkg == "com.android.shell") {
                            shellEventTimestamps.add(ts)
                        }
                    }
                    EVENT_MOVE_TO_BACKGROUND,
                    EVENT_ACTIVITY_STOPPED -> {
                        val start = resumeTimestamps.remove(pkg)
                        if (start != null && ts > start) {
                            val duration = ts - start
                            if (duration in 1..TimeUnit.HOURS.toMillis(12)) {
                                item.eventsTotalTimeMs += duration
                                item.sessions.add(UsageSession(start, ts, duration))
                            }
                        }
                        if (pkg == currentTopForegroundPkg) {
                            currentTopForegroundPkg = null
                        }
                        if (ts >= now - TimeUnit.MINUTES.toMillis(30)) {
                            recentBgActivityEventMap[pkg] = ts
                        }
                    }
                    EVENT_FOREGROUND_SERVICE_START -> {
                        lastFgServiceStartMap[pkg] = ts
                        if (ts > item.lastFgServiceUsedMs) {
                            item.lastFgServiceUsedMs = ts
                        }
                        if (pkg == "com.android.shell") {
                            shellEventTimestamps.add(ts)
                        }
                    }
                    EVENT_FOREGROUND_SERVICE_STOP -> {
                        lastFgServiceStopMap[pkg] = ts
                    }
                    EVENT_NOTIFICATION_SEEN,
                    EVENT_SLICE_PINNED -> {
                        if (ts >= now - TimeUnit.MINUTES.toMillis(45)) {
                            recentBgActivityEventMap[pkg] = ts
                        }
                    }
                    EVENT_USER_INTERACTION,
                    EVENT_SHORTCUT_INVOCATION -> {
                        item.sessionCount = maxOf(item.sessionCount, 1)
                        recentEventAppOrder.add(Pair(pkg, ts))
                        if (pkg == "com.android.shell") {
                            shellEventTimestamps.add(ts)
                        }
                    }
                    EVENT_DEVICE_SHUTDOWN -> {
                        if (ts > lastShutdownMs) lastShutdownMs = ts
                    }
                }
            }
        } catch (e: Throwable) { }

        // Legacy/OEM process check fallback
        val liveProcessPackages = mutableSetOf<String>()
        try {
            activityManager?.runningAppProcesses?.forEach { proc ->
                proc.pkgList?.forEach { liveProcessPackages.add(it) }
                liveProcessPackages.add(proc.processName.substringBefore(":"))
            }
        } catch (e: Throwable) { }

        // 3. Attribution for com.android.shell
        var shellCorrelationExplanation: String? = null
        if (accumulators.containsKey("com.android.shell")) {
            val correlatedTriggers = mutableListOf<String>()

            if (installedPackageMap.containsKey("com.draco.ladb")) {
                correlatedTriggers.add("LADB (Wireless ADB app installed)")
            }
            if (installedPackageMap.containsKey("moe.shizuku.privileged.api") ||
                installedPackageMap.containsKey("rikka.shizuku")
            ) {
                correlatedTriggers.add("Shizuku (Privileged UID 2000 API server active)")
            }
            if (installedPackageMap.containsKey("com.termux")) {
                correlatedTriggers.add("Termux (Linux terminal emulator installed)")
            }
            if (installedPackageMap.containsKey("com.rosan.dhizuku")) {
                correlatedTriggers.add("Dhizuku (Device Owner Admin Shell installed)")
            }

            // Detect apps sideloaded directly by com.android.shell (adb install)
            val adbInstalledApps = installedPackageMap.filter { (_, rec) ->
                rec.installerPackage == "com.android.shell"
            }.values.map { it.label }
            if (adbInstalledApps.isNotEmpty()) {
                correlatedTriggers.add("Installed APKs via ADB: ${adbInstalledApps.take(3).joinToString(", ")}")
            }

            // Temporal correlation around shell execution events (+/- 45 seconds)
            for (shellTime in shellEventTimestamps.takeLast(10)) {
                val nearby = recentEventAppOrder.filter {
                    abs(it.second - shellTime) < 45_000L && it.first != "com.android.shell"
                }
                for (nb in nearby) {
                    val label = installedPackageMap[nb.first]?.label
                        ?: KnownAppsCatalog.resolveAppName(nb.first)
                    correlatedTriggers.add("Used right before/after '$label' (${FormatUtils.formatExactDateTime(shellTime)})")
                }
            }

            shellCorrelationExplanation = if (correlatedTriggers.isNotEmpty()) {
                correlatedTriggers.distinct().take(4).joinToString(" • ")
            } else {
                "No specific trigger identified. Usual causes: USB or wireless debugging (adb), a bug report, or a screenshot/screen-record share."
            }
        }

        // 4. Ingest residual uninstalled packages from PackageManager (MATCH_UNINSTALLED_PACKAGES)
        val cachedGhostNames = mutableMapOf<String, String>()
        val cachedGhostInstallers = mutableMapOf<String, String?>()

        for ((pkg, rec) in residualUninstalledMap) {
            cachedGhostNames[pkg] = rec.label
            if (!rec.installerPackage.isNullOrBlank()) {
                cachedGhostInstallers[pkg] = rec.installerPackage
            }
            val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
            if (item.cachedInstaller.isNullOrBlank()) item.cachedInstaller = rec.installerPackage
            // Deliberately NOT setting lastTimeUsed/firstTimeStamp = now here: the package
            // manager does not know when it was used, and "used just now" was misleading.
        }

        // 5. Ingest Persistent Uninstall Log (BroadcastReceiver captures)
        val uninstallLogEntries = PackageUninstallReceiver.getUninstallLog(context)
        for (entry in uninstallLogEntries) {
            val parts = entry.split("|")
            if (parts.isNotEmpty()) {
                val pkg = parts[0]
                if (pkg.isBlank()) continue
                val appLabel = parts.getOrNull(1)
                val uninstallTs = parts.getOrNull(2)?.toLongOrNull() ?: now
                val installerPkg = parts.getOrNull(3)?.takeIf { it.isNotBlank() }

                if (!appLabel.isNullOrBlank()) cachedGhostNames[pkg] = appLabel
                if (!installerPkg.isNullOrBlank()) cachedGhostInstallers[pkg] = installerPkg

                if (!installedPackageMap.containsKey(pkg)) {
                    val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                    item.uninstalledAtMs = uninstallTs
                    if (item.cachedInstaller.isNullOrBlank() && installerPkg != null) {
                        item.cachedInstaller = installerPkg
                    }
                    if (item.lastTimeUsed == 0L) item.lastTimeUsed = uninstallTs
                    if (item.firstTimeStamp == Long.MAX_VALUE) item.firstTimeStamp = uninstallTs
                    if (item.sessionCount == 0) item.sessionCount = 1
                }
            }
        }

        // 6. Ingest Installed Snapshot Cache (v2 + legacy v1) with installer provenance
        val snapshotPrefs = context.getSharedPreferences("princeyy_installed_cache", Context.MODE_PRIVATE)
        val cachedV2 = snapshotPrefs.getStringSet("seen_packages_v2", emptySet()) ?: emptySet()
        val cachedV1 = snapshotPrefs.getStringSet("seen_packages", emptySet()) ?: emptySet()

        for (cachedEntry in cachedV1) {
            val parts = cachedEntry.split("|")
            val pkg = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: continue
            val appLabel = parts.getOrNull(1)
            val cachedLastSeen = parts.getOrNull(2)?.toLongOrNull() ?: now
            if (!appLabel.isNullOrBlank()) cachedGhostNames.putIfAbsent(pkg, appLabel)

            if (!installedPackageMap.containsKey(pkg)) {
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                if (item.uninstalledAtMs == 0L) item.uninstalledAtMs = cachedLastSeen
                if (item.lastTimeUsed == 0L) item.lastTimeUsed = cachedLastSeen
                if (item.sessionCount == 0) item.sessionCount = 1
            }
        }

        for (cachedEntry in cachedV2) {
            // Format: packageName|appName|lastSeenMs|installerPkg
            val parts = cachedEntry.split("|")
            val pkg = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: continue
            val appLabel = parts.getOrNull(1)
            val cachedLastSeen = parts.getOrNull(2)?.toLongOrNull() ?: now
            val installer = parts.getOrNull(3)?.takeIf { it.isNotBlank() }

            if (!appLabel.isNullOrBlank()) cachedGhostNames[pkg] = appLabel
            if (installer != null) cachedGhostInstallers[pkg] = installer

            if (!installedPackageMap.containsKey(pkg)) {
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                if (item.cachedInstaller.isNullOrBlank() && installer != null) {
                    item.cachedInstaller = installer
                }
                if (item.uninstalledAtMs == 0L) item.uninstalledAtMs = cachedLastSeen
                if (item.lastTimeUsed == 0L) item.lastTimeUsed = cachedLastSeen
                if (item.sessionCount == 0) item.sessionCount = 1
            }
        }

        // Update the snapshot cache. Installed apps are refreshed with "last seen = now".
        // Apps that are NOT installed any more keep their old entry (frozen "last seen" time):
        // the old code replaced the whole cache with only the installed apps, so a ghost was
        // forgotten on the very next scan after it was first noticed.
        run {
            val merged = linkedMapOf<String, String>()
            for ((pkg, record) in installedPackageMap) {
                val cleanLabel = record.label.replace("|", " ")
                merged[pkg] = "$pkg|$cleanLabel|$now|${record.installerPackage ?: ""}"
            }
            val keptGhosts = cachedV2
                .filter { entry ->
                    val pkg = entry.substringBefore("|")
                    pkg.isNotBlank() && !installedPackageMap.containsKey(pkg)
                }
                .sortedByDescending { it.split("|").getOrNull(2)?.toLongOrNull() ?: 0L }
                .take(500)
            for (entry in keptGhosts) merged[entry.substringBefore("|")] = entry
            snapshotPrefs.edit().putStringSet("seen_packages_v2", merged.values.toSet()).apply()
        }

        // 7. Construct final forensic AppUsageInfo list
        val result = mutableListOf<AppUsageInfo>()

        for ((packageName, acc) in accumulators) {
            if (packageName == context.packageName) continue

            val installedInfo = installedPackageMap[packageName]
            val isInstalled = installedInfo != null
            val isResidualGhost = residualUninstalledMap.containsKey(packageName)

            val totalTime = acc.getEffectiveTotalTime()
            val effectiveLastUsed = when {
                acc.lastTimeUsed > 0L -> acc.lastTimeUsed
                acc.lastTimeVisibleMs > 0L -> acc.lastTimeVisibleMs
                acc.lastFgServiceUsedMs > 0L -> acc.lastFgServiceUsedMs
                acc.latestBucketStampMs > 0L -> acc.latestBucketStampMs
                acc.uninstalledAtMs > 0L -> acc.uninstalledAtMs
                else -> 0L
            }

            // For uninstalled packages, keep ANY package present in UsageStats (even 0s fg time)
            // except obvious OS internal overlay/resource-only tokens with zero activity.
            if (isInstalled) {
                if (totalTime == 0L && acc.sessionCount == 0 && effectiveLastUsed == 0L && acc.lastFgServiceUsedMs == 0L) {
                    continue
                }
            } else {
                val isTrivialOsToken = packageName.endsWith(".overlay") ||
                    packageName.endsWith(".auto_generated_rro_product__") ||
                    packageName.endsWith(".auto_generated_rro_vendor__")
                if (isTrivialOsToken) continue

                val hasAnyEvidence = totalTime > 0L ||
                    acc.sessionCount > 0 ||
                    effectiveLastUsed > 0L ||
                    acc.uninstalledAtMs > 0L ||
                    isResidualGhost ||
                    acc.sawAnyUsageStat
                if (!hasAnyEvidence) continue
            }

            val isSystemApp = installedInfo?.isSystemApp ?: false
            val appName: String
            val icon: Drawable?
            val installerPackage: String?

            if (isInstalled) {
                appName = installedInfo!!.label
                icon = installedInfo.icon
                installerPackage = installedInfo.installerPackage
            } else {
                appName = cachedGhostNames[packageName] ?: KnownAppsCatalog.resolveAppName(packageName)
                icon = null
                installerPackage = acc.cachedInstaller ?: cachedGhostInstallers[packageName]
            }

            val installerRes = KnownAppsCatalog.resolveInstallerOrigin(
                installerPackage = installerPackage,
                packageName = packageName,
                isSystemApp = isSystemApp,
                isInstalled = isInstalled
            )

            val cleanFirstTime = when {
                acc.firstTimeStamp in MIN_VALID_EPOCH_MS..now -> {
                    if (effectiveLastUsed > 0L) minOf(acc.firstTimeStamp, effectiveLastUsed) else acc.firstTimeStamp
                }
                effectiveLastUsed > 0L -> effectiveLastUsed
                else -> 0L
            }

            // Robust Android 8-15 Background Running Detection
            var isBackgroundRunning = false
            var bgDetail: String? = null

            if (isInstalled && packageName != currentTopForegroundPkg) {
                val fgStart = lastFgServiceStartMap[packageName] ?: 0L
                val fgStop = lastFgServiceStopMap[packageName] ?: 0L
                val recentEventTs = recentBgActivityEventMap[packageName] ?: 0L
                val fgSvcStatTs = acc.lastFgServiceUsedMs

                when {
                    // 1. Live active Foreground Service started and NOT stopped yet
                    fgStart > 0L && fgStart > fgStop && fgStart > lastShutdownMs -> {
                        isBackgroundRunning = true
                        bgDetail = "Active Foreground Service running (${FormatUtils.formatRelativeTime(fgStart)})"
                    }
                    // 2. Foreground Service recently executed (API 29+ system telemetry)
                    fgSvcStatTs >= now - TimeUnit.HOURS.toMillis(6) -> {
                        isBackgroundRunning = true
                        bgDetail = "Foreground service ran recently (${FormatUtils.formatRelativeTime(fgSvcStatTs)})"
                    }
                    // 3. Process reported directly by ActivityManager
                    liveProcessPackages.contains(packageName) -> {
                        isBackgroundRunning = true
                        bgDetail = "Process found in memory"
                    }
                    // 4. Non-system user app recently active in background / notifications
                    !isSystemApp && recentEventTs >= now - TimeUnit.MINUTES.toMillis(30) -> {
                        isBackgroundRunning = true
                        bgDetail = "Recently active in background (${FormatUtils.formatRelativeTime(recentEventTs)})"
                    }
                }
            }

            val category = KnownAppsCatalog.resolveCategory(
                packageName = packageName,
                isSideloaded = installerRes.isSideloadedOrUnknown
            )

            val sortedSessions = acc.sessions.sortedByDescending { it.startTimeMs }

            result.add(
                AppUsageInfo(
                    packageName = packageName,
                    appName = appName,
                    isInstalled = isInstalled,
                    totalForegroundTimeMs = totalTime,
                    firstTimeStamp = cleanFirstTime,
                    lastTimeUsed = effectiveLastUsed,
                    sessionCount = maxOf(acc.sessionCount, if (totalTime > 0) 1 else 0),
                    icon = icon,
                    category = category,
                    sessions = sortedSessions,
                    uninstalledAtMs = acc.uninstalledAtMs,
                    installerPackage = installerPackage,
                    installerSourceLabel = installerRes.label,
                    installerOrigin = installerRes.origin,
                    isCurrentlyRunningBackground = isBackgroundRunning,
                    backgroundDetail = bgDetail,
                    shellTriggerCorrelation = if (packageName == "com.android.shell") shellCorrelationExplanation else null,
                    isSystemApp = isSystemApp
                )
            )
        }

        // Sort: Uninstalled first, then Shell / Sideloaded, then Background / Last Used
        result.sortedWith(
            compareByDescending<AppUsageInfo> { !it.isInstalled }
                .thenByDescending { it.category == AppCategory.SYSTEM_SHELL }
                .thenByDescending { it.installerOrigin.isSideloadedOrUnknown }
                .thenByDescending { it.lastTimeUsed }
        )
    }

    private fun safeLoadLabel(appInfo: ApplicationInfo, fallbackPkg: String): String {
        return try {
            packageManager.getApplicationLabel(appInfo).toString().ifBlank {
                KnownAppsCatalog.resolveAppName(fallbackPkg)
            }
        } catch (e: Throwable) {
            KnownAppsCatalog.resolveAppName(fallbackPkg)
        }
    }

    private fun safeLoadIcon(appInfo: ApplicationInfo): Drawable? {
        return try {
            packageManager.getApplicationIcon(appInfo)
        } catch (e: Throwable) {
            null
        }
    }

    private fun safeGetInstallerPackage(pkgName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = packageManager.getInstallSourceInfo(pkgName)
                info.installingPackageName ?: info.initiatingPackageName ?: info.originatingPackageName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstallerPackageName(pkgName)
            }
        } catch (e: Throwable) {
            null
        }
    }
}
