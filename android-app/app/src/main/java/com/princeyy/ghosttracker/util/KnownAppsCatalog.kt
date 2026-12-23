package com.princeyy.ghosttracker.util

import android.content.pm.PackageManager
import android.os.Build
import com.princeyy.ghosttracker.model.AppCategory
import com.princeyy.ghosttracker.model.InstallerOrigin
import java.util.Locale

/**
 * Forensic Catalog to resolve app names, categories, installer origins,
 * and high-risk declared permissions.
 *
 * Developed by Princeyy
 */
object KnownAppsCatalog {

    data class InstallerResolution(
        val origin: InstallerOrigin,
        val label: String,
        val isSideloadedOrUnknown: Boolean
    )

    private val KNOWN_PACKAGES = mapOf(
        // === FREE FIRE VARIANTS ===
        "com.dts.freefiremax" to "Free Fire MAX",
        "com.dts.freefireindia" to "Free Fire India",
        "com.dts.freefireth" to "Free Fire",

        // === ANDROID SYSTEM SHELL & ADB ===
        "com.android.shell" to "Android System Shell (ADB)",
        "com.draco.ladb" to "LADB (Wireless ADB)",
        "moe.shizuku.privileged.api" to "Shizuku Privileged API",
        "rikka.shizuku" to "Shizuku API Server",
        "com.rosan.dhizuku" to "Dhizuku Device Admin Shell",
        "com.termux" to "Termux Linux Environment",
        "jackpal.androidterm" to "Android Terminal Emulator",

        // === ROOT MANAGERS & MODIFIED ENVIRONMENTS ===
        "me.weishu.kernelsu" to "KernelSU (Kernel-Level Root)",
        "me.bmax.apatch" to "APatch (KernelPatch Root)",
        "com.topjohnwu.magisk" to "Magisk Root Manager",
        "eu.chainfire.supersu" to "SuperSU",
        "org.lsposed.manager" to "LSPosed Framework",
        "de.robv.android.xposed.installer" to "Xposed Framework",
        "bin.mt.plus" to "MT Manager (APK Modifier)",
        "com.mcal.npmanager" to "NP Manager",
        "io.github.muntashirakon.AppManager" to "App Manager",
        "eu.darken.sdmse" to "SD Maid 2 / SE",
        "com.chelpus.lackypatch" to "Lucky Patcher",

        // === ENCRYPTED & PRIVATE MESSAGING ===
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram X",
        "org.thoughtcrime.securesms" to "Signal Private Messenger",
        "network.loki.messenger" to "Session - Private Messenger",
        "com.myriad.wickrme" to "Wickr Me",
        "com.snapchat.android" to "Snapchat",
        "com.gbwhatsapp" to "GBWhatsApp (Modified APK)",
        "com.whatsapp.plus" to "WhatsApp Plus (Modified APK)",
        "com.fmwhatsapp" to "FMWhatsApp (Modified APK)",
        "com.yowhatsapp" to "YoWhatsApp (Modified APK)",
        "ch.threema.app" to "Threema",
        "chat.simplex.app" to "SimpleX Chat",
        "org.briarproject.briar.android" to "Briar",

        // === CORE SOCIAL & PRODUCTIVITY APPS ===
        "com.whatsapp" to "WhatsApp Messenger",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "com.instagram.android" to "Instagram",
        "com.facebook.katana" to "Facebook",
        "com.facebook.orca" to "Messenger",
        "com.facebook.lite" to "Facebook Lite",
        "com.google.android.youtube" to "YouTube",
        "com.google.android.apps.youtube.music" to "YouTube Music",
        "com.google.android.gm" to "Gmail",
        "com.google.android.apps.photos" to "Google Photos",
        "com.google.android.apps.maps" to "Google Maps",
        "com.google.android.googlequicksearchbox" to "Google",
        "com.android.chrome" to "Google Chrome",
        "com.twitter.android" to "X (formerly Twitter)",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
        "com.spotify.music" to "Spotify",
        "com.netflix.mediaclient" to "Netflix",
        "com.amazon.mShop.android.shopping" to "Amazon Shopping",
        "com.discord" to "Discord",
        "com.reddit.frontpage" to "Reddit",
        "com.linkedin.android" to "LinkedIn",
        "com.supercell.clashofclans" to "Clash of Clans",
        "com.tencent.ig" to "PUBG Mobile",
        "com.pubg.imobile" to "BGMI",
        "com.roblox.client" to "Roblox",
        "com.truecaller" to "Truecaller",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "org.videolan.vlc" to "VLC Player"
    )

