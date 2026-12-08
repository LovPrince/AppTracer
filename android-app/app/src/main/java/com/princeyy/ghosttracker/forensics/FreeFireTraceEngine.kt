package com.princeyy.ghosttracker.forensics

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.princeyy.ghosttracker.util.FormatUtils
import com.princeyy.ghosttracker.util.KnownAppsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Real-Time Background Runner & Companion Trace Engine for:
 *   - Free Fire India (com.dts.freefireindia)
 *   - Free Fire MAX (com.dts.freefiremax)
 *   - Free Fire Standard (com.dts.freefireth)
 *
 * Captures live foreground/background transitions, active Foreground Services,
 * and concurrent background runners (Shizuku, LADB, Termux, Virtual Spaces, Overlays, Shells)
 * executing while Free Fire is running.
 *
 * Developed by Princeyy
 */
object FreeFireTraceEngine {

    val TARGET_GAMES = linkedMapOf(
        "com.dts.freefireindia" to "Free Fire India",
        "com.dts.freefiremax" to "Free Fire MAX",
        "com.dts.freefireth" to "Free Fire"
    )

    private const val PREFS_TRACE = "princeyy_ff_bg_trace"
    private const val KEY_EVENTS = "trace_entries_v1"
    private const val KEY_LAST_SEEN_TS = "last_polled_ts"
    private const val MAX_TRACE_ENTRIES = 250

    private const val EVENT_FOREGROUND = UsageEvents.Event.ACTIVITY_RESUMED
    private const val EVENT_BACKGROUND = UsageEvents.Event.ACTIVITY_PAUSED
    private const val EVENT_FG_SERVICE_START = 19
    private const val EVENT_FG_SERVICE_STOP = 20
    private const val EVENT_CONTINUING_FG_SERVICE = 21
    private const val EVENT_ACTIVITY_STOPPED = 23
    private const val EVENT_NOTIFICATION_SEEN = 10

    enum class TargetState(val badge: String) {
        FOREGROUND_ACTIVE("🟢 IN FOREGROUND"),
        BACKGROUND_RUNNING("🔄 RUNNING IN BG"),
        IDLE("⚫ STOPPED / IDLE"),
        UNINSTALLED("👻 NOT INSTALLED")
    }

    data class TargetStatus(
        val packageName: String,
        val displayName: String,
        val isInstalled: Boolean,
        val state: TargetState,
        val fgServiceActive: Boolean,
        val lastEventTimeMs: Long,
        val detail: String
    )

    data class ConcurrentRunner(
        val packageName: String,
        val appName: String,
        val reason: String,
        val timestampMs: Long,
        val isSuspiciousTool: Boolean
    )

    data class TraceEntry(
        val timestampMs: Long,
        val packageName: String,
        val appName: String,
        val eventLabel: String,
        val detail: String,
        val isAlert: Boolean
    )

    data class TraceSnapshot(
        val targets: List<TargetStatus>,
        val concurrentRunners: List<ConcurrentRunner>,
        val timeline: List<TraceEntry>,
        val capturedAtMs: Long
    )

    @Volatile
    var isServiceRunning: Boolean = false

    suspend fun pollLiveTrace(context: Context): TraceSnapshot = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val pm = context.packageManager
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

        val prefs = context.getSharedPreferences(PREFS_TRACE, Context.MODE_PRIVATE)
        val lastPolledTs = prefs.getLong(KEY_LAST_SEEN_TS, 0L)
        val queryStart = if (lastPolledTs > now - TimeUnit.HOURS.toMillis(6) && lastPolledTs > 0L) {
            lastPolledTs - 2000L
        } else {
            now - TimeUnit.MINUTES.toMillis(30)
        }

