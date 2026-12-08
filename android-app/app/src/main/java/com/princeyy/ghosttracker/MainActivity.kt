package com.princeyy.ghosttracker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
<<<<<<< HEAD
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
=======
import android.view.View
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
<<<<<<< HEAD
=======
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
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
import com.princeyy.ghosttracker.ui.GhostTrackViewModel
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Main Forensic Dashboard Activity with HWID & Discord License Protection.
 * Features:
 *   - ViewModel-backed dataset retention (no wasted rescans on dialog/share/rotation)
 *   - Collapsible dashboard & chips with pinned header, tabs & search
 *   - Whole Uninstalled Apps & Granular Installer Origin Categorizer
 *   - Live & Recent Background Running Packages + Free Fire India / MAX Real-Time Trace
 *   - FileProvider-based TXT/CSV/JSON export (formula-safe CSV quoting)
 *
 * Developed and Designed by Princeyy
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: GhostTrackViewModel
    private lateinit var analyzer: UsageAnalyzer
    private lateinit var adapter: AppAdapter
    private lateinit var vm: ScanViewModel
    private var scanJob: Job? = null

    private var isRestoringChipState = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission granted or denied */ }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

<<<<<<< HEAD
        vm = ViewModelProvider(this)[ScanViewModel::class.java]
