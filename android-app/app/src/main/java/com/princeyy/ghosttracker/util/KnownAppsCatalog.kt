package com.princeyy.ghosttracker.util

import com.princeyy.ghosttracker.model.AppCategory
import java.util.Locale

/**
 * Forensic Catalog to resolve app names, categories, and installer origins.
 * (Vaults and Dating categories removed; focused on Sideloaded APKs, Shell, and Root tools)
 *
 * Developed by Princeyy
 */
object KnownAppsCatalog {

    private val KNOWN_PACKAGES = mapOf(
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

    /**
     * Resolves the installer source label from the installer package ID.
     */
    fun resolveInstallerSource(installerPackage: String?): Pair<String, Boolean> {
        return when (installerPackage) {
            "com.android.vending" -> Pair("Google Play Store", false)
            "com.sec.android.app.samsungapps" -> Pair("Samsung Galaxy Store", false)
            "com.huawei.appmarket" -> Pair("Huawei AppGallery", false)
            "com.xiaomi.mipicks" -> Pair("Xiaomi GetApps", false)
            "com.amazon.venezia" -> Pair("Amazon Appstore", false)
            "com.android.chrome" -> Pair("⚠️ Sideloaded via Chrome Browser", true)
            "org.mozilla.firefox" -> Pair("⚠️ Sideloaded via Firefox", true)
            "com.whatsapp" -> Pair("⚠️ Sideloaded via WhatsApp APK", true)
            "org.telegram.messenger" -> Pair("⚠️ Sideloaded via Telegram APK", true)
            "com.google.android.packageinstaller",
            "com.android.packageinstaller" -> Pair("⚠️ Sideloaded via Package Installer", true)
            null, "" -> Pair("⚠️ Sideloaded / Direct APK Installation", true)
            else -> Pair("⚠️ Sideloaded via $installerPackage", true)
        }
    }

    fun resolveCategory(packageName: String, isSideloaded: Boolean = false): AppCategory {
        val lower = packageName.lowercase()

        // 1. Android Shell & ADB commands
        if (packageName == "com.android.shell" || lower.contains("shell")) {
            return AppCategory.SYSTEM_SHELL
        }

        // 2. Root & Tamper tools
        if (lower.contains("kernelsu") ||
            lower.contains("apatch") ||
            lower.contains("magisk") ||
            lower.contains("supersu") ||
            lower.contains("shizuku") ||
            lower.contains("dhizuku") ||
            lower.contains("termux") ||
            lower.contains("lsposed") ||
            lower.contains("xposed") ||
            lower.contains("luckypatch") ||
            lower.contains("sdmse")
        ) {
            return AppCategory.TAMPER_TOOL
        }

        // 3. Sideloaded APKs
        if (isSideloaded || lower.contains("gbwhatsapp") || lower.contains("plus") || lower.contains("mod")) {
            return AppCategory.SIDELOADED_APK
        }

        // 4. Encrypted chats
        if (lower in listOf(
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
