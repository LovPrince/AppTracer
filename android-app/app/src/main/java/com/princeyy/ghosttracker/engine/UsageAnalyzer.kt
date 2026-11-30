package com.princeyy.ghosttracker.engine

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import com.princeyy.ghosttracker.model.AppCategory
import com.princeyy.ghosttracker.model.AppUsageInfo
import com.princeyy.ghosttracker.model.UsageSession
import com.princeyy.ghosttracker.receiver.PackageUninstallReceiver
import com.princeyy.ghosttracker.util.KnownAppsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Core Forensic Engine for detecting Uninstalled (Ghost) and Installed apps,
 * Installer Origins (Play Store vs Sideloaded Chrome/WhatsApp APKs),
 * Background Running Processes, and System Shell (com.android.shell) Attribution.
 *
 * Designed and engineered by Princeyy.
 */
class UsageAnalyzer(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager
    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val activityManager: ActivityManager? =
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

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
     * Scans Android system usage database and cross-references installer sources,
     * background running state, and com.android.shell triggers.
     */
    suspend fun analyzeAppUsage(
        startTime: Long,
        endTime: Long = System.currentTimeMillis()
    ): List<AppUsageInfo> = withContext(Dispatchers.IO) {
        if (!hasUsagePermission() || usageStatsManager == null) {
            return@withContext emptyList()
        }

        val now = System.currentTimeMillis()

        // 1. Discover currently active background processes
        val runningProcesses = try {
            activityManager?.runningAppProcesses?.map { it.processName }?.toSet() ?: emptySet()
        } catch (e: Exception) {
            emptySet()
        }

        // 2. Gather all currently installed packages on the device with installer sources
        data class InstalledAppRecord(
            val label: String,
            val icon: Drawable?,
            val installerPackage: String?,
            val installerLabel: String,
            val isSideloaded: Boolean
        )

        val installedPackageMap = mutableMapOf<String, InstalledAppRecord>()
        try {
            val installedList = packageManager.getInstalledPackages(0)
            for (pkg in installedList) {
                try {
                    val appInfo = pkg.applicationInfo ?: continue
                    val label = packageManager.getApplicationLabel(appInfo).toString()
                    val icon = packageManager.getApplicationIcon(appInfo)

                    val rawInstaller = try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val info = packageManager.getInstallSourceInfo(pkg.packageName)
                            info.installingPackageName ?: info.initiatingPackageName
                        } else {
                            @Suppress("DEPRECATION")
                            packageManager.getInstallerPackageName(pkg.packageName)
                        }
                    } catch (e: Throwable) {
                        null
                    }

                    val (installerDesc, isSideloaded) = KnownAppsCatalog.resolveInstallerSource(rawInstaller)

                    installedPackageMap[pkg.packageName] = InstalledAppRecord(
                        label = label,
                        icon = icon,
                        installerPackage = rawInstaller,
                        installerLabel = installerDesc,
                        isSideloaded = isSideloaded
                    )
                } catch (e: Exception) {
                    installedPackageMap[pkg.packageName] = InstalledAppRecord(
                        label = pkg.packageName,
                        icon = null,
                        installerPackage = null,
                        installerLabel = "Direct Sideload / Unknown",
                        isSideloaded = true
                    )
                }
            }
        } catch (e: Exception) {
            // Fallback
        }

        // 3. Accumulator data structure
        class PackageAccumulator(
            val packageName: String,
            var dailyTotalTimeMs: Long = 0L,
            var aggTotalTimeMs: Long = 0L,
            var eventsTotalTimeMs: Long = 0L,
            var firstTimeStamp: Long = Long.MAX_VALUE,
            var lastTimeUsed: Long = 0L,
            var sessionCount: Int = 0,
            var uninstalledAtMs: Long = 0L,
            var cachedInstaller: String? = null,
            val sessions: MutableList<UsageSession> = mutableListOf()
        ) {
            fun getEffectiveTotalTime(): Long {
                return maxOf(dailyTotalTimeMs, aggTotalTimeMs, eventsTotalTimeMs)
            }
        }

        val accumulators = mutableMapOf<String, PackageAccumulator>()

        // 3a. Query INTERVAL_DAILY
        try {
            val dailyStats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                startTime,
                endTime
            ) ?: emptyList()

            for (stat in dailyStats) {
                val pkg = stat.packageName ?: continue
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                item.dailyTotalTimeMs += stat.totalTimeInForeground
                if (stat.firstTimeStamp in 1 until item.firstTimeStamp) {
                    item.firstTimeStamp = stat.firstTimeStamp
                }
                if (stat.lastTimeUsed > item.lastTimeUsed) {
                    item.lastTimeUsed = stat.lastTimeUsed
                }
            }
        } catch (e: Throwable) { }

        // 3b. Query aggregated stats
        try {
            val aggStats = usageStatsManager.queryAndAggregateUsageStats(startTime, endTime) ?: emptyMap()
            for ((pkg, stat) in aggStats) {
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                if (stat.totalTimeInForeground > item.aggTotalTimeMs) {
                    item.aggTotalTimeMs = stat.totalTimeInForeground
                }
                if (stat.firstTimeStamp in 1 until item.firstTimeStamp) {
                    item.firstTimeStamp = stat.firstTimeStamp
                }
                if (stat.lastTimeUsed > item.lastTimeUsed) {
                    item.lastTimeUsed = stat.lastTimeUsed
                }
            }
        } catch (e: Throwable) { }

        // 3c. Query fine-grained UsageEvents (Extract sessions & shell correlations)
        val shellResumeTimestamps = mutableListOf<Long>()
        val recentEventAppOrder = mutableListOf<Pair<String, Long>>()

        try {
            val eventStartTime = maxOf(startTime, endTime - TimeUnit.HOURS.toMillis(48))
            val usageEvents = usageStatsManager.queryEvents(eventStartTime, endTime)
            val event = UsageEvents.Event()
            val resumeTimestamps = mutableMapOf<String, Long>()

            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(event)
                val pkg = event.packageName ?: continue
                val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }

                if (event.timeStamp in 1 until item.firstTimeStamp) {
                    item.firstTimeStamp = event.timeStamp
                }
                if (event.timeStamp > item.lastTimeUsed) {
                    item.lastTimeUsed = event.timeStamp
                }

                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        item.sessionCount++
                        resumeTimestamps[pkg] = event.timeStamp
                        recentEventAppOrder.add(Pair(pkg, event.timeStamp))
                        if (pkg == "com.android.shell") {
                            shellResumeTimestamps.add(event.timeStamp)
                        }
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val start = resumeTimestamps.remove(pkg)
                        if (start != null && event.timeStamp > start) {
                            val duration = event.timeStamp - start
                            if (duration in 1..TimeUnit.HOURS.toMillis(12)) {
                                item.eventsTotalTimeMs += duration
                                item.sessions.add(UsageSession(start, event.timeStamp, duration))
                            }
                        }
                    }
                }
            }
        } catch (e: Throwable) { }

        // 4. Attribution for com.android.shell
        var shellCorrelationExplanation: String? = null
        if (accumulators.containsKey("com.android.shell")) {
            val correlatedTriggers = mutableListOf<String>()

            // Check if wireless shell tools exist on phone
            val hasLadb = installedPackageMap.containsKey("com.draco.ladb")
            val hasShizuku = installedPackageMap.containsKey("moe.shizuku.privileged.api") || installedPackageMap.containsKey("rikka.shizuku")
            val hasTermux = installedPackageMap.containsKey("com.termux")
            val hasDhizuku = installedPackageMap.containsKey("com.rosan.dhizuku")

            if (hasLadb) correlatedTriggers.add("LADB (Wireless ADB App installed on device)")
            if (hasShizuku) correlatedTriggers.add("Shizuku (Privileged API framework active)")
            if (hasTermux) correlatedTriggers.add("Termux (Terminal emulator command line)")
            if (hasDhizuku) correlatedTriggers.add("Dhizuku (Device Owner Admin Shell)")

            // Check surrounding events
            for (shellTime in shellResumeTimestamps) {
                val nearby = recentEventAppOrder.filter { Math.abs(it.second - shellTime) < 30000 && it.first != "com.android.shell" }
                for (nb in nearby) {
                    val label = installedPackageMap[nb.first]?.label ?: nb.first
                    correlatedTriggers.add("Interacted with $label around execution time")
                }
            }

            shellCorrelationExplanation = if (correlatedTriggers.isNotEmpty()) {
                "Shell activity correlated with: ${correlatedTriggers.distinct().take(3).joinToString("; ")}"
            } else {
                "Triggered via USB Debugging (PC 'adb shell' command) or automated background script"
            }
        }

        // 5. Ingest Persistent Uninstall Log
        val cachedGhostNames = mutableMapOf<String, String>()
        val cachedGhostInstallers = mutableMapOf<String, String?>()

        val uninstallLogEntries = PackageUninstallReceiver.getUninstallLog(context)
        for (entry in uninstallLogEntries) {
            val parts = entry.split("|")
            if (parts.isNotEmpty()) {
                val pkg = parts[0]
                val appLabel = parts.getOrNull(1)
                val uninstallTs = parts.getOrNull(2)?.toLongOrNull() ?: now

                if (!appLabel.isNullOrBlank()) cachedGhostNames[pkg] = appLabel

                if (!installedPackageMap.containsKey(pkg)) {
                    val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                    item.uninstalledAtMs = uninstallTs
                    if (item.lastTimeUsed == 0L) item.lastTimeUsed = uninstallTs
                    if (item.firstTimeStamp == Long.MAX_VALUE) item.firstTimeStamp = uninstallTs
                    if (item.sessionCount == 0) item.sessionCount = 1
                }
            }
        }

        // 6. Ingest Installed Snapshot Cache with installer provenance
        val snapshotPrefs = context.getSharedPreferences("princeyy_installed_cache", Context.MODE_PRIVATE)
        val cachedInstalledPackages = snapshotPrefs.getStringSet("seen_packages_v2", emptySet()) ?: emptySet()

        for (cachedEntry in cachedInstalledPackages) {
            // Format: packageName|appName|lastSeenMs|installerPkg
            val parts = cachedEntry.split("|")
            if (parts.isNotEmpty()) {
                val pkg = parts[0]
                val appLabel = parts.getOrNull(1)
                val cachedLastSeen = parts.getOrNull(2)?.toLongOrNull() ?: now
                val installer = parts.getOrNull(3)

                if (!appLabel.isNullOrBlank()) cachedGhostNames[pkg] = appLabel
                if (!installer.isNullOrBlank()) cachedGhostInstallers[pkg] = installer

                if (!installedPackageMap.containsKey(pkg)) {
                    val item = accumulators.getOrPut(pkg) { PackageAccumulator(pkg) }
                    item.cachedInstaller = installer
                    if (item.uninstalledAtMs == 0L) item.uninstalledAtMs = cachedLastSeen
                    if (item.lastTimeUsed == 0L) item.lastTimeUsed = cachedLastSeen
                    if (item.sessionCount == 0) item.sessionCount = 1
                }
            }
        }

        // Update the snapshot cache with currently installed apps and their installer origin
        val newCacheSet = installedPackageMap.map { (pkg, record) ->
            "$pkg|${record.label}|$now|${record.installerPackage ?: ""}"
        }.toSet()
        snapshotPrefs.edit().putStringSet("seen_packages_v2", newCacheSet).apply()

        // 7. Construct final forensic AppUsageInfo list
        val result = mutableListOf<AppUsageInfo>()

        for ((packageName, acc) in accumulators) {
            val totalTime = acc.getEffectiveTotalTime()

            // Filter out internal zero-time system services
            if (totalTime == 0L && acc.sessionCount == 0 && acc.lastTimeUsed == 0L && acc.uninstalledAtMs == 0L) {
                continue
            }

            if (packageName == context.packageName) continue

            val installedInfo = installedPackageMap[packageName]
            val isInstalled = installedInfo != null

            val appName: String
            val icon: Drawable?
            val installerPackage: String?
            val installerLabel: String
            val isSideloaded: Boolean

            if (isInstalled) {
                appName = installedInfo!!.label
                icon = installedInfo.icon
                installerPackage = installedInfo.installerPackage
                installerLabel = installedInfo.installerLabel
                isSideloaded = installedInfo.isSideloaded
            } else {
                appName = cachedGhostNames[packageName] ?: KnownAppsCatalog.resolveAppName(packageName)
                icon = null
                installerPackage = acc.cachedInstaller ?: cachedGhostInstallers[packageName]
                val (resolvedLabel, resolvedSideloaded) = KnownAppsCatalog.resolveInstallerSource(installerPackage)
                installerLabel = resolvedLabel
                isSideloaded = resolvedSideloaded
            }

            val cleanFirstTime = if (acc.firstTimeStamp == Long.MAX_VALUE || acc.firstTimeStamp <= 0) {
                acc.lastTimeUsed
            } else {
                minOf(acc.firstTimeStamp, if (acc.lastTimeUsed > 0) acc.lastTimeUsed else acc.firstTimeStamp)
            }

            val isBackgroundRunning = isInstalled && (
                runningProcesses.contains(packageName) ||
                runningProcesses.any { it.startsWith("$packageName:") }
            )

            val category = when {
                packageName == "com.android.shell" -> AppCategory.SYSTEM_SHELL
                isBackgroundRunning && !isSideloaded -> AppCategory.BACKGROUND_ACTIVE
                isSideloaded -> AppCategory.SIDELOADED_APK
                else -> KnownAppsCatalog.resolveCategory(packageName, isSideloaded)
            }

            val sortedSessions = acc.sessions.sortedByDescending { it.startTimeMs }

            result.add(
                AppUsageInfo(
                    packageName = packageName,
                    appName = appName,
                    isInstalled = isInstalled,
                    totalForegroundTimeMs = totalTime,
                    firstTimeStamp = cleanFirstTime,
                    lastTimeUsed = acc.lastTimeUsed,
                    sessionCount = maxOf(acc.sessionCount, if (totalTime > 0) 1 else 0),
                    icon = icon,
                    category = category,
                    sessions = sortedSessions,
                    uninstalledAtMs = acc.uninstalledAtMs,
                    installerPackage = installerPackage,
                    installerSourceLabel = installerLabel,
                    isCurrentlyRunningBackground = isBackgroundRunning,
                    shellTriggerCorrelation = if (packageName == "com.android.shell") shellCorrelationExplanation else null
                )
            )
        }

        // Sort: Uninstalled first, then Sideloaded / Shell, then by last time used
        result.sortedWith(
            compareByDescending<AppUsageInfo> { !it.isInstalled }
                .thenByDescending { it.category == AppCategory.SYSTEM_SHELL }
                .thenByDescending { it.category == AppCategory.SIDELOADED_APK }
                .thenByDescending { it.lastTimeUsed }
        )
    }
}
