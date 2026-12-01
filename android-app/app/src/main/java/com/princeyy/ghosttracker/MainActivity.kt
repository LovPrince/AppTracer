package com.princeyy.ghosttracker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.tabs.TabLayout
import com.princeyy.ghosttracker.databinding.ActivityMainBinding
import com.princeyy.ghosttracker.engine.UsageAnalyzer
import com.princeyy.ghosttracker.license.DiscordNotifier
import com.princeyy.ghosttracker.license.LicenseManager
import com.princeyy.ghosttracker.model.AppCategory
import com.princeyy.ghosttracker.model.AppUsageInfo
import com.princeyy.ghosttracker.model.InstallerOrigin
import com.princeyy.ghosttracker.ui.AppAdapter
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Main Forensic Dashboard Activity with HWID & Discord License Protection.
 * Features:
 *   - Whole Uninstalled (Ghost) App Detection across all UsageStats intervals
 *   - Granular Installer Origin Categorizer (Play Store, Chrome, WhatsApp, Telegram, APK, Unknown)
 *   - Unknown Apps filter covering BOTH installed AND deleted/uninstalled unknown apps
 *   - Live & Recent Background Running Packages via UsageEvents & ForegroundService telemetry
 *   - com.android.shell Deep Trigger Forensic Attribution
 *   - Deep Tamper, Root, SELinux, OEM Unlock & 30-Day Deleted Files Scanner
 *
 * Developed and Designed by Princeyy
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var analyzer: UsageAnalyzer
    private lateinit var adapter: AppAdapter

    private var currentFilterMode = AppAdapter.FilterMode.UNINSTALLED_ONLY
    private var currentOriginFilter: InstallerOrigin? = null
    private var currentQuery = ""
    // -1 = Whole Uninstalled / Full Device History (default!)
    private var currentTimeWindowDays = -1
    private var currentDataset = listOf<AppUsageInfo>()
    private var currentSort = AppAdapter.SortOption.DEFAULT

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission granted or denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        analyzer = UsageAnalyzer(this)

        setupRecyclerView()
        setupTabs()
        setupTimeChips()
        setupOriginCategorizerChips()
        setupSearch()
        setupActions()
        setupLicenseGate()
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        checkLicenseAndProceed()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun checkLicenseAndProceed() {
        val isLicensed = LicenseManager.isAccessAllowed(this)
        if (!isLicensed) {
            showLicenseLockScreen()
        } else {
            hideLicenseLockScreen()
            updateLicenseStatusBanner()
            checkPermissionAndScan()
        }
    }

    private fun setupLicenseGate() {
        val gateView = binding.viewLicenseGate.root
        val tvHwid = gateView.findViewById<TextView>(R.id.tvDeviceHwid)
        val btnCopy = gateView.findViewById<Button>(R.id.btnCopyHwid)
        val etDiscord = gateView.findViewById<EditText>(R.id.etDiscordTag)
        val btnDiscord = gateView.findViewById<Button>(R.id.btnRequestDiscord)
        val etKey = gateView.findViewById<EditText>(R.id.etLicenseKey)
        val btnActivate = gateView.findViewById<Button>(R.id.btnActivateKey)

        val hwid = LicenseManager.getDeviceHwid(this)
        tvHwid.text = hwid

        btnCopy.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Device HWID", hwid))
            Toast.makeText(this, "Device HWID copied! Send it to Princeyy.", Toast.LENGTH_SHORT).show()
        }

        btnDiscord.setOnClickListener {
            val tag = etDiscord.text.toString().trim()
            lifecycleScope.launch {
                val sentWebhook = DiscordNotifier.sendDiscordWebhookRequest(hwid, tag, "Standard Access")
                if (!sentWebhook) {
                    DiscordNotifier.openDiscord(this@MainActivity)
                } else {
                    Toast.makeText(this@MainActivity, "Access request dispatched to Princeyy on Discord!", Toast.LENGTH_LONG).show()
                }
            }
        }

        btnActivate.setOnClickListener {
            val key = etKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, "Please enter your license key.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            when (val result = LicenseManager.activateKey(this, key)) {
                is LicenseManager.ActivationResult.Success -> {
                    Toast.makeText(this, "🎉 Activated! Welcome to GhostTrack VIP.", Toast.LENGTH_LONG).show()
                    hideLicenseLockScreen()
                    updateLicenseStatusBanner()
                    checkPermissionAndScan()
                }
                is LicenseManager.ActivationResult.Error -> {
                    Toast.makeText(this, "❌ ${result.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showLicenseLockScreen() {
        binding.viewLicenseGate.root.isVisible = true
        binding.layoutLicenseStatus.isVisible = false
        binding.fabScan.isVisible = false
    }

    private fun hideLicenseLockScreen() {
        binding.viewLicenseGate.root.isVisible = false
        binding.layoutLicenseStatus.isVisible = true
        binding.fabScan.isVisible = true
    }

    private fun updateLicenseStatusBanner() {
        val remainingMs = LicenseManager.getRemainingTimeMs(this)
        val remainingUses = LicenseManager.getRemainingUses(this)

        val timeStr = when {
            remainingMs == -1L -> "👑 VIP Lifetime"
            remainingMs <= 0 -> "⚠️ Expired"
            else -> {
                val days = TimeUnit.MILLISECONDS.toDays(remainingMs)
                val hours = TimeUnit.MILLISECONDS.toHours(remainingMs) % 24
                if (days > 0) "⏳ ${days}d ${hours}h left" else "⏳ ${hours}h left"
            }
        }

        val usesStr = when {
            remainingUses == -1 -> "🔄 Unlimited Scans"
            remainingUses <= 0 -> "⚠️ 0 Scans Left"
            else -> "🔄 $remainingUses scans left"
        }

        binding.tvLicenseStatusText.text = timeStr
        binding.tvLicenseUsesText.text = usesStr
    }

    private fun setupRecyclerView() {
        adapter = AppAdapter(this) { item ->
            showAppDetailDialog(item)
        }
        binding.rvApps.layoutManager = LinearLayoutManager(this)
        binding.rvApps.adapter = adapter
    }

    private fun setupTabs() {
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("👻 Whole Uninstalled (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("❓ Unknown / Sideload (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("🔄 Background (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("📱 Installed (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("All Apps (0)"))

        binding.tabLayoutFilter.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                currentFilterMode = when (tab?.position) {
                    0 -> AppAdapter.FilterMode.UNINSTALLED_ONLY
                    1 -> AppAdapter.FilterMode.UNKNOWN_OR_SIDELOADED
                    2 -> AppAdapter.FilterMode.BACKGROUND_ACTIVE
                    3 -> AppAdapter.FilterMode.INSTALLED_ONLY
                    else -> AppAdapter.FilterMode.ALL
                }
                updateOriginChipCounts()
                applyFilter()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupTimeChips() {
        binding.chipWholeHistory.setOnClickListener { setTimeWindow(-1) }
        binding.chip30d.setOnClickListener { setTimeWindow(30) }
        binding.chip7d.setOnClickListener { setTimeWindow(7) }
        binding.chip24h.setOnClickListener { setTimeWindow(1) }
    }

    private fun setupOriginCategorizerChips() {
        binding.chipOriginAll.setOnClickListener { setOriginFilter(null) }
        binding.chipOriginUnknown.setOnClickListener { setOriginFilter(InstallerOrigin.UNKNOWN_ORIGIN) }
        binding.chipOriginPlay.setOnClickListener { setOriginFilter(InstallerOrigin.PLAY_STORE) }
        binding.chipOriginChrome.setOnClickListener { setOriginFilter(InstallerOrigin.CHROME_SIDELOAD) }
        binding.chipOriginWhatsapp.setOnClickListener { setOriginFilter(InstallerOrigin.WHATSAPP_SIDELOAD) }
        binding.chipOriginTelegram.setOnClickListener { setOriginFilter(InstallerOrigin.TELEGRAM_SIDELOAD) }
        binding.chipOriginApk.setOnClickListener { setOriginFilter(InstallerOrigin.PACKAGE_INSTALLER) }
        binding.chipOriginOem.setOnClickListener { setOriginFilter(InstallerOrigin.OEM_STORE) }
        binding.chipOriginShell.setOnClickListener { setOriginFilter(InstallerOrigin.SYSTEM_SHELL) }
    }

    private fun setOriginFilter(origin: InstallerOrigin?) {
        currentOriginFilter = origin
        applyFilter()
    }

    private fun setTimeWindow(days: Int) {
        currentTimeWindowDays = days
        performForensicScan()
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString() ?: ""
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupActions() {
        binding.swipeRefresh.setOnRefreshListener {
            performForensicScan()
        }

        binding.fabScan.setOnClickListener {
            performForensicScan()
        }

        binding.btnGrantPermission.setOnClickListener {
            openUsageAccessSettings()
        }

        binding.btnSortOptions.setOnClickListener {
            showSortOptionsDialog()
        }

        binding.btnExportReport.setOnClickListener {
            showExportOptionsDialog()
        }

        binding.btnSyncDiscord.setOnClickListener {
            syncForensicsToDiscord(isManual = true)
        }

        binding.cardShellDetection.setOnClickListener {
            val shellApp = currentDataset.find { it.packageName == "com.android.shell" }
            showShellForensicsDialog(shellApp)
        }

        binding.layoutPrinceyyBadge.setOnClickListener {
            showAboutPrinceyyDialog()
        }

        binding.btnOpenTamperDetection.setOnClickListener {
            startActivity(Intent(this, TamperDetectionActivity::class.java))
        }

        binding.btnOpenDeletedFiles.setOnClickListener {
            startActivity(Intent(this, DeletedFilesActivity::class.java))
        }
    }

    private fun checkPermissionAndScan() {
        val hasPermission = analyzer.hasUsagePermission()
        binding.cardPermissionWarning.isVisible = !hasPermission
        if (hasPermission) {
            performForensicScan()
        } else {
            binding.progressBar.isVisible = false
            binding.swipeRefresh.isRefreshing = false
        }
    }

    private fun openUsageAccessSettings() {
        try {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
    }

    private fun performForensicScan() {
        if (!LicenseManager.isAccessAllowed(this)) {
            showLicenseLockScreen()
            Toast.makeText(this, "🔒 Your license time or scan limit has expired! Contact Princeyy.", Toast.LENGTH_LONG).show()
            return
        }

        if (!analyzer.hasUsagePermission()) {
            binding.cardPermissionWarning.isVisible = true
            return
        }

        LicenseManager.recordUsage(this)
        updateLicenseStatusBanner()

        binding.progressBar.isVisible = true
        val endTime = System.currentTimeMillis()
        val startTime = if (currentTimeWindowDays <= 0) {
            0L // Whole Uninstalled / Full History
        } else {
            endTime - TimeUnit.DAYS.toMillis(currentTimeWindowDays.toLong())
        }

        lifecycleScope.launch {
            try {
                val results = analyzer.analyzeAppUsage(startTime, endTime)
                currentDataset = results
                adapter.setData(results)

                updateDashboard(results)
                updateOriginChipCounts()
                applyFilter()

                // Auto Discord Webhook Audit Sync
                syncForensicsToDiscord(isManual = false)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Scan error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.progressBar.isVisible = false
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun updateDashboard(results: List<AppUsageInfo>) {
        val ghosts = results.filter { !it.isInstalled }
        val active = results.filter { it.isInstalled }
        val unknownAndSideloaded = results.filter {
            it.installerOrigin.isSideloadedOrUnknown || it.category == AppCategory.SIDELOADED_APK
        }
        val background = results.filter { it.isCurrentlyRunningBackground }

        val ghostFgTotal = ghosts.sumOf { it.totalForegroundTimeMs }
        val activeFgTotal = active.sumOf { it.totalForegroundTimeMs }

        binding.tvGhostCount.text = ghosts.size.toString()
        binding.tvGhostTime.text = "${FormatUtils.formatDuration(ghostFgTotal)} screen time"

        binding.tvInstalledCount.text = active.size.toString()
        binding.tvActiveTime.text = "${FormatUtils.formatDuration(activeFgTotal)} screen time"

        binding.tabLayoutFilter.getTabAt(0)?.text = "👻 Whole Uninstalled (${ghosts.size})"
        binding.tabLayoutFilter.getTabAt(1)?.text = "❓ Unknown / Sideload (${unknownAndSideloaded.size})"
        binding.tabLayoutFilter.getTabAt(2)?.text = "🔄 Background (${background.size})"
        binding.tabLayoutFilter.getTabAt(3)?.text = "📱 Installed (${active.size})"
        binding.tabLayoutFilter.getTabAt(4)?.text = "All (${results.size})"

        // Check if com.android.shell was logged
        val shellApp = results.find { it.packageName == "com.android.shell" }
        if (shellApp != null) {
            binding.cardShellDetection.isVisible = true
            binding.tvShellWarningTitle.text = "⚡ com.android.shell (ADB) Activity Logged!"
            binding.tvShellWarningSubtitle.text = shellApp.shellTriggerCorrelation
                ?: "Privileged shell commands executed via USB or wireless terminal"
        } else {
            binding.cardShellDetection.isVisible = false
        }
    }

    private fun updateOriginChipCounts() {
        val baseList = when (currentFilterMode) {
            AppAdapter.FilterMode.UNINSTALLED_ONLY -> currentDataset.filter { !it.isInstalled }
            AppAdapter.FilterMode.UNKNOWN_OR_SIDELOADED -> currentDataset.filter {
                it.installerOrigin.isSideloadedOrUnknown || it.category == AppCategory.SIDELOADED_APK
            }
            AppAdapter.FilterMode.BACKGROUND_ACTIVE -> currentDataset.filter { it.isCurrentlyRunningBackground }
            AppAdapter.FilterMode.INSTALLED_ONLY -> currentDataset.filter { it.isInstalled }
            AppAdapter.FilterMode.ALL -> currentDataset
        }

        fun countOrigin(origin: InstallerOrigin) = baseList.count { it.installerOrigin == origin }

        binding.chipOriginAll.text = "All Origins (${baseList.size})"
        binding.chipOriginUnknown.text = "❓ Unknown / Deleted (${countOrigin(InstallerOrigin.UNKNOWN_ORIGIN)})"
        binding.chipOriginPlay.text = "🛡️ Play Store (${countOrigin(InstallerOrigin.PLAY_STORE)})"
        binding.chipOriginChrome.text = "🌐 Chrome Side (${countOrigin(InstallerOrigin.CHROME_SIDELOAD)})"
        binding.chipOriginWhatsapp.text = "💬 WhatsApp Side (${countOrigin(InstallerOrigin.WHATSAPP_SIDELOAD)})"
        binding.chipOriginTelegram.text = "✈️ Telegram Side (${countOrigin(InstallerOrigin.TELEGRAM_SIDELOAD)})"
        binding.chipOriginApk.text = "📦 APK Installer (${countOrigin(InstallerOrigin.PACKAGE_INSTALLER)})"
        binding.chipOriginOem.text = "🏪 OEM Store (${countOrigin(InstallerOrigin.OEM_STORE)})"
        binding.chipOriginShell.text = "⚡ Shell / ADB (${countOrigin(InstallerOrigin.SYSTEM_SHELL)})"
    }

    private fun applyFilter() {
        adapter.filter(currentQuery, currentFilterMode, currentOriginFilter)
        val isEmpty = adapter.itemCount == 0
        binding.layoutEmpty.isVisible = isEmpty
        if (isEmpty) {
            binding.tvEmptyMessage.text = when {
                currentOriginFilter != null ->
                    "No apps with origin '${currentOriginFilter!!.displayName}' in this view."
                currentFilterMode == AppAdapter.FilterMode.UNINSTALLED_ONLY ->
                    "No uninstalled ghost apps found in usage logs."
                currentFilterMode == AppAdapter.FilterMode.UNKNOWN_OR_SIDELOADED ->
                    "No unknown source or sideloaded apps detected."
                currentFilterMode == AppAdapter.FilterMode.BACKGROUND_ACTIVE ->
                    "No active background services or recent background apps detected."
                currentFilterMode == AppAdapter.FilterMode.INSTALLED_ONLY ->
                    "No active installed apps found."
                else -> "No apps match your search."
            }
        }
    }

    private fun showSortOptionsDialog() {
        val options = arrayOf(
            "👻 Default (Ghosts & Shell Priority)",
            "⏱️ Screen Time (Highest First)",
            "📅 Last Used (Most Recent First)",
            "🔄 Total Launches (Most First)",
            "🔤 App Name (A - Z)"
        )

        val currentIdx = when (currentSort) {
            AppAdapter.SortOption.DEFAULT -> 0
            AppAdapter.SortOption.SCREEN_TIME_DESC -> 1
            AppAdapter.SortOption.LAST_USED_DESC -> 2
            AppAdapter.SortOption.LAUNCHES_DESC -> 3
            AppAdapter.SortOption.NAME_ASC -> 4
        }

        AlertDialog.Builder(this)
            .setTitle("Sort Forensics By")
            .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                currentSort = when (which) {
                    0 -> AppAdapter.SortOption.DEFAULT
                    1 -> AppAdapter.SortOption.SCREEN_TIME_DESC
                    2 -> AppAdapter.SortOption.LAST_USED_DESC
                    3 -> AppAdapter.SortOption.LAUNCHES_DESC
                    else -> AppAdapter.SortOption.NAME_ASC
                }
                adapter.setSortOption(currentSort)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAppDetailDialog(item: AppUsageInfo) {
        if (item.packageName == "com.android.shell") {
            showShellForensicsDialog(item)
            return
        }

        val dialog = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_app_detail, null)
        dialog.setContentView(view)

        val tvAppName = view.findViewById<TextView>(R.id.tvDetailAppName)
        val tvPackage = view.findViewById<TextView>(R.id.tvDetailPackage)
        val tvCategory = view.findViewById<TextView>(R.id.tvDetailCategory)
        val tvStatus = view.findViewById<TextView>(R.id.tvDetailStatus)
        val tvFgTime = view.findViewById<TextView>(R.id.tvDetailFgTime)
        val tvSessions = view.findViewById<TextView>(R.id.tvDetailSessions)
        val tvAvgSession = view.findViewById<TextView>(R.id.tvDetailAvgSession)
        val tvLastUsed = view.findViewById<TextView>(R.id.tvDetailLastUsed)
        val tvFirstUsed = view.findViewById<TextView>(R.id.tvDetailFirstUsed)
        val btnPlayStore = view.findViewById<Button>(R.id.btnOpenPlayStore)
        val btnCopy = view.findViewById<Button>(R.id.btnCopySummary)
        val layoutTimeline = view.findViewById<android.widget.LinearLayout>(R.id.layoutTimelineContainer)
        val tvTimelineFallback = view.findViewById<TextView>(R.id.tvTimelineFallback)

        tvAppName.text = item.appName
        tvPackage.text = item.packageName

        val bgNote = if (item.isCurrentlyRunningBackground && !item.backgroundDetail.isNullOrBlank()) {
            "\n🔄 ${item.backgroundDetail}"
        } else ""
        tvCategory.text = "${item.installerOrigin.chipLabel} • ${item.installerSourceLabel}$bgNote"
        tvCategory.setTextColor(android.graphics.Color.parseColor(item.category.colorHex))
        tvCategory.isVisible = true

        if (item.isInstalled) {
            val bgTag = if (item.isCurrentlyRunningBackground) " (RUNNING IN BG)" else ""
            tvStatus.text = "INSTALLED$bgTag"
            tvStatus.setBackgroundResource(R.drawable.bg_badge_installed)
            tvStatus.setTextColor(getColor(R.color.active_green))
        } else {
            val statusText = if (item.uninstalledAtMs > 0) {
                "👻 UNINSTALLED (${FormatUtils.formatRelativeTime(item.uninstalledAtMs)})"
            } else {
                "👻 UNINSTALLED GHOST"
            }
            tvStatus.text = statusText
            tvStatus.setBackgroundResource(R.drawable.bg_badge_uninstalled)
            tvStatus.setTextColor(getColor(R.color.ghost_red_light))
        }

        tvFgTime.text = FormatUtils.formatDuration(item.totalForegroundTimeMs)
        tvSessions.text = "${item.sessionCount} launches"
        tvAvgSession.text = FormatUtils.formatDuration(item.avgSessionDurationMs)

        if (!item.isInstalled && item.uninstalledAtMs > 0) {
            tvLastUsed.text = "🗑️ Uninstalled: ${FormatUtils.formatExactDateTime(item.uninstalledAtMs)}"
        } else {
            tvLastUsed.text = FormatUtils.formatExactDateTime(item.lastTimeUsed)
        }
        tvFirstUsed.text = FormatUtils.formatExactDateTime(item.firstTimeStamp)

        if (item.sessions.isNotEmpty()) {
            tvTimelineFallback.isVisible = false
            item.sessions.take(10).forEach { session ->
                val sessionView = TextView(this)
                sessionView.layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).also { it.setMargins(0, 4, 0, 4) }
                sessionView.textSize = 12f
                sessionView.setTextColor(getColor(R.color.text_secondary))
                val start = FormatUtils.formatExactDateTime(session.startTimeMs)
                val dur = FormatUtils.formatDuration(session.durationMs)
                sessionView.text = "🕒 $start  ⏱ $dur"
                layoutTimeline.addView(sessionView)
            }
            if (item.sessions.size > 10) {
                val moreView = TextView(this)
                moreView.textSize = 11f
                moreView.setTextColor(getColor(R.color.text_muted))
                moreView.text = "+ ${item.sessions.size - 10} more sessions…"
                layoutTimeline.addView(moreView)
            }
        } else {
            tvTimelineFallback.isVisible = true
        }

        btnPlayStore.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${item.packageName}"))
                startActivity(intent)
            } catch (e: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${item.packageName}")))
            }
        }

        btnCopy.setOnClickListener {
            val summary = buildString {
                appendLine("═══ GhostTrack Forensics Report ═══")
                appendLine("App Name: ${item.appName}")
                appendLine("Package: ${item.packageName}")
                appendLine("Origin Category: ${item.installerOrigin.displayName}")
                appendLine("Installer Source: ${item.installerSourceLabel}")
                appendLine("Background Status: ${if (item.isCurrentlyRunningBackground) item.backgroundDetail ?: "RUNNING" else "STOPPED"}")
                appendLine("Status: ${if (item.isInstalled) "INSTALLED" else "UNINSTALLED (GHOST)"}")
                if (!item.isInstalled && item.uninstalledAtMs > 0) {
                    appendLine("Uninstalled Timestamp: ${FormatUtils.formatExactDateTime(item.uninstalledAtMs)}")
                }
                appendLine("Total Foreground Time: ${FormatUtils.formatDuration(item.totalForegroundTimeMs)}")
                appendLine("Total Sessions: ${item.sessionCount}")
                appendLine("Avg Session: ${FormatUtils.formatDuration(item.avgSessionDurationMs)}")
                appendLine("Last Used: ${FormatUtils.formatExactDateTime(item.lastTimeUsed)}")
                appendLine("First Seen: ${FormatUtils.formatExactDateTime(item.firstTimeStamp)}")
                appendLine("Generated by GhostTrack • Made by Princeyy")
            }
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("App Forensics", summary))
            Toast.makeText(this, "Copied forensics report to clipboard!", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
    }

    private fun showShellForensicsDialog(shellApp: AppUsageInfo?) {
        val message = buildString {
            appendLine("⚡ WHAT IS com.android.shell?")
            appendLine("`com.android.shell` is Android's privileged command-line execution service (running under Linux UID 2000). It is NOT a normal user app.")
            appendLine()
            appendLine("🔍 WHY DID IT SHOW UP IN YOUR USAGE STATS?")
            appendLine("Android records activity for `com.android.shell` whenever:")
            appendLine(" 1. A computer connected via USB ran 'adb shell' or 'adb install'.")
            appendLine(" 2. A wireless ADB app (LADB, PdaNet) executed privileged commands without a PC.")
            appendLine(" 3. Shizuku or Dhizuku ran privileged background APIs under shell UID 2000.")
            appendLine(" 4. A terminal emulator (Termux) or automated script invoked shell.")
            appendLine()
            if (shellApp != null) {
                appendLine("📊 RECORDED SHELL METRICS:")
                appendLine(" • Total Foreground Time : ${FormatUtils.formatDuration(shellApp.totalForegroundTimeMs)}")
                appendLine(" • Execution Sessions    : ${shellApp.sessionCount} times")
                appendLine(" • Last Triggered Time   : ${FormatUtils.formatExactDateTime(shellApp.lastTimeUsed)}")
                appendLine(" • First Logged Time     : ${FormatUtils.formatExactDateTime(shellApp.firstTimeStamp)}")
                if (!shellApp.shellTriggerCorrelation.isNullOrBlank()) {
                    appendLine()
                    appendLine("🎯 TRIGGER ATTRIBUTION CORRELATION:")
                    appendLine(" ${shellApp.shellTriggerCorrelation}")
                }
            }
            appendLine()
            appendLine("🛡️ FORENSIC VERDICT:")
            appendLine("Elevated ADB / terminal commands or Shizuku privileged operations were executed on this device.")
        }

        AlertDialog.Builder(this)
            .setTitle("⚡ com.android.shell Forensic Analysis")
            .setMessage(message)
            .setPositiveButton("Copy Analysis") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("ShellForensics", message))
                Toast.makeText(this, "Copied Shell Forensics!", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Open Root & OEM Check") { _, _ ->
                startActivity(Intent(this, TamperDetectionActivity::class.java))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun syncForensicsToDiscord(isManual: Boolean) {
        lifecycleScope.launch {
            val hwid = LicenseManager.getDeviceHwid(this@MainActivity)
            val ghosts = currentDataset.filter { !it.isInstalled }
            val sideloaded = currentDataset.filter { it.installerOrigin.isSideloadedOrUnknown }
            val shellApp = currentDataset.find { it.packageName == "com.android.shell" }
            val ghostFgTotal = ghosts.sumOf { it.totalForegroundTimeMs }

            val sent = DiscordNotifier.sendScanAuditReport(
                hwid = hwid,
                ghostCount = ghosts.size,
                ghostTimeFormatted = FormatUtils.formatDuration(ghostFgTotal),
                installedCount = currentDataset.filter { it.isInstalled }.size,
                timeWindowDays = currentTimeWindowDays,
                sideloadedApps = sideloaded,
                topGhosts = ghosts.take(6),
                shellApp = shellApp
            )

            if (isManual) {
                if (sent) {
                    Toast.makeText(this@MainActivity, "✅ Forensics audit sent to Princeyy's Discord!", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@MainActivity, "⚠️ Could not reach Discord webhook. Check connection.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showExportOptionsDialog() {
        val options = arrayOf(
            "📄 Formatted Forensic Audit (.txt)",
            "📊 Spreadsheet Forensic Data (.csv)",
            "💻 Raw Forensic Data (.json)"
        )

        AlertDialog.Builder(this)
            .setTitle("Export Forensic Report")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> exportForensicReportText()
                    1 -> exportForensicReportCsv()
                    2 -> exportForensicReportJson()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun getWindowDescription(): String {
        return if (currentTimeWindowDays <= 0) "Whole Uninstalled Apps (Full History)" else "Last $currentTimeWindowDays days"
    }

    private fun exportForensicReportText() {
        val ghosts = currentDataset.filter { !it.isInstalled }
        val installed = currentDataset.filter { it.isInstalled }
        val report = buildString {
            appendLine("═══════════════════════════════════════════")
            appendLine("      GHOSTTRACK FORENSIC USAGE AUDIT      ")
            appendLine("           Crafted by Princeyy             ")
            appendLine("═══════════════════════════════════════════")
            appendLine("Scan Timestamp: ${FormatUtils.formatIsoDateTime(System.currentTimeMillis())}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
            appendLine("Scan Scope: ${getWindowDescription()}")
            appendLine("Total Uninstalled (Ghost) Apps: ${ghosts.size}")
            appendLine("Total Installed Apps Monitored: ${installed.size}")
            appendLine("───────────────────────────────────────────")
            appendLine("ALL APPLICATIONS & FORENSIC ATTRIBUTION:")
            appendLine("───────────────────────────────────────────")
            currentDataset.forEachIndexed { index, app ->
                val status = if (app.isInstalled) "INSTALLED" else "UNINSTALLED GHOST"
                val bg = if (app.isCurrentlyRunningBackground) " [BG: ${app.backgroundDetail ?: "RUNNING"}]" else ""
                appendLine("${index + 1}. ${app.appName} (${app.packageName})")
                appendLine("   • Status: $status$bg")
                appendLine("   • Origin Category: ${app.installerOrigin.displayName}")
                appendLine("   • Installer Source: ${app.installerSourceLabel}")
                if (app.uninstalledAtMs > 0) {
                    appendLine("   • Uninstalled: ${FormatUtils.formatExactDateTime(app.uninstalledAtMs)}")
                }
                appendLine("   • Foreground Time: ${FormatUtils.formatDuration(app.totalForegroundTimeMs)}")
                appendLine("   • Total Sessions: ${app.sessionCount}")
                appendLine("   • Last Used: ${FormatUtils.formatExactDateTime(app.lastTimeUsed)}")
                appendLine("   • First Seen: ${FormatUtils.formatExactDateTime(app.firstTimeStamp)}")
                if (app.packageName == "com.android.shell" && !app.shellTriggerCorrelation.isNullOrBlank()) {
                    appendLine("   • Shell Attribution: ${app.shellTriggerCorrelation}")
                }
                appendLine("")
            }
            appendLine("═══════════════════════════════════════════")
            appendLine("End of Forensic Audit • Made by Princeyy")
        }

        shareTextContent(report, "Export Forensic Report (Text)")
    }

    private fun exportForensicReportCsv() {
        val csv = buildString {
            appendLine("App Name,Package Name,Status,Origin Category,Installer Source,Background Running,Foreground Time,Foreground ms,Sessions,Last Used,First Seen,Uninstalled Date")
            currentDataset.forEach { app ->
                val status = if (app.isInstalled) "INSTALLED" else "UNINSTALLED GHOST"
                val uninstalledStr = if (app.uninstalledAtMs > 0) FormatUtils.formatExactDateTime(app.uninstalledAtMs) else ""
                val cleanAppName = app.appName.replace(",", " ")
                val cleanInstaller = app.installerSourceLabel.replace(",", " ")
                appendLine("\"$cleanAppName\",\"${app.packageName}\",\"$status\",\"${app.installerOrigin.displayName}\",\"$cleanInstaller\",${app.isCurrentlyRunningBackground},\"${FormatUtils.formatDuration(app.totalForegroundTimeMs)}\",${app.totalForegroundTimeMs},${app.sessionCount},\"${FormatUtils.formatExactDateTime(app.lastTimeUsed)}\",\"${FormatUtils.formatExactDateTime(app.firstTimeStamp)}\",\"$uninstalledStr\"")
            }
        }
        shareTextContent(csv, "Export Forensic Report (CSV)")
    }

    private fun exportForensicReportJson() {
        val root = JSONObject()
        root.put("tool", "GhostTrack Forensics")
        root.put("author", "Princeyy")
        root.put("scope", getWindowDescription())
        root.put("timestamp", FormatUtils.formatIsoDateTime(System.currentTimeMillis()))
        root.put("device", "${Build.MANUFACTURER} ${Build.MODEL}")

        val array = JSONArray()
        currentDataset.forEach { app ->
            val obj = JSONObject()
            obj.put("appName", app.appName)
            obj.put("packageName", app.packageName)
            obj.put("isInstalled", app.isInstalled)
            obj.put("installerOrigin", app.installerOrigin.name)
            obj.put("installerSource", app.installerSourceLabel)
            obj.put("isCurrentlyRunningBackground", app.isCurrentlyRunningBackground)
            obj.put("backgroundDetail", app.backgroundDetail)
            obj.put("totalForegroundTimeMs", app.totalForegroundTimeMs)
            obj.put("sessionCount", app.sessionCount)
            obj.put("lastTimeUsed", FormatUtils.formatIsoDateTime(app.lastTimeUsed))
            obj.put("firstTimeStamp", FormatUtils.formatIsoDateTime(app.firstTimeStamp))
            if (app.uninstalledAtMs > 0) {
                obj.put("uninstalledAt", FormatUtils.formatIsoDateTime(app.uninstalledAtMs))
            }
            if (app.packageName == "com.android.shell") {
                obj.put("shellTriggerCorrelation", app.shellTriggerCorrelation)
            }
            array.put(obj)
        }
        root.put("apps", array)

        shareTextContent(root.toString(2), "Export Forensic Report (JSON)")
    }

    private fun shareTextContent(text: String, title: String) {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(sendIntent, title))
    }

    private fun showAboutPrinceyyDialog() {
        AlertDialog.Builder(this)
            .setTitle("👑 GhostTrack Forensics")
            .setMessage("Developed and Designed by Princeyy.\n\nProtected by Princeyy CryptoVault & HWID licensing.\nAll forensics are computed completely locally on-device without any data leakage.")
            .setPositiveButton("Awesome", null)
            .show()
    }
}
