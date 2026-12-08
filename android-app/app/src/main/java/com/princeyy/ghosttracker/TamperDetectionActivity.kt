package com.princeyy.ghosttracker

import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.princeyy.ghosttracker.databinding.ActivityTamperDetectionBinding
import com.princeyy.ghosttracker.forensics.TamperDetector
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.launch
import java.io.File

/**
 * Tamper & Forensic Integrity Screen
 * Analyzes:
 *   - ADB Status & History
 *   - KernelSU, APatch, Magisk, SuperSU & Root Binaries
 *   - OEM Unlocking & Verified Bootloader Status
 *   - SELinux Mode (Enforcing vs Permissive)
 *   - Dangerous Props (test-keys, ro.debuggable, ro.secure)
 *   - Usage Log Wipe Gaps & Factory Reset Signals
 *
 * Developed by Princeyy
 */
class TamperDetectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTamperDetectionBinding
    private var lastReport: TamperDetector.TamperReport? = null

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTamperDetectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnExportTamperReport.setOnClickListener { exportReport() }

        runAnalysis()
    }

    private fun runAnalysis() {
        binding.progressBarTamper.isVisible = true
        binding.tvVerdictTitle.text = "Scanning Device…"
        binding.tvVerdictSubtitle.text = "Checking Bootloader, OEM Unlock, KernelSU, ADB, and SELinux status…"

        lifecycleScope.launch {
            try {
                val report = TamperDetector.runFullAnalysis(this@TamperDetectionActivity)
                lastReport = report
                binding.progressBarTamper.isVisible = false
                renderReport(report)
            } catch (e: Throwable) {
                binding.progressBarTamper.isVisible = false
<<<<<<< HEAD
                binding.tvVerdictEmoji.text = "⚠️"
                binding.tvVerdictTitle.text = "Scan could not finish"
                binding.tvVerdictSubtitle.text = "Something went wrong (${e.message ?: e.javaClass.simpleName}). Pull back and try again."
=======
                binding.tvVerdictEmoji.text = "❌"
                binding.tvVerdictTitle.text = "Scan Failed"
                binding.tvVerdictTitle.setTextColor(ContextCompat.getColor(this@TamperDetectionActivity, R.color.ghost_red))
                binding.tvVerdictSubtitle.text = "Could not complete integrity check: ${e.message ?: "Unknown error"}"
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
            }
        }
    }

    private fun renderReport(report: TamperDetector.TamperReport) {
        // 1. Verdict Card
        when (report.verdict) {
            TamperDetector.Verdict.CLEAN -> {
                binding.tvVerdictEmoji.text = "✅"
                binding.tvVerdictTitle.text = "Device Looks CLEAN"
                binding.tvVerdictTitle.setTextColor(ContextCompat.getColor(this, R.color.active_green))
                binding.tvVerdictSubtitle.text = "No OEM tampering, KernelSU, or log deletions detected."
                binding.progressRisk.setIndicatorColor(Color.parseColor("#10B981"))
            }
            TamperDetector.Verdict.MEDIUM_RISK -> {
                binding.tvVerdictEmoji.text = "⚠️"
                binding.tvVerdictTitle.text = "MEDIUM RISK Detected"
                binding.tvVerdictTitle.setTextColor(Color.parseColor("#F59E0B"))
                binding.tvVerdictSubtitle.text = "Some security indicators found (ADB enabled, OEM unlock allowed, or usage gap)."
                binding.progressRisk.setIndicatorColor(Color.parseColor("#F59E0B"))
            }
            TamperDetector.Verdict.HIGH_RISK -> {
                binding.tvVerdictEmoji.text = "🚨"
                binding.tvVerdictTitle.text = "HIGH RISK — Tampered!"
                binding.tvVerdictTitle.setTextColor(ContextCompat.getColor(this, R.color.ghost_red))
                binding.tvVerdictSubtitle.text = "Strong evidence of Bootloader unlock, Root/KernelSU, Permissive SELinux, or log wipe!"
                binding.progressRisk.setIndicatorColor(Color.parseColor("#EF4444"))
            }
        }

        binding.progressRisk.progress = report.riskScore
        binding.tvRiskScore.text = "${report.riskScore} / 100"

        // 2. System Checks Row 1 & 2
        setCheckCard(binding.tvAdbStatus, report.adbEnabled, "🔴 ACTIVE", "🟢 Disabled")
        setCheckCard(binding.tvDevStatus, report.developerOptionsOn, "🔴 ENABLED", "🟢 OFF")

        val isRooted = report.rootResult.isRooted
        setCheckCard(
            binding.tvRootStatus,
            isRooted,
            "🔴 ROOTED (${report.rootResult.signals.size} signals)",
            "🟢 Clean (No Root)"
        )

        setCheckCard(
            binding.tvLogGapStatus,
            report.logGapResult.suspicious,
            "⚠️ ${report.logGapResult.gapDays}d Gap",
            "🟢 Normal"
        )

        if (report.logGapResult.suspicious) {
            binding.tvLogGapExplain.text = "⚠️ ${report.logGapResult.description}"
            binding.tvLogGapExplain.setTextColor(ContextCompat.getColor(this, R.color.ghost_red_light))
        } else {
            binding.tvLogGapExplain.text = "ℹ️ ${report.logGapResult.description}"
            binding.tvLogGapExplain.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
        binding.tvLogGapExplain.isVisible = report.logGapResult.description.isNotBlank()

        // 3. Bootloader / OEM Unlock Check
        val bl = report.bootloaderResult
        setCheckCard(binding.tvBootloaderStatus, bl.isUnlocked, "🔴 UNLOCKED 🚨", "🟢 Locked ✅")
        if (bl.isUnlocked || bl.details.isNotEmpty()) {
            binding.layoutBootloaderSignals.removeAllViews()
            val header = TextView(this).apply {
                text = "🔓 Bootloader & OEM Unlock Analysis:"
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(
                    ContextCompat.getColor(
                        this@TamperDetectionActivity,
                        if (bl.isUnlocked) R.color.ghost_red_light else R.color.active_green
                    )
                )
            }
            binding.layoutBootloaderSignals.addView(header)

            bl.details.forEach { detail ->
                val tv = TextView(this).apply {
                    text = "• $detail"
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(this@TamperDetectionActivity, R.color.text_secondary))
<<<<<<< HEAD
                    setPadding(0, dp(2), 0, 0)
=======
                    setPadding(0, 4.dp(), 0, 0)
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                }
                binding.layoutBootloaderSignals.addView(tv)
            }
            binding.layoutBootloaderSignals.isVisible = true
        } else {
            binding.layoutBootloaderSignals.isVisible = false
        }

        // 4. SELinux & Dangerous Props
        binding.tvSelinuxStatus.text = report.selinuxStatus
        if (report.selinuxStatus.contains("PERMISSIVE", ignoreCase = true) ||
            report.selinuxStatus.contains("DISABLED", ignoreCase = true)
        ) {
            binding.tvSelinuxStatus.setTextColor(ContextCompat.getColor(this, R.color.ghost_red))
        } else {
            binding.tvSelinuxStatus.setTextColor(ContextCompat.getColor(this, R.color.active_green))
        }

        if (report.dangerousProps.isNotEmpty() || report.rootResult.signals.isNotEmpty()) {
            binding.layoutDangerousProps.removeAllViews()
            val header = TextView(this).apply {
                text = "⚠️ Modified Environment & Root Signals:"
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.parseColor("#F59E0B"))
            }
            binding.layoutDangerousProps.addView(header)

            (report.rootResult.signals + report.dangerousProps).forEach { signal ->
                val tv = TextView(this).apply {
                    text = "• $signal"
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(this@TamperDetectionActivity, R.color.text_secondary))
<<<<<<< HEAD
                    setPadding(0, dp(2), 0, 0)
=======
                    setPadding(0, 4.dp(), 0, 0)
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                }
                binding.layoutDangerousProps.addView(tv)
            }
            binding.layoutDangerousProps.isVisible = true
        } else {
            binding.layoutDangerousProps.isVisible = false
        }

        // 5. Factory Reset Check
        val fr = report.factoryResetResult
        setCheckCard(
            binding.tvFactoryResetStatus,
            fr.detected,
            "🔴 DETECTED (${fr.confidence}%)",
            "🟢 Not Detected"
        )
        if (fr.detected || fr.signals.isNotEmpty()) {
            binding.tvFactoryResetSummary.text = fr.summary
            binding.tvFactoryResetSummary.isVisible = true

            binding.layoutFactoryResetSignals.removeAllViews()
            fr.signals.forEach { signal ->
                val tv = TextView(this).apply {
                    text = signal
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(this@TamperDetectionActivity, R.color.text_secondary))
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
<<<<<<< HEAD
                    lp.topMargin = dp(4)
=======
                    lp.topMargin = 6.dp()
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                    layoutParams = lp
                }
                binding.layoutFactoryResetSignals.addView(tv)
            }
            binding.layoutFactoryResetSignals.isVisible = true
        }

        // 6. Suspicious Installed Apps (all paddings & margins properly in dp)
        val container = binding.layoutSuspiciousApps
        container.removeAllViews()

        if (report.suspiciousApps.isEmpty()) {
            binding.tvNoSuspiciousApps.isVisible = true
        } else {
            binding.tvNoSuspiciousApps.isVisible = false
            for (app in report.suspiciousApps) {
                val tv1 = TextView(this).apply {
                    text = "${app.appLabel}  •  ${app.installedSince}"
                    setTextColor(ContextCompat.getColor(this@TamperDetectionActivity, R.color.ghost_red_light))
                    textSize = 13f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }

                val tv2 = TextView(this).apply {
                    text = "${app.packageName}\n${app.reason}"
                    setTextColor(ContextCompat.getColor(this@TamperDetectionActivity, R.color.text_secondary))
                    textSize = 11f
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
<<<<<<< HEAD
                    lp.topMargin = dp(2)
=======
                    lp.topMargin = 4.dp()
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                    layoutParams = lp
                }

                val wrapper = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.bg_card_ghost)
<<<<<<< HEAD
                    setPadding(dp(14), dp(10), dp(14), dp(10))
=======
                    setPadding(14.dp(), 12.dp(), 14.dp(), 12.dp())
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
<<<<<<< HEAD
                    lp.bottomMargin = dp(8)
=======
                    lp.bottomMargin = 8.dp()
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                    layoutParams = lp
                    addView(tv1)
                    addView(tv2)
                }
                container.addView(wrapper)
            }
        }
    }

    private fun setCheckCard(tv: TextView, isBad: Boolean, badText: String, goodText: String) {
        tv.text = if (isBad) badText else goodText
        tv.setTextColor(
            if (isBad) ContextCompat.getColor(this, R.color.ghost_red)
            else ContextCompat.getColor(this, R.color.active_green)
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun exportReport() {
        val r = lastReport
        if (r == null) {
            android.widget.Toast.makeText(this, "Wait for the scan to finish first.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val sb = StringBuilder()
        sb.appendLine("═══════════════════════════════════════════")
        sb.appendLine("    GHOSTTRACK TAMPER DETECTION REPORT     ")
        sb.appendLine("         👑 Generated by Princeyy          ")
        sb.appendLine("═══════════════════════════════════════════")
        sb.appendLine("Export Time : ${FormatUtils.formatIsoDateTime(System.currentTimeMillis())}")
        sb.appendLine("Device      : ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (Android ${android.os.Build.VERSION.RELEASE})")
        sb.appendLine()

        if (r != null) {
            sb.appendLine("── VERDICT ──────────────────────────────")
            sb.appendLine("Risk Score       : ${r.riskScore} / 100")
            sb.appendLine("Verdict          : ${r.verdict.name}")
            sb.appendLine()

            sb.appendLine("── BOOTLOADER & OEM INTEGRITY ──────────")
            sb.appendLine("Bootloader Status: ${r.bootloaderResult.summary}")
            r.bootloaderResult.details.forEach { sb.appendLine("  • $it") }
            sb.appendLine()

            sb.appendLine("── ROOT & ENVIRONMENT CHECKS ────────────")
            sb.appendLine("Root Access      : ${if (r.rootResult.isRooted) "ROOTED 🚨" else "Clean (Not Rooted) ✅"}")
            r.rootResult.signals.forEach { sb.appendLine("  • $it") }
            sb.appendLine("SELinux Mode     : ${r.selinuxStatus}")
            if (r.dangerousProps.isNotEmpty()) {
                sb.appendLine("Dangerous Props:")
                r.dangerousProps.forEach { sb.appendLine("  • $it") }
            }
            sb.appendLine()

            sb.appendLine("── SYSTEM SERVICES & ADB ────────────────")
            sb.appendLine("ADB Enabled      : ${if (r.adbEnabled) "YES ⚠️" else "No ✅"}")
            sb.appendLine("Dev Options      : ${if (r.developerOptionsOn) "ENABLED ⚠️" else "Off ✅"}")
            sb.appendLine("Usage Log Gap    : ${if (r.logGapResult.suspicious) "SUSPICIOUS (${r.logGapResult.gapDays}d) ⚠️" else "Normal ✅"}")
            sb.appendLine("  → ${r.logGapResult.description}")
            sb.appendLine()

            sb.appendLine("── FACTORY RESET DETECTION ──────────────")
            sb.appendLine("Detected   : ${if (r.factoryResetResult.detected) "YES 🔴" else "No 🟢"}")
            sb.appendLine("Confidence : ${r.factoryResetResult.confidence}%")
            sb.appendLine("Summary    : ${r.factoryResetResult.summary}")
            if (r.factoryResetResult.signals.isNotEmpty()) {
                sb.appendLine("Signals:")
                r.factoryResetResult.signals.forEach { sb.appendLine("  • $it") }
            }
            sb.appendLine()

            sb.appendLine("── SUSPICIOUS APPS (${r.suspiciousApps.size} found) ─────")
            if (r.suspiciousApps.isEmpty()) {
                sb.appendLine("None detected ✅")
            } else {
                r.suspiciousApps.forEach { app ->
                    sb.appendLine("• ${app.appLabel} [${app.packageName}]")
                    sb.appendLine("  Installed: ${app.installedSince}")
                    sb.appendLine("  Reason   : ${app.reason}")
                }
            }
            sb.appendLine()
        }

        sb.appendLine("═══════════════════════════════════════════")
        sb.appendLine("       👑 Made by Princeyy — GhostTrack   ")
        sb.appendLine("═══════════════════════════════════════════")

        try {
            val exportDir = File(cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, "ghosttrack_tamper_report.txt")
            outFile.writeText(sb.toString(), Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("TamperReport", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, "Export Tamper Report"))
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
