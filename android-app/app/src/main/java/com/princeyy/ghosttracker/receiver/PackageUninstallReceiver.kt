package com.princeyy.ghosttracker.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.princeyy.ghosttracker.R
import com.princeyy.ghosttracker.util.KnownAppsCatalog

/**
 * BroadcastReceiver that listens for Android system-level package removal events.
 *
 * When ANY app is uninstalled on the device, Android broadcasts ACTION_PACKAGE_REMOVED.
 * We catch this instantly and:
 *   1. Save it (with its cached app label and installer source) to a persistent uninstall log
 *   2. Post an immediate forensic notification alert to user
 *
 * Developed by Princeyy
 */
class PackageUninstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action

        // New installs: remember the label + installer NOW, so that if the app is uninstalled
        // before GhostTrack is opened again we still know what it was and where it came from.
        if (action == Intent.ACTION_PACKAGE_ADDED) {
            val added = intent.data?.schemeSpecificPart ?: return
            if (added.isNotBlank() && added != context.packageName) snapshotPackage(context, added)
            return
        }

        if (action != Intent.ACTION_PACKAGE_REMOVED && action != Intent.ACTION_PACKAGE_FULLY_REMOVED) {
            return
        }

        // Skip if it's a package being updated (not a true uninstall)
        val isUpdate = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        if (isUpdate) return

        val packageName = intent.data?.schemeSpecificPart ?: return
        if (packageName.isBlank() || packageName == context.packageName) return

        // Try to get the friendly name and installer package from the installed cache
        val prefs = context.getSharedPreferences("princeyy_installed_cache", Context.MODE_PRIVATE)
        val seenV2 = prefs.getStringSet("seen_packages_v2", emptySet()) ?: emptySet()
        val seenV1 = prefs.getStringSet("seen_packages", emptySet()) ?: emptySet()

        var cachedName: String? = null
        var cachedInstaller: String = ""

        for (entry in seenV2) {
            val parts = entry.split("|")
            if (parts.getOrNull(0) == packageName) {
                cachedName = parts.getOrNull(1)
                cachedInstaller = parts.getOrNull(3) ?: ""
                break
            }
        }
        if (cachedName.isNullOrBlank()) {
            for (entry in seenV1) {
                val parts = entry.split("|")
                if (parts.getOrNull(0) == packageName) {
                    cachedName = parts.getOrNull(1)
                    break
                }
            }
        }

        val appName = if (!cachedName.isNullOrBlank()) {
            cachedName
        } else {
            KnownAppsCatalog.resolveAppName(packageName)
        }

        val uninstallTime = System.currentTimeMillis()

        // Write to the uninstall log
        val uninstallPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingLog = uninstallPrefs.getStringSet(KEY_UNINSTALLED, mutableSetOf()) ?: mutableSetOf()

        // Remove any existing entry for this package (avoid duplicates if re-uninstalled)
        val updatedLog = existingLog.filter { entry ->
            entry.split("|").getOrNull(0) != packageName
        }.toMutableSet()

        // Format: packageName|appName|uninstallTimeMs|installerPkg
        updatedLog.add("$packageName|${appName.replace("|", " ")}|$uninstallTime|$cachedInstaller")

        // Keep up to 500 entries to capture full uninstall history
        val trimmedLog = if (updatedLog.size > 500) {
            updatedLog.sortedByDescending {
                it.split("|").getOrNull(2)?.toLongOrNull() ?: 0L
            }.take(500).toSet()
        } else {
            updatedLog
        }

        // commit(): the process can be killed right after onReceive returns
        uninstallPrefs.edit().putStringSet(KEY_UNINSTALLED, trimmedLog).commit()

        // Dispatch instant forensic notification
        showUninstallNotification(context, appName, packageName)
    }

    private fun snapshotPackage(context: Context, packageName: String) {
        try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            val label = pm.getApplicationLabel(info).toString().replace("|", " ")
            val installer = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val src = pm.getInstallSourceInfo(packageName)
                    src.installingPackageName ?: src.initiatingPackageName ?: src.originatingPackageName
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstallerPackageName(packageName)
                }
            } catch (e: Throwable) {
                null
            } ?: ""

            val prefs = context.getSharedPreferences("princeyy_installed_cache", Context.MODE_PRIVATE)
            val current = prefs.getStringSet("seen_packages_v2", emptySet()) ?: emptySet()
            val updated = current.filter { it.substringBefore("|") != packageName }.toMutableSet()
            updated.add("$packageName|$label|${System.currentTimeMillis()}|$installer")
            prefs.edit().putStringSet("seen_packages_v2", updated).commit()
        } catch (e: Throwable) {
            // Best effort only
        }
    }

    private fun showUninstallNotification(context: Context, appName: String, packageName: String) {
        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channelId = "ghosttrack_uninstalls"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId,
                    "GhostTrack Forensics Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts when apps are uninstalled from the device"
                    enableLights(true)
                    lightColor = android.graphics.Color.RED
                    enableVibration(true)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pendingIntent = if (launchIntent != null) {
                PendingIntent.getActivity(
                    context,
                    packageName.hashCode(),
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
                )
            } else null

            val notification = NotificationCompat.Builder(context, channelId)
<<<<<<< HEAD
                .setSmallIcon(R.drawable.ic_notification)
=======
                .setSmallIcon(R.drawable.ic_stat_ghost)
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                .setContentTitle("👻 Ghost App Detected: $appName")
                .setContentText("Package $packageName was just uninstalled.")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("🚨 FORENSIC ALERT: '$appName' ($packageName) was just uninstalled from this phone. Open GhostTrack to view full forensic timeline.")
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .apply {
                    if (pendingIntent != null) setContentIntent(pendingIntent)
                }
                .build()

            notificationManager.notify(packageName.hashCode(), notification)
        } catch (e: Throwable) {
            // Silently ignore notification failure
        }
    }

    companion object {
        const val PREFS_NAME = "princeyy_uninstall_log"
        const val KEY_UNINSTALLED = "uninstalled_packages"

        /**
         * Returns all uninstalled package entries from the persistent log.
         * Format per entry: "packageName|appName|uninstallTimeMs|installerPkg"
         */
        fun getUninstallLog(context: Context): Set<String> {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(KEY_UNINSTALLED, emptySet()) ?: emptySet()
        }

        fun removeFromLog(context: Context, packageName: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val current = prefs.getStringSet(KEY_UNINSTALLED, emptySet()) ?: emptySet()
            val updated = current.filter { it.split("|").getOrNull(0) != packageName }.toSet()
            prefs.edit().putStringSet(KEY_UNINSTALLED, updated).apply()
        }
    }
}
