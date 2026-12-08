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
import androidx.lifecycle.lifecycleScope
import com.princeyy.ghosttracker.databinding.ActivityFreefireTraceBinding
import com.princeyy.ghosttracker.forensics.FreeFireTraceEngine
import com.princeyy.ghosttracker.service.FreeFireTraceService
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Real-Time Background Runner Trace Screen for Free Fire India & Free Fire MAX.
 * Polls live every 2 seconds while open and can also attach the background
 * FreeFireTraceService to record concurrent runners while actively playing.
 *
 * Developed by Princeyy
 */
class FreeFireTraceActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFreefireTraceBinding
    private var pollJob: Job? = null
    private var lastSnapshot: FreeFireTraceEngine.TraceSnapshot? = null

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFreefireTraceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBackFfTrace.setOnClickListener { finish() }
        binding.btnToggleBgService.setOnClickListener { toggleBackgroundService() }
        binding.btnClearFfTrace.setOnClickListener {
            FreeFireTraceEngine.clearTraceLog(this)
            Toast.makeText(this, "Trace timeline cleared", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch { renderSnapshot(FreeFireTraceEngine.pollLiveTrace(this@FreeFireTraceActivity)) }
        }
        binding.btnExportFfTrace.setOnClickListener { exportTraceFile() }

        updateServiceButtonUi()
    }

    override fun onResume() {
        super.onResume()
        updateServiceButtonUi()
        startUiPolling()
    }

    override fun onPause() {
        pollJob?.cancel()
        super.onPause()
    }

    private fun startUiPolling() {
        pollJob?.cancel()
        pollJob = lifecycleScope.launch {
            while (isActive) {
                try {
                    val snap = FreeFireTraceEngine.pollLiveTrace(this@FreeFireTraceActivity)
                    lastSnapshot = snap
                    renderSnapshot(snap)
                    updateServiceButtonUi()
                } catch (_: Throwable) { }
                delay(2000L)
            }
        }
    }

    private fun toggleBackgroundService() {
        if (FreeFireTraceEngine.isServiceRunning) {
            FreeFireTraceService.stop(this)
            FreeFireTraceEngine.isServiceRunning = false
            Toast.makeText(this, "Stopped background trace service", Toast.LENGTH_SHORT).show()
        } else {
            FreeFireTraceService.start(this)
            FreeFireTraceEngine.isServiceRunning = true
            Toast.makeText(this, "Live trace active! Launch Free Fire India or MAX now.", Toast.LENGTH_LONG).show()
        }
        updateServiceButtonUi()
    }

    private fun updateServiceButtonUi() {
        if (FreeFireTraceEngine.isServiceRunning) {
            binding.btnToggleBgService.text = "⏹ Stop Background Monitor"
            binding.btnToggleBgService.setBackgroundColor(ContextCompat.getColor(this, R.color.ghost_red))
            binding.tvServiceStatusBadge.text = "● LIVE BG SERVICE ACTIVE"
            binding.tvServiceStatusBadge.setTextColor(Color.parseColor("#10B981"))
        } else {
            binding.btnToggleBgService.text = "▶ Start Background Monitor"
            binding.btnToggleBgService.setBackgroundColor(ContextCompat.getColor(this, R.color.primary))
            binding.tvServiceStatusBadge.text = "● LIVE UI POLLING (2s)"
            binding.tvServiceStatusBadge.setTextColor(Color.parseColor("#38BDF8"))
        }
    }

    private fun renderSnapshot(snap: FreeFireTraceEngine.TraceSnapshot) {
        binding.tvLastTickTime.text = FormatUtils.formatExactDateTime(snap.capturedAtMs)

        // 1. Target Free Fire Apps
        binding.layoutFfTargetsContainer.removeAllViews()
        for (target in snap.targets) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(
                    if (target.state == FreeFireTraceEngine.TargetState.UNINSTALLED) R.drawable.bg_card_ghost
                    else R.drawable.bg_rounded_card
                )
                setPadding(14.dp(), 12.dp(), 14.dp(), 12.dp())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 8.dp()
                layoutParams = lp
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val tvTitle = TextView(this).apply {
                text = "${target.displayName} (${target.packageName})"
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvBadge = TextView(this).apply {
                text = target.state.badge
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(
                    when (target.state) {
                        FreeFireTraceEngine.TargetState.FOREGROUND_ACTIVE -> Color.parseColor("#10B981")
                        FreeFireTraceEngine.TargetState.BACKGROUND_RUNNING -> Color.parseColor("#38BDF8")
                        FreeFireTraceEngine.TargetState.UNINSTALLED -> Color.parseColor("#EF4444")
                        FreeFireTraceEngine.TargetState.IDLE -> Color.parseColor("#9CA3AF")
                    }
                )
            }
            topRow.addView(tvTitle)
            topRow.addView(tvBadge)

            val tvDetail = TextView(this).apply {
                text = target.detail
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@FreeFireTraceActivity, R.color.text_secondary))
                setPadding(0, 4.dp(), 0, 0)
            }

            card.addView(topRow)
            card.addView(tvDetail)
            binding.layoutFfTargetsContainer.addView(card)
        }

        // 2. Concurrent Background Runners
        binding.layoutConcurrentRunners.removeAllViews()
        if (snap.concurrentRunners.isEmpty()) {
            val tvEmpty = TextView(this).apply {
                text = "No active concurrent background services detected right now."
                setTextColor(ContextCompat.getColor(this@FreeFireTraceActivity, R.color.text_secondary))
                textSize = 12f
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(14.dp(), 12.dp(), 14.dp(), 12.dp())
            }
            binding.layoutConcurrentRunners.addView(tvEmpty)
        } else {
            for (runner in snap.concurrentRunners) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(if (runner.isSuspiciousTool) R.drawable.bg_card_ghost else R.drawable.bg_rounded_card)
                    setPadding(14.dp(), 10.dp(), 14.dp(), 10.dp())
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.bottomMargin = 6.dp()
                    layoutParams = lp
                }
                val tvName = TextView(this).apply {
                    text = (if (runner.isSuspiciousTool) "⚠️ " else "🔄 ") + "${runner.appName} (${runner.packageName})"
                    textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(if (runner.isSuspiciousTool) Color.parseColor("#FCA5A5") else Color.WHITE)
                }
                val tvReason = TextView(this).apply {
                    text = runner.reason
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(this@FreeFireTraceActivity, R.color.text_secondary))
                    setPadding(0, 3.dp(), 0, 0)
                }
                card.addView(tvName)
                card.addView(tvReason)
                binding.layoutConcurrentRunners.addView(card)
            }
        }

        // 3. Live Event Timeline
        binding.layoutFfTimeline.removeAllViews()
        if (snap.timeline.isEmpty()) {
            val tvEmpty = TextView(this).apply {
                text = "Waiting for Free Fire India / Free Fire MAX activity events…\nTap 'Start Background Monitor' and launch Free Fire to record live background runners."
                setTextColor(ContextCompat.getColor(this@FreeFireTraceActivity, R.color.text_secondary))
                textSize = 12f
                setBackgroundResource(R.drawable.bg_rounded_card)
                setPadding(14.dp(), 14.dp(), 14.dp(), 14.dp())
            }
            binding.layoutFfTimeline.addView(tvEmpty)
        } else {
            for (entry in snap.timeline.take(80)) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(if (entry.isAlert) R.drawable.bg_card_ghost else R.drawable.bg_rounded_card)
                    setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.bottomMargin = 6.dp()
                    layoutParams = lp
                }
                val tvLine = TextView(this).apply {
                    text = "${FormatUtils.formatExactDateTime(entry.timestampMs)} • [${entry.eventLabel}] ${entry.appName}"
                    textSize = 11f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(if (entry.isAlert) Color.parseColor("#FCA5A5") else Color.parseColor("#38BDF8"))
                }
                val tvSub = TextView(this).apply {
                    text = "${entry.packageName} — ${entry.detail}"
                    textSize = 10f
                    setTextColor(ContextCompat.getColor(this@FreeFireTraceActivity, R.color.text_secondary))
                    setPadding(0, 2.dp(), 0, 0)
                }
                card.addView(tvLine)
                card.addView(tvSub)
                binding.layoutFfTimeline.addView(card)
            }
        }
    }

    private fun exportTraceFile() {
        val snap = lastSnapshot ?: return
        val content = buildString {
            appendLine("═══ GhostTrack Free Fire BG Runner Trace ═══")
            appendLine("Captured: ${FormatUtils.formatIsoDateTime(snap.capturedAtMs)}")
            appendLine()
            appendLine("-- TARGET PACKAGES --")
            snap.targets.forEach { t ->
                appendLine("• ${t.displayName} (${t.packageName}): ${t.state.badge} — ${t.detail}")
            }
            appendLine()
            appendLine("-- CONCURRENT BG RUNNERS --")
            snap.concurrentRunners.forEach { r ->
                appendLine("• ${r.appName} (${r.packageName}): ${r.reason}")
            }
            appendLine()
            appendLine("-- TIMELINE EVENTS (${snap.timeline.size}) --")
            snap.timeline.forEach { e ->
                appendLine("${FormatUtils.formatIsoDateTime(e.timestampMs)} | ${e.eventLabel} | ${e.appName} (${e.packageName}) | ${e.detail}")
            }
        }

        try {
            val exportDir = File(cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "freefire_bg_trace_${System.currentTimeMillis()}.txt")
            file.writeText(content)
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("FreeFireTrace", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, "Export Free Fire BG Trace"))
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