    private val EXACT_TAMPER_PACKAGES = setOf(
        "com.draco.ladb",
        "com.pdanet.android",
        "com.adbwireless",
        "moe.shizuku.privileged.api",
        "rikka.shizuku",
        "com.rikkati.assistant",
        "com.rosan.dhizuku",
        "me.weishu.kernelsu",
        "me.bmax.apatch",
        "com.topjohnwu.magisk",
        "eu.chainfire.supersu",
        "com.noshufou.android.su",
        "com.termux",
        "jackpal.androidterm",
        "com.jrummy.terminal",
        "bin.mt.plus",
        "com.mcal.npmanager",
        "io.github.muntashirakon.AppManager",
        "org.lsposed.manager",
        "de.robv.android.xposed.installer",
        "com.chelpus.lackypatch",
        "eu.darken.sdmse",
        "eu.darken.sdm"
    )

    private val EXACT_MODDED_APK_PACKAGES = setOf(
        "com.gbwhatsapp",
        "com.whatsapp.plus",
        "com.fmwhatsapp",
        "com.yowhatsapp",
        "com.aero.whatsapp",
        "com.fouad.whatsapp",
        "com.instander.android",
        "com.honista.app",
        "app.revanced.android.youtube",
        "com.vanced.android.youtube"
    )

    private val HIGH_RISK_PERMISSIONS = linkedMapOf(
        "android.permission.SYSTEM_ALERT_WINDOW" to "🪟 Overlay / Draw Over Other Apps (Mod Menus / Floating Tools)",
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "♿ Accessibility Service (Screen Reading / Auto-Click)",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "📦 Can Install Other APKs",
        "android.permission.PACKAGE_USAGE_STATS" to "📊 Usage Access (Monitors App Activity)",
        "android.permission.MANAGE_EXTERNAL_STORAGE" to "📂 All Files Access",
        "android.permission.WRITE_SECURE_SETTINGS" to "⚙️ Modify Secure System Settings",
        "android.permission.READ_LOGS" to "📜 Read System Logs"
    )

