# GhostTrack - Android Uninstalled App Forensics & Origin Tracker
### Engineered & Designed by Princeyy

An elite Android forensic application and intelligence suite that detects **whole uninstalled (ghost) apps**, classifies **installer provenance** (Google Play Store vs Chrome sideloaded vs WhatsApp APK vs Telegram APK vs Unknown/Deleted), monitors **active background services**, explains **`com.android.shell` (UID 2000)** triggers, audits **Bootloader/OEM Unlocking, Root (KernelSU/APatch/Magisk), and SELinux status**, and scans **30-day MediaStore Trash & cache recovery**.

---

## 🔍 How It Detects Whole Uninstalled Apps (Even Prior to Installation)

### Multi-Source Android Forensics Engine
1. **Multi-Interval UsageStats Inspection**: Queries `INTERVAL_DAILY`, `INTERVAL_WEEKLY`, `INTERVAL_MONTHLY`, `INTERVAL_YEARLY`, `queryAndAggregateUsageStats`, and 14-day `UsageEvents` simultaneously (taking `maxOf` across buckets so zero apps are missed and foreground time is never double-counted).
2. **Residual Uninstalled Packages (`MATCH_UNINSTALLED_PACKAGES`)**: Inspects PackageManager residual package metadata (`FLAG_INSTALLED == 0`) to recover original app labels and installer origins for apps removed with kept data.
3. **Real-Time Uninstall Listener & Snapshot Cache**: `PackageUninstallReceiver` listens for OS-level `ACTION_PACKAGE_REMOVED` broadcasts, preserving app labels and installer provenance before OS cleanup.

---

## ⚡ Key Features

- 👻 **Whole Uninstalled Apps Detection**: Full device history scan by default (no 7-day cutoff hiding older ghost apps).
- 📦 **Granular Installer Origin Categorizer**:
  - 🛡️ **Play Store** (`com.android.vending`)
  - 🌐 **Chrome / Browser Sideloaded** (`com.android.chrome`, Firefox, Samsung Internet, etc.)
  - 💬 **WhatsApp APK Sideloaded** (`com.whatsapp`, `com.whatsapp.w4b`)
  - ✈️ **Telegram APK Sideloaded** (`org.telegram.messenger`)
  - 📦 **APK / File / ADB Installer** (`packageinstaller`, MT Manager, Files, ZArchiver, `adb install`)
  - 🏪 **OEM Stores** (Samsung Galaxy Store, Xiaomi GetApps, Oppo/Realme, Vivo, Huawei)
  - ❓ **Unknown / Deleted Unknown Apps** (includes both installed AND uninstalled unknown-origin apps)
- 🔄 **Live & Recent Background Running Packages**: Uses `UsageEvents` (`FOREGROUND_SERVICE_START` / `STOP`), `lastTimeForegroundServiceUsed`, and recent background notifications/events to detect active background services on Android 8–15.
- 🎯 **Free Fire India / MAX Real-Time BG Runner Trace**: Live 2-second monitor (`FreeFireTraceActivity` + optional `FreeFireTraceService`) tracking `com.dts.freefireindia`, `com.dts.freefiremax`, `com.dts.freefireth`, and concurrent background runners while playing.
- ⚡ **`com.android.shell` Forensic Explainer**: Attributes UID 2000 shell usage to USB ADB, LADB, Shizuku, Dhizuku, Termux, or ADB-installed packages with timestamp correlation.
- 🛡️ **Root, OEM Unlock, SELinux & Log Gap Audit**:
  - **Deep Root Detection**: KernelSU, APatch, Magisk, SuperSU, `su` binaries, and `/proc/mounts` hooks.
  - **Bootloader & OEM Integrity**: `ro.boot.flash.locked`, `ro.boot.verifiedbootstate`, `vbmeta.device_state`, dm-verity, Knox EFUSE, and `sys.oem_unlock_allowed`.
  - **Multi-Probe SELinux Check**: Checks `/sys/fs/selinux/enforce`, `android.os.SELinux` API, `ro.boot.selinux`, `getenforce` stdout/stderr, and `/proc/self/attr/current` MAC sandbox context.
  - **Epoch-Safe Log Gap & Factory Reset Check**: Ignores 1970/2009 prebuilt ROM placeholder timestamps cleanly.