=======
        viewModel = ViewModelProvider(this)[GhostTrackViewModel::class.java]
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        analyzer = UsageAnalyzer(this)

        // Restore the previous result after rotation etc. instead of scanning (and paying) again
        currentDataset = vm.dataset
        currentTimeWindowDays = vm.timeWindowDays

        setupRecyclerView()
        setupTabs()
        setupTimeChips()
        setupOriginCategorizerChips()
        setupSearch()
        setupActions()
        setupLicenseGate()
        restoreUiSelectionsFromViewModel()
        requestNotificationPermissionIfNeeded()

        if (vm.loaded) {
            syncTimeChipSelection()
            adapter.setData(currentDataset)
            updateDashboard(currentDataset)
            updateOriginChipCounts()
            applyFilter()
        }
    }

    override fun onResume() {
        super.onResume()
        // NOTE: resuming must never start a scan by itself. The old code re-scanned (and used
        // up one license scan) every time you came back from a dialog, the share sheet,
        // another screen or another app.
        checkLicenseAndProceed()
    }

    private fun syncTimeChipSelection() {
        val id = when (currentTimeWindowDays) {
            30 -> R.id.chip30d
            7 -> R.id.chip7d
            1 -> R.id.chip24h
            else -> R.id.chipWholeHistory
        }
        binding.chipGroupTimeRange.check(id)
    }

    private fun hideKeyboard() {
        val view = currentFocus ?: return
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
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
            return
        }

        hideLicenseLockScreen()
        updateLicenseStatusBanner()

        val hasPermission = analyzer.hasUsagePermission()
        binding.cardPermissionWarning.isVisible = !hasPermission
        if (!hasPermission) {
            binding.progressBar.isVisible = false
            binding.swipeRefresh.isRefreshing = false
            return
        }

        // Reuse cached dataset across resume / dialog / share sheet / screen rotation
        val existing = viewModel.cachedDataset
        if (existing != null && viewModel.lastScannedWindowDays == viewModel.currentTimeWindowDays) {
            renderCachedDataset(existing)
        } else {
            performForensicScan()
        }
    }

    private fun setupLicenseGate() {
        val gateView = binding.viewLicenseGate.root

        // Ensure IME keyboard pushes ScrollView content cleanly instead of covering inputs/button
        ViewCompat.setOnApplyWindowInsetsListener(gateView) { v, insets ->
            val sysAndIme = insets.getInsets(
                WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.systemBars()
            )
            v.setPadding(v.paddingLeft, sysAndIme.top, v.paddingRight, sysAndIme.bottom)
            insets
        }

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
            Toast.makeText(this, "Device ID copied! Send it to Princeyy.", Toast.LENGTH_SHORT).show()
        }

        btnDiscord.setOnClickListener {
            val tag = etDiscord.text.toString().trim()
            btnDiscord.isEnabled = false
            lifecycleScope.launch {
                val sentWebhook = DiscordNotifier.sendDiscordWebhookRequest(hwid, tag, "Standard Access")
                btnDiscord.isEnabled = true
                when {
                    sentWebhook -> Toast.makeText(
                        this@MainActivity,
                        "Access request sent to Princeyy!",
                        Toast.LENGTH_LONG
                    ).show()
                    DiscordNotifier.openDiscord(this@MainActivity) -> Unit
                    else -> Toast.makeText(
                        this@MainActivity,
                        "Couldn't send the request. Copy your Device ID and send it to Princeyy directly.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        etKey.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                btnActivate.performClick()
                true
            } else false
        }

        btnActivate.setOnClickListener {
            val key = etKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(this, "Please enter your license key.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            hideKeyboard()
            when (val result = LicenseManager.activateKey(this, key)) {
                is LicenseManager.ActivationResult.Success -> {
                    Toast.makeText(this, "🎉 Activated! Welcome to GhostTrack VIP.", Toast.LENGTH_LONG).show()
                    hideLicenseLockScreen()
                    updateLicenseStatusBanner()
                    checkLicenseAndProceed()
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
        ViewCompat.requestApplyInsets(binding.viewLicenseGate.root)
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
            remainingUses == -1 -> "🔄 Unlimited"
            remainingUses <= 0 -> "⚠️ 0 Left"
            else -> "🔄 $remainingUses left"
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
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("👻 Uninstalled (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("❓ Unknown (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("🔄 Background (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("📱 Installed (0)"))
        binding.tabLayoutFilter.addTab(binding.tabLayoutFilter.newTab().setText("All (0)"))

        binding.tabLayoutFilter.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                viewModel.currentFilterMode = when (tab?.position) {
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
        binding.chipGroupTimeRange.setOnCheckedStateChangeListener { _, checkedIds ->
            if (isRestoringChipState || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val days = when (checkedIds.first()) {
                R.id.chipWholeHistory -> -1
                R.id.chip30d -> 30
                R.id.chip7d -> 7
                R.id.chip24h -> 1
                else -> -1
            }
            if (days != viewModel.currentTimeWindowDays) {
                viewModel.currentTimeWindowDays = days
                performForensicScan()
            }
        }
    }

    private fun setupOriginCategorizerChips() {
        binding.chipGroupOriginCategorizer.setOnCheckedStateChangeListener { _, checkedIds ->
            if (isRestoringChipState || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            viewModel.currentOriginFilter = when (checkedIds.first()) {
                R.id.chipOriginUnknown -> InstallerOrigin.UNKNOWN_ORIGIN
                R.id.chipOriginPlay -> InstallerOrigin.PLAY_STORE
                R.id.chipOriginChrome -> InstallerOrigin.CHROME_SIDELOAD
                R.id.chipOriginWhatsapp -> InstallerOrigin.WHATSAPP_SIDELOAD
                R.id.chipOriginTelegram -> InstallerOrigin.TELEGRAM_SIDELOAD
                R.id.chipOriginApk -> InstallerOrigin.PACKAGE_INSTALLER
                R.id.chipOriginOem -> InstallerOrigin.OEM_STORE
                R.id.chipOriginShell -> InstallerOrigin.SYSTEM_SHELL
                else -> null
            }
            applyFilter()
        }
    }

    private fun restoreUiSelectionsFromViewModel() {
        isRestoringChipState = true
        try {
            val timeChipId = when (viewModel.currentTimeWindowDays) {
                30 -> R.id.chip30d
                7 -> R.id.chip7d
                1 -> R.id.chip24h
                else -> R.id.chipWholeHistory
            }
            binding.chipGroupTimeRange.check(timeChipId)

<<<<<<< HEAD
    private fun setTimeWindow(days: Int) {
        // Tapping the range that is already shown must not cost another scan
        if (days == currentTimeWindowDays && vm.loaded) return
        val previous = currentTimeWindowDays
        currentTimeWindowDays = days
        if (!performForensicScan()) {
            // Scan was refused (license / permission / busy): put the chips back
            currentTimeWindowDays = previous
            syncTimeChipSelection()
=======
            val originChipId = when (viewModel.currentOriginFilter) {
                InstallerOrigin.UNKNOWN_ORIGIN -> R.id.chipOriginUnknown
                InstallerOrigin.PLAY_STORE -> R.id.chipOriginPlay
                InstallerOrigin.CHROME_SIDELOAD -> R.id.chipOriginChrome
                InstallerOrigin.WHATSAPP_SIDELOAD -> R.id.chipOriginWhatsapp
                InstallerOrigin.TELEGRAM_SIDELOAD -> R.id.chipOriginTelegram
                InstallerOrigin.PACKAGE_INSTALLER -> R.id.chipOriginApk
                InstallerOrigin.OEM_STORE -> R.id.chipOriginOem
                InstallerOrigin.SYSTEM_SHELL -> R.id.chipOriginShell
                null -> R.id.chipOriginAll
                InstallerOrigin.SYSTEM_PRELOAD -> R.id.chipOriginAll
            }
            binding.chipGroupOriginCategorizer.check(originChipId)

            val tabIndex = when (viewModel.currentFilterMode) {
                AppAdapter.FilterMode.UNINSTALLED_ONLY -> 0
                AppAdapter.FilterMode.UNKNOWN_OR_SIDELOADED -> 1
                AppAdapter.FilterMode.BACKGROUND_ACTIVE -> 2
                AppAdapter.FilterMode.INSTALLED_ONLY -> 3
                AppAdapter.FilterMode.ALL -> 4
            }
            binding.tabLayoutFilter.getTabAt(tabIndex)?.select()
            adapter.setSortOption(viewModel.currentSort)
            if (viewModel.currentQuery.isNotEmpty()) {
                binding.etSearch.setText(viewModel.currentQuery)
            }
        } finally {
            isRestoringChipState = false
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                viewModel.currentQuery = s?.toString() ?: ""
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        binding.etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                true
            } else false
        }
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
            confirmAndSyncToDiscord()
        }

        binding.cardShellDetection.setOnClickListener {
            val shellApp = viewModel.cachedDataset?.find { it.packageName == "com.android.shell" }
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

<<<<<<< HEAD
    private fun checkPermissionAndScan() {
        val hasPermission = analyzer.hasUsagePermission()
        binding.cardPermissionWarning.isVisible = !hasPermission
        if (!hasPermission) {
            binding.progressBar.isVisible = false
            binding.swipeRefresh.isRefreshing = false
        } else if (!vm.loaded) {
            // First scan only (or first scan after the permission was just granted)
            performForensicScan()
=======
        binding.btnOpenFreeFireTrace.setOnClickListener {
            startActivity(Intent(this, FreeFireTraceActivity::class.java))
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }
    }

    private fun openUsageAccessSettings() {
        try {
            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e2: Exception) {
                Toast.makeText(this, "Open Settings → Apps → Special access → Usage access", Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * @return true if a scan was actually started.
     */
    private fun performForensicScan(): Boolean {
        if (scanJob?.isActive == true) {
            // A scan is already running: don't start (and pay for) a second one
            binding.swipeRefresh.isRefreshing = false
            return false
        }

        if (!LicenseManager.isAccessAllowed(this)) {
            binding.swipeRefresh.isRefreshing = false
            showLicenseLockScreen()
            Toast.makeText(this, "🔒 Your license time or scan limit has expired! Contact Princeyy.", Toast.LENGTH_LONG).show()
            return false
        }

        if (!analyzer.hasUsagePermission()) {
            binding.swipeRefresh.isRefreshing = false
            binding.cardPermissionWarning.isVisible = true
<<<<<<< HEAD
            return false
=======
            binding.swipeRefresh.isRefreshing = false
            return
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }

        LicenseManager.recordUsage(this)
        updateLicenseStatusBanner()
        vm.loaded = true
        vm.timeWindowDays = currentTimeWindowDays

        binding.progressBar.isVisible = true
        val endTime = System.currentTimeMillis()
        val windowDays = viewModel.currentTimeWindowDays
        val startTime = if (windowDays <= 0) {
            0L
        } else {
            endTime - TimeUnit.DAYS.toMillis(windowDays.toLong())
        }

        scanJob = lifecycleScope.launch {
            try {
                val results = analyzer.analyzeAppUsage(startTime, endTime)
<<<<<<< HEAD
                currentDataset = results
                vm.dataset = results
                adapter.setData(results)

                updateDashboard(results)
                updateOriginChipCounts()
                applyFilter()
=======
                viewModel.cachedDataset = results
                viewModel.lastScannedWindowDays = windowDays

                renderCachedDataset(results)
                syncForensicsToDiscord(isManual = false)
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Scan error: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                binding.progressBar.isVisible = false
                binding.swipeRefresh.isRefreshing = false
            }
        }
        return true
    }

    private fun renderCachedDataset(results: List<AppUsageInfo>) {
        adapter.setData(results)
        updateDashboard(results)
        updateOriginChipCounts()
        applyFilter()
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

        binding.tabLayoutFilter.getTabAt(0)?.text = "👻 Uninstalled (${ghosts.size})"
        binding.tabLayoutFilter.getTabAt(1)?.text = "❓ Unknown (${unknownAndSideloaded.size})"
        binding.tabLayoutFilter.getTabAt(2)?.text = "🔄 Background (${background.size})"
        binding.tabLayoutFilter.getTabAt(3)?.text = "📱 Installed (${active.size})"
        binding.tabLayoutFilter.getTabAt(4)?.text = "All (${results.size})"

        val shellApp = results.find { it.packageName == "com.android.shell" }
        if (shellApp != null) {
            binding.cardShellDetection.isVisible = true
<<<<<<< HEAD
            binding.tvShellWarningTitle.text = "com.android.shell activity logged"
            binding.tvShellWarningSubtitle.text = shellApp.shellTriggerCorrelation
                ?: "Shell activity was recorded on this device. Tap for what that can mean."
=======
            binding.tvShellWarningTitle.text = "⚡ com.android.shell Activity Logged!"
            binding.tvShellWarningSubtitle.text = shellApp.shellTriggerCorrelation
                ?: "System shell execution activity was recorded"
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        } else {
            binding.cardShellDetection.isVisible = false
        }
    }

    private fun updateOriginChipCounts() {
        val dataset = viewModel.cachedDataset ?: emptyList()
        val baseList = when (viewModel.currentFilterMode) {
            AppAdapter.FilterMode.UNINSTALLED_ONLY -> dataset.filter { !it.isInstalled }
            AppAdapter.FilterMode.UNKNOWN_OR_SIDELOADED -> dataset.filter {
                it.installerOrigin.isSideloadedOrUnknown || it.category == AppCategory.SIDELOADED_APK
            }
            AppAdapter.FilterMode.BACKGROUND_ACTIVE -> dataset.filter { it.isCurrentlyRunningBackground }
            AppAdapter.FilterMode.INSTALLED_ONLY -> dataset.filter { it.isInstalled }
            AppAdapter.FilterMode.ALL -> dataset
        }

        fun countOrigin(origin: InstallerOrigin) = baseList.count { it.installerOrigin == origin }

        binding.chipOriginAll.text = "All origins (${baseList.size})"
        binding.chipOriginUnknown.text = "❓ Unknown (${countOrigin(InstallerOrigin.UNKNOWN_ORIGIN)})"
        binding.chipOriginPlay.text = "🛡️ Play Store (${countOrigin(InstallerOrigin.PLAY_STORE)})"
        binding.chipOriginChrome.text = "🌐 Browser (${countOrigin(InstallerOrigin.CHROME_SIDELOAD)})"
        binding.chipOriginWhatsapp.text = "💬 WhatsApp (${countOrigin(InstallerOrigin.WHATSAPP_SIDELOAD)})"
        binding.chipOriginTelegram.text = "✈️ Telegram (${countOrigin(InstallerOrigin.TELEGRAM_SIDELOAD)})"
        binding.chipOriginApk.text = "📦 APK installer (${countOrigin(InstallerOrigin.PACKAGE_INSTALLER)})"
        binding.chipOriginOem.text = "🏪 OEM store (${countOrigin(InstallerOrigin.OEM_STORE)})"
        binding.chipOriginShell.text = "⚡ Shell / ADB (${countOrigin(InstallerOrigin.SYSTEM_SHELL)})"
    }

    private fun applyFilter() {
        adapter.filter(viewModel.currentQuery, viewModel.currentFilterMode, viewModel.currentOriginFilter)
        val isEmpty = adapter.itemCount == 0
        binding.layoutEmpty.isVisible = isEmpty
        if (isEmpty) {
            binding.tvEmptyMessage.text = when {
                viewModel.currentOriginFilter != null ->
                    "No apps with origin '${viewModel.currentOriginFilter!!.displayName}' in this view."
                viewModel.currentFilterMode == AppAdapter.FilterMode.UNINSTALLED_ONLY ->
                    "No uninstalled ghost apps found in usage logs."
                viewModel.currentFilterMode == AppAdapter.FilterMode.UNKNOWN_OR_SIDELOADED ->
                    "No unknown source or sideloaded apps detected."
                viewModel.currentFilterMode == AppAdapter.FilterMode.BACKGROUND_ACTIVE ->
                    "No active background services or recent background apps detected."
                viewModel.currentFilterMode == AppAdapter.FilterMode.INSTALLED_ONLY ->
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

        val currentIdx = when (viewModel.currentSort) {
            AppAdapter.SortOption.DEFAULT -> 0
            AppAdapter.SortOption.SCREEN_TIME_DESC -> 1
            AppAdapter.SortOption.LAST_USED_DESC -> 2
            AppAdapter.SortOption.LAUNCHES_DESC -> 3
            AppAdapter.SortOption.NAME_ASC -> 4
        }

        AlertDialog.Builder(this)
            .setTitle("Sort Forensics By")
            .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                viewModel.currentSort = when (which) {
                    0 -> AppAdapter.SortOption.DEFAULT
                    1 -> AppAdapter.SortOption.SCREEN_TIME_DESC
                    2 -> AppAdapter.SortOption.LAST_USED_DESC
                    3 -> AppAdapter.SortOption.LAUNCHES_DESC
                    else -> AppAdapter.SortOption.NAME_ASC
                }
                adapter.setSortOption(viewModel.currentSort)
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
<<<<<<< HEAD
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
=======
        dialog.setOnShowListener {
            (view.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        }
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)

        val tvAppName = view.findViewById<TextView>(R.id.tvDetailAppName)
        val tvPackage = view.findViewById<TextView>(R.id.tvDetailPackage)
        val tvCategory = view.findViewById<TextView>(R.id.tvDetailCategory)
        val tvStatus = view.findViewById<TextView>(R.id.tvDetailStatus)
        val tvFgTime = view.findViewById<TextView>(R.id.tvDetailFgTime)
        val tvSessions = view.findViewById<TextView>(R.id.tvDetailSessions)
        val tvAvgSession = view.findViewById<TextView>(R.id.tvDetailAvgSession)
        val tvLastUsedLabel = view.findViewById<TextView>(R.id.tvDetailLastUsedLabel)
        val tvLastUsed = view.findViewById<TextView>(R.id.tvDetailLastUsed)
        val tvLastUsedLabel = view.findViewById<TextView>(R.id.tvDetailLastUsedLabel)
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
<<<<<<< HEAD
        try {
            tvCategory.setTextColor(android.graphics.Color.parseColor(item.category.colorHex))
        } catch (e: IllegalArgumentException) {
            tvCategory.setTextColor(getColor(R.color.text_secondary))
        }
=======
        tvCategory.setTextColor(Color.parseColor(item.category.colorHex))
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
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
<<<<<<< HEAD
            tvLastUsedLabel.text = "🗑️ Uninstalled (approx.)"
            tvLastUsed.text = FormatUtils.formatExactDateTime(item.uninstalledAtMs)
        } else {
            tvLastUsedLabel.text = "📅 Last used"
=======
            tvLastUsedLabel.text = "🗑️ Uninstalled"
            tvLastUsed.text = FormatUtils.formatExactDateTime(item.uninstalledAtMs)
        } else if (!item.isInstalled) {
            tvLastUsedLabel.text = "📅 Last Used (Before Uninstall)"
            tvLastUsed.text = FormatUtils.formatExactDateTime(item.lastTimeUsed)
        } else {
            tvLastUsedLabel.text = "📅 Last Used"
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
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
                ).also { it.setMargins(0, 4.dp(), 0, 4.dp()) }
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
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${item.packageName}")))
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${item.packageName}")))
                } catch (e2: Exception) {
                    Toast.makeText(this, "No app available to open the store page", Toast.LENGTH_SHORT).show()
                }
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
            appendLine("`com.android.shell` is Android's system shell execution identity (Linux UID 2000). It is a built-in OS identity, not a user-installed app.")
            appendLine()
<<<<<<< HEAD
            appendLine("🔍 WHY DID IT SHOW UP IN YOUR USAGE STATS?")
            appendLine("Android records activity for `com.android.shell` for several reasons, for example:")
            appendLine(" 1. A computer connected via USB ran 'adb shell' or 'adb install'.")
            appendLine(" 2. A wireless ADB app (LADB, PdaNet) or Wireless debugging was used.")
            appendLine(" 3. Shizuku or Dhizuku ran privileged APIs under shell UID 2000.")
            appendLine(" 4. A bug report, screenshot or screen recording was taken and shared.")
=======
            appendLine("🔍 WHY CAN IT APPEAR IN USAGE LOGS?")
            appendLine("Android may record activity for `com.android.shell` when:")
            appendLine(" 1. USB or Wireless ADB commands run (`adb shell` / `adb install`).")
            appendLine(" 2. On-device wireless shell apps (LADB, PdaNet) execute commands.")
            appendLine(" 3. Shizuku or Dhizuku runs privileged UID 2000 operations.")
            appendLine(" 4. OEM diagnostics, Android bug reports, or terminal scripts run.")
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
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
<<<<<<< HEAD
            appendLine("🛡️ WHAT THIS MEANS:")
            appendLine("This is an indicator, not proof. It shows the shell identity was active; on its own it does not say who used it or what was run. Check the attribution above and the Root & OEM check.")
=======
            appendLine("🛡️ FORENSIC SUMMARY:")
            appendLine("Review the correlation above and Root & OEM Check to verify whether ADB or privileged tools are active.")
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }

        AlertDialog.Builder(this)
            .setTitle("⚡ com.android.shell Forensic Analysis")
            .setMessage(message.replace("`", ""))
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

<<<<<<< HEAD
    private fun confirmAndSyncToDiscord() {
        if (!DiscordNotifier.isConfigured) {
            Toast.makeText(this, "Discord sync isn't set up in this build.", Toast.LENGTH_LONG).show()
            return
        }
        if (currentDataset.isEmpty()) {
            Toast.makeText(this, "Run a scan first.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Send audit summary?")
            .setMessage(
                "This sends the following to Princeyy's Discord:\n\n" +
                    "• Device ID and phone model\n" +
                    "• Counts of uninstalled / sideloaded / installed apps\n" +
                    "• Names and package IDs of up to 6 uninstalled apps\n" +
                    "• Shell activity summary (if any)\n\n" +
                    "Nothing is sent unless you tap Send."
            )
            .setPositiveButton("Send") { _, _ -> syncForensicsToDiscord() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun syncForensicsToDiscord() {
=======
    private fun syncForensicsToDiscord(isManual: Boolean) {
        val currentDataset = viewModel.cachedDataset ?: emptyList()
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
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
<<<<<<< HEAD
                installedCount = currentDataset.count { it.isInstalled },
                timeWindowDays = currentTimeWindowDays,
=======
                installedCount = currentDataset.filter { it.isInstalled }.size,
                timeWindowDays = viewModel.currentTimeWindowDays,
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                sideloadedApps = sideloaded,
                topGhosts = ghosts.take(6),
                shellApp = shellApp
            )

            Toast.makeText(
                this@MainActivity,
                if (sent) "✅ Audit summary sent." else "⚠️ Could not reach Discord. Check your connection.",
                Toast.LENGTH_LONG
            ).show()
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
        val days = viewModel.currentTimeWindowDays
        return if (days <= 0) "Whole Uninstalled Apps (Full History)" else "Last $days days"
    }

    private fun exportForensicReportText() {
        val currentDataset = viewModel.cachedDataset ?: emptyList()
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

<<<<<<< HEAD
        shareReportFile(report, "ghosttrack_report.txt", "text/plain", "Export Forensic Report (Text)")
    }

    /** Quote a CSV cell and neutralise spreadsheet formulas coming from app names. */
    private fun csvCell(value: String): String {
        var v = value.replace("\r", " ").replace("\n", " ")
        if (v.isNotEmpty() && v[0] in "=+-@\t") v = "'$v"
        return "\"" + v.replace("\"", "\"\"") + "\""
=======
        shareReportFile("ghosttrack_audit.txt", "text/plain", report, "Export Forensic Report (Text)")
    }

    private fun csvCell(raw: String): String {
        val noNewlines = raw.replace("\r", " ").replace("\n", " ")
        val formulaSafe = if (noNewlines.startsWith("=") ||
            noNewlines.startsWith("+") ||
            noNewlines.startsWith("-") ||
            noNewlines.startsWith("@") ||
            noNewlines.startsWith("\t")
        ) {
            "'$noNewlines"
        } else {
            noNewlines
        }
        val escaped = formulaSafe.replace("\"", "\"\"")
        return "\"$escaped\""
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
    }

    private fun exportForensicReportCsv() {
        val currentDataset = viewModel.cachedDataset ?: emptyList()
        val csv = buildString {
            appendLine("App Name,Package Name,Status,Origin Category,Installer Source,Background Running,Foreground Time,Foreground ms,Sessions,Last Used,First Seen,Uninstalled Date")
            currentDataset.forEach { app ->
                val status = if (app.isInstalled) "INSTALLED" else "UNINSTALLED GHOST"
                val uninstalledStr = if (app.uninstalledAtMs > 0) FormatUtils.formatExactDateTime(app.uninstalledAtMs) else ""
                appendLine(
                    listOf(
                        csvCell(app.appName),
                        csvCell(app.packageName),
                        csvCell(status),
                        csvCell(app.installerOrigin.displayName),
                        csvCell(app.installerSourceLabel),
<<<<<<< HEAD
                        app.isCurrentlyRunningBackground.toString(),
=======
                        csvCell(app.isCurrentlyRunningBackground.toString()),
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                        csvCell(FormatUtils.formatDuration(app.totalForegroundTimeMs)),
                        app.totalForegroundTimeMs.toString(),
                        app.sessionCount.toString(),
                        csvCell(FormatUtils.formatExactDateTime(app.lastTimeUsed)),
                        csvCell(FormatUtils.formatExactDateTime(app.firstTimeStamp)),
                        csvCell(uninstalledStr)
                    ).joinToString(",")
                )
            }
        }
<<<<<<< HEAD
        shareReportFile(csv, "ghosttrack_report.csv", "text/csv", "Export Forensic Report (CSV)")
=======
        shareReportFile("ghosttrack_audit.csv", "text/csv", csv, "Export Forensic Report (CSV)")
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
    }

    private fun exportForensicReportJson() {
        val currentDataset = viewModel.cachedDataset ?: emptyList()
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
            obj.put("backgroundDetail", app.backgroundDetail ?: JSONObject.NULL)
            obj.put("totalForegroundTimeMs", app.totalForegroundTimeMs)
            obj.put("sessionCount", app.sessionCount)
            obj.put("lastTimeUsed", FormatUtils.formatIsoDateTime(app.lastTimeUsed))
            obj.put("firstTimeStamp", FormatUtils.formatIsoDateTime(app.firstTimeStamp))
            if (app.uninstalledAtMs > 0) {
                obj.put("uninstalledAt", FormatUtils.formatIsoDateTime(app.uninstalledAtMs))
            }
            if (app.packageName == "com.android.shell") {
                obj.put("shellTriggerCorrelation", app.shellTriggerCorrelation ?: JSONObject.NULL)
            }
            array.put(obj)
        }
        root.put("apps", array)

<<<<<<< HEAD
        shareReportFile(root.toString(2), "ghosttrack_report.json", "application/json", "Export Forensic Report (JSON)")
    }

    /**
     * Shares a report as a file. Putting a big report into EXTRA_TEXT can crash with
     * TransactionTooLargeException once you have a few hundred apps.
     */
    private fun shareReportFile(content: String, fileName: String, mime: String, title: String) {
        try {
            val dir = File(cacheDir, "exports").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
            dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }

            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, title))
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
=======
        shareReportFile("ghosttrack_audit.json", "application/json", root.toString(2), "Export Forensic Report (JSON)")
    }

    private fun shareReportFile(fileName: String, mimeType: String, content: String, chooserTitle: String) {
        try {
            val exportDir = File(cacheDir, "exports").apply { mkdirs() }
            // Keep export cache tidy
            exportDir.listFiles()?.forEach { old -> old.delete() }
            val outFile = File(exportDir, fileName)
            outFile.writeText(content, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, chooserTitle))
        } catch (e: Exception) {
            Toast.makeText(this, "Export error: ${e.message}", Toast.LENGTH_LONG).show()
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }
    }

    private fun showAboutPrinceyyDialog() {
        AlertDialog.Builder(this)
            .setTitle("👑 GhostTrack Forensics")
<<<<<<< HEAD
            .setMessage("Developed and designed by Princeyy.\n\nProtected by HWID licensing.\nScans run on your device. Nothing is uploaded unless you tap a Discord button and confirm (license requests send your Device ID, phone model and Discord name).")
=======
            .setMessage("Developed and Designed by Princeyy.\n\nProtected by Princeyy CryptoVault & HWID licensing.\nAll forensics are computed locally on-device.")
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
            .setPositiveButton("Awesome", null)
            .show()
    }
}