    fun inspectRiskyPermissions(pm: PackageManager, packageName: String): List<String> {
        return try {
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_PERMISSIONS
            } else {
                PackageManager.GET_PERMISSIONS
            }
            val info = pm.getPackageInfo(packageName, flags)
            val requested = info.requestedPermissions ?: return emptyList()
            val found = mutableListOf<String>()
            for (perm in requested) {
                HIGH_RISK_PERMISSIONS[perm]?.let { found.add(it) }
            }
            found.distinct()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun resolveAppName(packageName: String): String {
        KNOWN_PACKAGES[packageName]?.let { return it }

        val segments = packageName.split(".").filter {
            it !in listOf("com", "org", "net", "io", "android", "app", "apps", "client", "mobile", "official")
        }

        if (segments.isNotEmpty()) {
            val lastSegment = segments.last()
            return formatSegmentToTitle(lastSegment)
        }

        return packageName
    }

    fun resolveInstallerSource(installerPackage: String?): Pair<String, Boolean> {
        val res = resolveInstallerOrigin(
            installerPackage = installerPackage,
            packageName = "",
            isSystemApp = false,
            isInstalled = true
        )
        return Pair(res.label, res.isSideloadedOrUnknown)
    }

    fun resolveInstallerOrigin(
        installerPackage: String?,
        packageName: String = "",
        isSystemApp: Boolean = false,
        isInstalled: Boolean = true
    ): InstallerResolution {
        if (packageName == "com.android.shell") {
            return InstallerResolution(
                origin = InstallerOrigin.SYSTEM_SHELL,
                label = "⚡ Built-in System Binary (UID 2000)",
                isSideloadedOrUnknown = false
            )
        }

        val cleanInstaller = installerPackage?.trim()?.takeIf { it.isNotEmpty() }

        return when (cleanInstaller) {
            "com.android.vending" -> InstallerResolution(
                origin = InstallerOrigin.PLAY_STORE,
                label = "🛡️ Google Play Store",
                isSideloadedOrUnknown = false
            )
            "com.sec.android.app.samsungapps" -> InstallerResolution(
                origin = InstallerOrigin.OEM_STORE,
                label = "🏪 Samsung Galaxy Store",
                isSideloadedOrUnknown = false
            )
            "com.huawei.appmarket" -> InstallerResolution(
                origin = InstallerOrigin.OEM_STORE,
                label = "🏪 Huawei AppGallery",
                isSideloadedOrUnknown = false
            )
            "com.xiaomi.mipicks", "com.xiaomi.market" -> InstallerResolution(
                origin = InstallerOrigin.OEM_STORE,
                label = "🏪 Xiaomi GetApps",
                isSideloadedOrUnknown = false
            )
            "com.heytap.market", "com.oppo.market", "com.realme.market" -> InstallerResolution(
                origin = InstallerOrigin.OEM_STORE,
                label = "🏪 Oppo / Realme App Market",
                isSideloadedOrUnknown = false
            )
            "com.vivo.appstore" -> InstallerResolution(
                origin = InstallerOrigin.OEM_STORE,
                label = "🏪 Vivo V-Appstore",
                isSideloadedOrUnknown = false
            )
            "com.amazon.venezia" -> InstallerResolution(
                origin = InstallerOrigin.OEM_STORE,
                label = "🏪 Amazon Appstore",
                isSideloadedOrUnknown = false
            )
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary" -> InstallerResolution(
                origin = InstallerOrigin.CHROME_SIDELOAD,
                label = "🌐 Sideloaded via Chrome Browser",
                isSideloadedOrUnknown = true
            )
            "org.mozilla.firefox",
            "com.sec.android.app.sbrowser",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.brave.browser",
            "com.microsoft.emmx",
            "com.UCMobile.intl",
            "com.duckduckgo.mobile.android",
            "com.android.browser" -> InstallerResolution(
                origin = InstallerOrigin.CHROME_SIDELOAD,
                label = "🌐 Sideloaded via Browser (${resolveAppName(cleanInstaller)})",
                isSideloadedOrUnknown = true
            )
            "com.whatsapp", "com.whatsapp.w4b" -> InstallerResolution(
                origin = InstallerOrigin.WHATSAPP_SIDELOAD,
                label = "💬 Sideloaded via WhatsApp APK",
                isSideloadedOrUnknown = true
            )
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram" -> InstallerResolution(
                origin = InstallerOrigin.TELEGRAM_SIDELOAD,
                label = "✈️ Sideloaded via Telegram APK",
                isSideloadedOrUnknown = true
            )
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.oplus.appdetail",
            "com.coloros.appdetail",
            "com.google.android.apps.nbu.files",
            "com.sec.android.app.myfiles",
            "com.mi.android.globalFileexplorer",
            "bin.mt.plus",
            "ru.zdevs.zarchiver",
            "com.estrongs.android.pop" -> InstallerResolution(
                origin = InstallerOrigin.PACKAGE_INSTALLER,
                label = "📦 Sideloaded via Package / File Installer",
                isSideloadedOrUnknown = true
            )
            "com.android.shell" -> InstallerResolution(
                origin = InstallerOrigin.PACKAGE_INSTALLER,
                label = "⚡ Sideloaded via ADB (adb install)",
                isSideloadedOrUnknown = true
            )
            null -> {
                when {
                    isInstalled && isSystemApp -> InstallerResolution(
                        origin = InstallerOrigin.SYSTEM_PRELOAD,
                        label = "⚙️ System / Preinstalled App",
                        isSideloadedOrUnknown = false
                    )
                    !isInstalled -> InstallerResolution(
                        origin = InstallerOrigin.UNKNOWN_ORIGIN,
                        label = "❓ Unknown Source (Deleted App)",
                        isSideloadedOrUnknown = true
                    )
                    else -> InstallerResolution(
                        origin = InstallerOrigin.UNKNOWN_ORIGIN,
                        label = "❓ Unknown Source / Direct APK",
                        isSideloadedOrUnknown = true
                    )
                }
            }
            else -> InstallerResolution(
                origin = InstallerOrigin.PACKAGE_INSTALLER,
                label = "📦 Sideloaded via ${resolveAppName(cleanInstaller)} ($cleanInstaller)",
                isSideloadedOrUnknown = true
            )
        }
    }

    fun resolveCategory(packageName: String, isSideloaded: Boolean = false): AppCategory {
        // Exact match only: substring "shell" matches harmless OEM/Android packages
        if (packageName == "com.android.shell") {
            return AppCategory.SYSTEM_SHELL
        }

        if (packageName in EXACT_TAMPER_PACKAGES) {
            return AppCategory.TAMPER_TOOL
        }

        // Exact modded APK packages only (never substring "plus" or "mod")
        if (isSideloaded || packageName in EXACT_MODDED_APK_PACKAGES) {
            return AppCategory.SIDELOADED_APK
        }

        if (packageName in listOf(
                "org.telegram.messenger",
                "org.telegram.messenger.web",
                "org.thoughtcrime.securesms",
                "network.loki.messenger",
                "com.myriad.wickrme",
                "chat.simplex.app",
                "ch.threema.app"
            )
        ) {
            return AppCategory.SECRET_MESSAGING
        }

        return AppCategory.GENERAL
    }

    private fun formatSegmentToTitle(segment: String): String {
        return segment
            .replace("_", " ")
            .replace("-", " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            }
    }
}
