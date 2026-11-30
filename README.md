# GhostTrack - Android Uninstalled App Forensics & Usage Tracker
### Engineered & Designed by Princeyy

An elite Android forensic application and intelligence tool that detects, monitors, and analyzes **uninstalled (ghost) apps**, disguised calculator vaults, secret photo lockers, dating apps, and device tampering alongside currently installed applications.

---

## 🔍 How It Detects Uninstalled Apps (Even Prior to Installation)

A common belief is that an app cannot know what happened before it was installed. **On Android, that is not true!**

### The Core Technology: Android `UsageStatsManager` & Package Subsystems
1. **Low-Level Android System Service**: Android maintains a privileged operating system service called `usagestats` (located in `/data/system/usagestats/`).
2. **Persistent Historical Records**: This service continuously records package activity events (`ACTIVITY_RESUMED`, `ACTIVITY_PAUSED`, foreground timestamps, and interval durations) for **every application that ever ran on the phone**.
3. **Preserved on Uninstallation**: When a user uninstalls an application, Android removes the APK and the private storage directory (`/data/data/<package>`), **but the historical usage metrics in the system logs remain preserved** across daily, weekly, monthly, and yearly aggregation windows.
4. **Cross-Referencing Engine**: When **GhostTrack by Princeyy** is granted **Usage Access** (`android.permission.PACKAGE_USAGE_STATS`), it queries the system's historical logs (`UsageStatsManager.queryUsageStats` and `UsageStatsManager.queryEvents`).
5. **Ghost Classification**: GhostTrack retrieves all packages with recorded activity and cross-checks them against `PackageManager.getInstalledPackages(0)`. Any package with recorded foreground activity that is **absent from `PackageManager`** is flagged as an **UNINSTALLED GHOST APP**!
6. **Real-Time System Broadcast Sniffer**: A dedicated `PackageUninstallReceiver` listens for OS-level `ACTION_PACKAGE_REMOVED` broadcasts, capturing offline or instant uninstalls and immediately posting forensic alerts.

---

## ⚡ Key Features

- 👻 **Uninstalled Ghost App Detection**: Exposes applications uninstalled before or after GhostTrack was installed.
- ⏱️ **Exact Foreground Screen Time (`fg time`)**: Accurate calculation avoiding double-counting, displayed in hours, minutes, and seconds.
- 🔔 **Instant Ghost App Alerts**: System notification triggered the second an application is removed from the device.
- 🔒 **Secret Vault & Hider Scanner**: Deep detection of disguised calculators (HideX, HideU, AmorK, Clock Vault, Sgallery, Dual Space, Private Zone, Parallel Space).
- 📁 **Leftover Storage Remnant Forensics**: Scans device shared storage for orphaned vault directories and hidden `.nomedia` encrypted photo/video folders.
- 💘 **Dating & Secret Chat Categorization**: Automatic risk profiling for dating apps (Tinder, Bumble, Hinge, Pure, Grindr, Feeld) and encrypted chats (Telegram, Signal, Session, WhatsApp Mods).
- 🕵️ **Forensic Tamper & Integrity Engine 2.0**:
  - Detects Wireless ADB, LADB, and Termux terminal execution.
  - Detects Shizuku & Dhizuku privileged shell access.
  - Detects KernelSU, APatch, and Magisk root environments.
  - Accurate **Usage Log Gap Detection** comparing OS setup time against earliest usage records.
  - Multi-signal **Factory Reset Detector** to catch deliberate evidence wiping.
- 🔀 **Advanced Sorting & Filtering**:
  - Filter: `Uninstalled Only`, `Vaults & Dating`, `Installed`, `All Apps`.
  - Sort: By Screen Time, Last Used, Launch Count, App Name.
- 📤 **Multi-Format Forensic Exporter**: One-click sharing to **Formatted Audit Report (.txt)**, **Spreadsheet Data (.csv)**, or **Structured Data (.json)**.
- 👑 **Cryptographic License Suite**: Hardware-bound (HWID) HMAC-SHA256 licensing with time-limits (hours/days/lifetime) and scan quotas. Auto-locks once quota expires.
- 🌐 **Interactive Cyberpunk Web Dashboard**: Full browser preview (`start_preview.py`) with visual category telemetry, live ADB log parser, and built-in Admin Key Generator & Verifier.

---

## 📁 Repository Structure

```
Princeyy-App-Ghost-Tracker/
├── android-app/                       # Native Android Studio Project
│   ├── app/
│   │   ├── src/main/java/com/princeyy/ghosttracker/
│   │   │   ├── MainActivity.kt        # Main forensic dashboard & exporters
│   │   │   ├── TamperDetectionActivity.kt  # Deep device integrity screen
│   │   │   ├── engine/UsageAnalyzer.kt # Core UsageStats & ghost engine
│   │   │   ├── forensics/TamperDetector.kt # ADB, Root, KernelSU & Log gap detector
│   │   │   ├── forensics/VaultFileScanner.kt # Storage traces & hidden vaults
│   │   │   ├── license/LicenseManager.kt # HWID & HMAC-SHA256 vault
│   │   │   ├── license/DiscordNotifier.kt # Webhook audit dispatcher
│   │   │   ├── receiver/PackageUninstallReceiver.kt # Real-time uninstall listener & alerts
│   │   │   ├── model/AppUsageInfo.kt  # Forensic data models & categories
│   │   │   ├── ui/AppAdapter.kt       # Multi-mode RecyclerView adapter & sorting
│   │   │   └── util/KnownAppsCatalog.kt # 100+ signatures for vaults/dating/chat
│   │   └── src/main/res/              # Cyberpunk dark neon UI & layouts
├── web-dashboard/                     # Interactive Web Suite
│   ├── index.html                     # Visual forensic dashboard, analytics & keygen
│   └── icon.png                       # Master GhostTrack icon
├── admin-tools/                       # Administration & Licensing
│   ├── key_generator.py               # CLI tool for generating & verifying keys
│   ├── key_generator.html             # Web-based key generator & verifier portal
│   └── discord_bot.py                 # Discord Slash command bot (/gen, /verify, /trial)
├── .github/workflows/build-apk.yml    # Automated GitHub Actions CI APK build
├── deploy_to_github.bat               # One-click GitHub synchronization
├── start_preview.py                   # Local web server & browser previewer
└── SETUP_GUIDE.md                     # Complete setup and execution instructions
```

---

## 👑 Credits & Licensing

Engineered and Designed with passion by **Princeyy**.
Protected by Princeyy CryptoVault & HWID licensing.
All usage forensics are processed strictly on-device without external telemetry.