- 🗑️ **30-Day Deleted Files Scanner (Files Only)**: Scans Android 11+ MediaStore Trash (`IS_TRASHED = 1`), `.Trash` folders, and in-place `.trashed-*` files (PDF, DOCX, APK, ZIP, TXT, etc., excluding photos/videos/audio) with one-tap copy recovery to Downloads.
- 📤 **Multi-Format Forensic Exporter**: `.txt`, `.csv`, and `.json` exports plus Discord webhook audit sync.
- 👑 **Cryptographic License Suite**: Hardware-bound (HWID) HMAC-SHA256 licensing.

---

## 📁 Repository Structure

```
Princeyy-App-Ghost-Tracker/
├── android-app/                            # Native Android Studio Project
│   ├── app/src/main/java/com/princeyy/ghosttracker/
│   │   ├── MainActivity.kt                 # Main dashboard, ViewModel cache, categorizer & FileProvider exports
│   │   ├── TamperDetectionActivity.kt      # Root, Bootloader, SELinux & Log Gap audit
│   │   ├── DeletedFilesActivity.kt         # 30-day non-media deleted files recovery UI
│   │   ├── FreeFireTraceActivity.kt        # Free Fire India / MAX real-time BG runner trace UI
│   │   ├── engine/UsageAnalyzer.kt         # Multi-interval ghost, background & origin engine
│   │   ├── forensics/TamperDetector.kt     # Deep root, OEM unlock, SELinux & log gap engine
│   │   ├── forensics/DeletedFilesScanner.kt # Non-media IS_TRASHED, .Trash & .trashed-* scanner
│   │   ├── forensics/FreeFireTraceEngine.kt # Real-time Free Fire & concurrent BG runner tracer
│   │   ├── service/FreeFireTraceService.kt # Optional foreground monitor service for live sessions
│   │   ├── license/LicenseManager.kt       # HWID & HMAC-SHA256 vault
│   │   ├── license/DiscordNotifier.kt      # Webhook audit dispatcher
│   │   ├── receiver/PackageUninstallReceiver.kt # Real-time uninstall listener & cache
│   │   ├── model/AppUsageInfo.kt           # Forensic models & InstallerOrigin categorizer
│   │   ├── ui/AppAdapter.kt                # Multi-filter RecyclerView adapter
│   │   └── util/KnownAppsCatalog.kt        # App, installer origin & tamper catalog
│   └── app/src/main/res/                   # Dark cyber/forensic Material 3 layouts
├── web-dashboard/                          # Interactive Web Suite
│   ├── index.html                          # Visual forensic dashboard, categorizer & keygen
│   └── icon.png                            # Master GhostTrack icon
├── admin-tools/                            # Administration & Licensing
│   ├── key_generator.py                    # CLI tool for generating & verifying keys
│   ├── key_generator.html                  # Web-based key generator & verifier portal
│   └── discord_bot.py                      # Discord Slash command bot (/gen, /verify, /trial)
├── .github/workflows/build-apk.yml         # Automated GitHub Actions CI APK build
├── deploy_to_github.bat                    # One-click GitHub synchronization
├── start_preview.py                        # Local web server & browser previewer
└── SETUP_GUIDE.md                          # Setup and execution instructions
```

---

## 👑 Credits & Licensing

Engineered and Designed with passion by **Princeyy**.
Protected by Princeyy CryptoVault & HWID licensing.
Forensic scans are computed on-device. Nothing is uploaded automatically. The only network
features are buttons the user taps: the license request (sends Device ID, phone model and the
Discord name typed in) and the optional "Send audit summary" (shows exactly what is sent and
asks for confirmation first).

### Build-time secrets
The Discord webhook is no longer in the source. Provide `DISCORD_WEBHOOK_URL` (and optionally
`DISCORD_INVITE_URL`) as environment variables / GitHub Actions secrets, or in
`android-app/local.properties`. If blank, those buttons are simply disabled.
