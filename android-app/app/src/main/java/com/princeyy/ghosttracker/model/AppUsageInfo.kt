package com.princeyy.ghosttracker.model

import android.graphics.drawable.Drawable

/**
 * Categorization of apps for forensic risk assessment.
 * Vaults and Dating categories have been removed in favor of
 * installer sources, shell triggers, background execution, and root/tamper analysis.
 */
enum class AppCategory(val title: String, val badge: String, val colorHex: String) {
    SIDELOADED_APK("Sideloaded / Non-Play Store", "📦 SIDELOADED", "#F59E0B"),
    PLAY_STORE("Google Play Verified", "🛡️ PLAY STORE", "#10B981"),
    SYSTEM_SHELL("Android System Shell / ADB", "⚡ SHELL", "#EF4444"),
    BACKGROUND_ACTIVE("Active Background Process", "🔄 BACKGROUND", "#06B6D4"),
    TAMPER_TOOL("Root / Tamper Environment", "⚠️ ROOT/TAMPER", "#EF4444"),
    SECRET_MESSAGING("Private / Encrypted Chat", "💬 CHAT", "#8B5CF6"),
    GENERAL("General", "", "#6B7280")
}

/**
 * Individual recorded foreground session timeline slice.
 */
data class UsageSession(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val durationMs: Long
)

/**
 * Represents comprehensive usage forensics for an application,
 * whether it is currently installed or was uninstalled.
 *
 * Developed by Princeyy
 */
data class AppUsageInfo(
    val packageName: String,
    val appName: String,
    val isInstalled: Boolean,
    val totalForegroundTimeMs: Long,
    val firstTimeStamp: Long,
    val lastTimeUsed: Long,
    val sessionCount: Int,
    val avgSessionDurationMs: Long = if (sessionCount > 0) totalForegroundTimeMs / sessionCount else 0L,
    val icon: Drawable? = null,
    val category: AppCategory = AppCategory.GENERAL,
    val sessions: List<UsageSession> = emptyList(),
    val uninstalledAtMs: Long = 0L,
    val installerPackage: String? = null,
    val installerSourceLabel: String = "Google Play Store",
    val isCurrentlyRunningBackground: Boolean = false,
    val shellTriggerCorrelation: String? = null
)
