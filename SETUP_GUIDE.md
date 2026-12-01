# 👑 GhostTrack - Setup & Forensic Guide
### Engineered by Princeyy

---

## 📱 How to Run on an Android Device

### Option A: Open in Android Studio (Recommended)
1. Launch **Android Studio**.
2. Click **Open** and select the folder:
   `c:\Users\HP\OneDrive\Desktop\Princeyy-App-Ghost-Tracker\android-app`
3. Wait for Gradle sync to complete.
4. Connect your Android phone via USB (with USB Debugging enabled) or start an Android Emulator.
5. Click **Run (Shift + F10)** to install and launch GhostTrack on your device.

---

## 🔑 Step 1 on Phone: Unlock VIP License
GhostTrack is secured with Princeyy's Cryptographic HWID Lock:
1. On first launch, the app displays your unique **Device HWID** (e.g. `PRINCEYY-8A12-99B4-E012`).
2. Tap **Copy HWID** and issue an approval key using:
   - The built-in **Web Dashboard Key Generator** (`start_preview.py`), OR
   - The CLI **Key Generator** (`python admin-tools/key_generator.py`), OR
   - The **Discord Bot** (`/gen` or `/trial`).
3. Paste the `GHOST-...` key into the app and tap **Activate VIP Access**.

---

## 🔬 Step 2 on Phone: Grant "Usage Access"
Android safeguards historical system usage statistics behind a special permission called **Usage Access** (`PACKAGE_USAGE_STATS`).

1. An alert banner will appear in the app:
   `⚠️ Usage Access Permission Required`
2. Tap **"Enable Usage Access"** (or open phone Settings ➔ Apps ➔ Special app access ➔ Usage Access).
3. Find **GhostTrack** in the list and toggle the switch to **Allow**.
4. Return to GhostTrack and pull down or tap **Scan History**.

---

## 💻 Option B: Immediate Web Dashboard Preview
To test the interactive UI, inspect simulated ghost data, test live ADB parsing, and generate license keys right on your PC:
1. Run:
   ```powershell
   python start_preview.py
   ```
2. The script will start a lightweight local server and open your browser automatically to:
   `http://localhost:8080/index.html`
3. Features available in the web dashboard:
   - **Forensic Apps Dashboard**: Explore whole uninstalled ghost apps, filter by Unknown / Sideloaded or installer origin (Play Store, Chrome, WhatsApp, Telegram), and sort by screen time.
   - **Category & Origin Analytics**: Visual progress meters showing time spent across sideloaded, shell, and verified apps.
   - **Multi-Format Exporter**: Export audit data to `.txt`, `.csv`, or `.json`.
   - **Tamper & Integrity Scanner**: Check for ADB, Shizuku, LADB, KernelSU, and root hooks.
   - **License Key Portal & Verifier**: Issue or decode any `GHOST-...` license key.
   - **Live ADB Importer**: Connect your phone, run `adb shell dumpsys usagestats`, paste the output, and instantly analyze real device usage!

---

## 🤖 Option C: Administration & Discord Bot

### Running the Python Key Generator:
```powershell
python admin-tools/key_generator.py
```
- Option 1: Generate single license keys bound to an HWID.
- Option 2: Verify / decode any existing key to check expiration and scan quota.
- Option 3: Generate batch keys for testers.

### Running the Discord License Bot:
```powershell
python admin-tools/discord_bot.py
```
- `/gen <hwid> <duration> <scans>`: Issue a custom license key with rich embed.
- `/verify <key>`: Cryptographically inspect any license key in Discord.
- `/trial <hwid>`: Issue an instant 24-hour trial key.

---

## 🚀 One-Click Deploy to GitHub
To push all code, latest fixes, and GitHub Actions CI workflow to GitHub:
```powershell
.\deploy_to_github.bat
```
This pushes to `https://github.com/LovPrince/GhostTrack.git` and automatically triggers GitHub Actions to compile the release Debug APK!