        val installedTargets = mutableMapOf<String, Boolean>()
        for (pkg in TARGET_GAMES.keys) {
            installedTargets[pkg] = try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Throwable) {
                false
            }
        }

        // Gather installed packages map for friendly labels
        val labelCache = mutableMapOf<String, String>()
        fun labelFor(pkg: String): String {
            return labelCache.getOrPut(pkg) {
                TARGET_GAMES[pkg] ?: try {
                    val info = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(info).toString()
                } catch (_: Throwable) {
                    KnownAppsCatalog.resolveAppName(pkg)
                }
            }
        }

        // Track live states over last 2h for full state context
        val stateWindowStart = now - TimeUnit.HOURS.toMillis(2)
        val lastFgTs = mutableMapOf<String, Long>()
        val lastBgTs = mutableMapOf<String, Long>()
        val fgSvcStartTs = mutableMapOf<String, Long>()
        val fgSvcStopTs = mutableMapOf<String, Long>()
        val lastAnyEventTs = mutableMapOf<String, Long>()
        var currentForegroundPkg: String? = null

        val newTraceLines = mutableListOf<TraceEntry>()
        val runnerCandidates = mutableMapOf<String, ConcurrentRunner>()

        if (usm != null) {
            try {
                val events = usm.queryEvents(stateWindowStart, now)
                val ev = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(ev)
                    val pkg = ev.packageName ?: continue
                    val ts = ev.timeStamp
                    if (ts > (lastAnyEventTs[pkg] ?: 0L)) lastAnyEventTs[pkg] = ts

                    when (ev.eventType) {
                        EVENT_FOREGROUND -> {
                            lastFgTs[pkg] = ts
                            currentForegroundPkg = pkg
                        }
                        EVENT_BACKGROUND, EVENT_ACTIVITY_STOPPED -> {
                            lastBgTs[pkg] = ts
                            if (currentForegroundPkg == pkg) currentForegroundPkg = null
                        }
                        EVENT_FG_SERVICE_START, EVENT_CONTINUING_FG_SERVICE -> {
                            fgSvcStartTs[pkg] = ts
                        }
                        EVENT_FG_SERVICE_STOP -> {
                            fgSvcStopTs[pkg] = ts
                        }
                    }

                    // Capture new trace transitions since lastPolledTs
                    if (ts > lastPolledTs) {
                        val isTarget = TARGET_GAMES.containsKey(pkg)
                        val isImportantEvent = ev.eventType == EVENT_FOREGROUND ||
                            ev.eventType == EVENT_BACKGROUND ||
                            ev.eventType == EVENT_FG_SERVICE_START ||
                            ev.eventType == EVENT_FG_SERVICE_STOP ||
                            ev.eventType == EVENT_ACTIVITY_STOPPED

                        val ffActiveNearby = TARGET_GAMES.keys.any { tPkg ->
                            val fg = lastFgTs[tPkg] ?: 0L
                            val svc = fgSvcStartTs[tPkg] ?: 0L
                            absDiff(ts, fg) < TimeUnit.MINUTES.toMillis(10) ||
                                absDiff(ts, svc) < TimeUnit.MINUTES.toMillis(10)
                        }

                        if (isImportantEvent && (isTarget || (ffActiveNearby && pkg != context.packageName))) {
                            val evName = when (ev.eventType) {
                                EVENT_FOREGROUND -> "FOREGROUND START"
                                EVENT_BACKGROUND -> "MOVED TO BACKGROUND"
                                EVENT_ACTIVITY_STOPPED -> "ACTIVITY STOPPED"
                                EVENT_FG_SERVICE_START, EVENT_CONTINUING_FG_SERVICE -> "BG SERVICE STARTED"
                                EVENT_FG_SERVICE_STOP -> "BG SERVICE STOPPED"
                                else -> "EVENT"
                            }
                            val cat = KnownAppsCatalog.resolveCategory(pkg, false)
                            val isAlert = !isTarget && (
                                pkg == "com.android.shell" ||
                                    cat.name == "TAMPER_TOOL" ||
                                    ev.eventType == EVENT_FG_SERVICE_START
                                )
                            val detail = if (isTarget) {
                                "${TARGET_GAMES[pkg]} state changed -> $evName"
                            } else {
                                "Concurrent BG runner while Free Fire active"
                            }
                            newTraceLines.add(
                                TraceEntry(
                                    timestampMs = ts,
                                    packageName = pkg,
                                    appName = labelFor(pkg),
                                    eventLabel = evName,
                                    detail = detail,
                                    isAlert = isAlert
                                )
                            )
                        }
                    }
                }
            } catch (_: Throwable) { }

            // Also inspect UsageStats.lastTimeForegroundServiceUsed (API 29+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, stateWindowStart, now)
                    stats?.forEach { st ->
                        val pkg = st.packageName ?: return@forEach
                        val fgSvc = st.lastTimeForegroundServiceUsed
                        if (fgSvc > (fgSvcStartTs[pkg] ?: 0L) && fgSvc <= now) {
                            fgSvcStartTs[pkg] = fgSvc
                        }
                    }
                } catch (_: Throwable) { }
            }
        }

        // Legacy/process memory fallback
        val runningProcPkgs = mutableSetOf<String>()
        try {
            am?.runningAppProcesses?.forEach { proc ->
                proc.pkgList?.forEach { runningProcPkgs.add(it) }
                runningProcPkgs.add(proc.processName.substringBefore(":"))
            }
        } catch (_: Throwable) { }

        // Determine status of Free Fire India, Free Fire MAX, and Free Fire
        val targetStatuses = TARGET_GAMES.map { (pkg, name) ->
            val installed = installedTargets[pkg] == true
            val fgTs = lastFgTs[pkg] ?: 0L
            val bgTs = lastBgTs[pkg] ?: 0L
            val svcStart = fgSvcStartTs[pkg] ?: 0L
            val svcStop = fgSvcStopTs[pkg] ?: 0L
            val lastAny = lastAnyEventTs[pkg] ?: 0L

            val fgSvcOpen = svcStart > 0L && svcStart > svcStop && svcStart >= now - TimeUnit.HOURS.toMillis(2)
            val recentBgSuspend = bgTs >= now - TimeUnit.MINUTES.toMillis(20) && bgTs >= fgTs
            val isInMem = runningProcPkgs.contains(pkg)

            val state = when {
                !installed -> TargetState.UNINSTALLED
                currentForegroundPkg == pkg || (fgTs > bgTs && fgTs >= now - TimeUnit.MINUTES.toMillis(5)) -> TargetState.FOREGROUND_ACTIVE
                fgSvcOpen || recentBgSuspend || isInMem -> TargetState.BACKGROUND_RUNNING
                else -> TargetState.IDLE
            }

            val detail = when (state) {
                TargetState.FOREGROUND_ACTIVE -> "Currently active on screen (${FormatUtils.formatRelativeTime(fgTs)})"
                TargetState.BACKGROUND_RUNNING -> {
                    when {
                        fgSvcOpen -> "Active background service (${FormatUtils.formatRelativeTime(svcStart)})"
                        recentBgSuspend -> "Paused in background (${FormatUtils.formatRelativeTime(bgTs)})"
                        else -> "Running in background memory"
                    }
                }
                TargetState.IDLE -> if (lastAny > 0L) "Last activity ${FormatUtils.formatRelativeTime(lastAny)}" else "No activity in last 2h"
                TargetState.UNINSTALLED -> "Not installed on device"
            }

            TargetStatus(
                packageName = pkg,
                displayName = name,
                isInstalled = installed,
                state = state,
                fgServiceActive = fgSvcOpen,
                lastEventTimeMs = maxOf(fgTs, bgTs, svcStart, lastAny),
                detail = detail
            )
        }

        // Identify all active concurrent background runners right now / in last 15 min
        val anyFfRecentlyActive = targetStatuses.any {
            it.state == TargetState.FOREGROUND_ACTIVE ||
                it.state == TargetState.BACKGROUND_RUNNING ||
                it.lastEventTimeMs >= now - TimeUnit.MINUTES.toMillis(20)
        }

        for ((pkg, svcStart) in fgSvcStartTs) {
            if (pkg == context.packageName || TARGET_GAMES.containsKey(pkg)) continue
            val svcStop = fgSvcStopTs[pkg] ?: 0L
            val isOpenSvc = svcStart > svcStop && svcStart >= now - TimeUnit.HOURS.toMillis(1)
            val recentSvc = svcStart >= now - TimeUnit.MINUTES.toMillis(15)
            if (isOpenSvc || (anyFfRecentlyActive && recentSvc)) {
                val cat = KnownAppsCatalog.resolveCategory(pkg, false)
                val isSus = pkg == "com.android.shell" || cat.name == "TAMPER_TOOL"
                val reason = if (isOpenSvc) {
                    "Active Background Service (${FormatUtils.formatRelativeTime(svcStart)})"
                } else {
                    "BG Service during Free Fire window (${FormatUtils.formatRelativeTime(svcStart)})"
                }
                runnerCandidates[pkg] = ConcurrentRunner(
                    packageName = pkg,
                    appName = labelFor(pkg),
                    reason = reason,
                    timestampMs = svcStart,
                    isSuspiciousTool = isSus
                )
            }
        }

        // Also check recently active user/tamper/shell apps in last 10m if Free Fire ran
        if (anyFfRecentlyActive) {
            for ((pkg, ts) in lastFgTs) {
                if (pkg == context.packageName || TARGET_GAMES.containsKey(pkg)) continue
                if (ts >= now - TimeUnit.MINUTES.toMillis(10) && !runnerCandidates.containsKey(pkg)) {
                    val cat = KnownAppsCatalog.resolveCategory(pkg, false)
                    val isSus = pkg == "com.android.shell" || cat.name == "TAMPER_TOOL"
                    if (isSus || pkg.contains("island") || pkg.contains("shelter") || pkg.contains("vpn")) {
                        runnerCandidates[pkg] = ConcurrentRunner(
                            packageName = pkg,
                            appName = labelFor(pkg),
                            reason = "Switched / ran alongside Free Fire (${FormatUtils.formatRelativeTime(ts)})",
                            timestampMs = ts,
                            isSuspiciousTool = true
                        )
                    }
                }
            }
        }

        // Merge and persist trace log entries
        val persisted = loadPersistedTrace(context).toMutableList()
        for (entry in newTraceLines) {
            val dup = persisted.any {
                it.timestampMs == entry.timestampMs &&
                    it.packageName == entry.packageName &&
                    it.eventLabel == entry.eventLabel
            }
            if (!dup) persisted.add(entry)
        }
        val sortedTimeline = persisted.sortedByDescending { it.timestampMs }.take(MAX_TRACE_ENTRIES)
        savePersistedTrace(context, sortedTimeline, now)

        TraceSnapshot(
            targets = targetStatuses,
            concurrentRunners = runnerCandidates.values.sortedWith(
                compareByDescending<ConcurrentRunner> { it.isSuspiciousTool }
                    .thenByDescending { it.timestampMs }
            ),
            timeline = sortedTimeline,
            capturedAtMs = now
        )
    }

    fun clearTraceLog(context: Context) {
        context.getSharedPreferences(PREFS_TRACE, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_EVENTS)
            .remove(KEY_LAST_SEEN_TS)
            .apply()
    }

    private fun loadPersistedTrace(context: Context): List<TraceEntry> {
        val rawSet = context.getSharedPreferences(PREFS_TRACE, Context.MODE_PRIVATE)
            .getStringSet(KEY_EVENTS, emptySet()) ?: emptySet()
        return rawSet.mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 6) return@mapNotNull null
            TraceEntry(
                timestampMs = p[0].toLongOrNull() ?: return@mapNotNull null,
                packageName = p[1],
                appName = p[2],
                eventLabel = p[3],
                detail = p[4],
                isAlert = p[5] == "1"
            )
        }
    }

    private fun savePersistedTrace(context: Context, entries: List<TraceEntry>, lastTs: Long) {
        val encoded = entries.map { e ->
            val cleanName = e.appName.replace("|", " ")
            val cleanDetail = e.detail.replace("|", " ")
            "${e.timestampMs}|${e.packageName}|$cleanName|${e.eventLabel}|$cleanDetail|${if (e.isAlert) "1" else "0"}"
        }.toSet()
        context.getSharedPreferences(PREFS_TRACE, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_EVENTS, encoded)
            .putLong(KEY_LAST_SEEN_TS, lastTs)
            .apply()
    }

    private fun absDiff(a: Long, b: Long): Long = if (a > b) a - b else b - a
}
