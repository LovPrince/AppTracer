package com.princeyy.ghosttracker

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.princeyy.ghosttracker.databinding.ActivityDeletedFilesBinding
import com.princeyy.ghosttracker.forensics.DeletedFilesScanner
import com.princeyy.ghosttracker.util.FormatUtils
import kotlinx.coroutines.launch

/**
 * 30-Day Deleted / Trashed Files Recovery Screen (Documents, APKs, ZIPs, Files Only — No Media).
 *
 * Developed by Princeyy
 */
class DeletedFilesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDeletedFilesBinding
    private var scanJob: kotlinx.coroutines.Job? = null

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private val legacyStoragePermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        scanDeletedFiles()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDeletedFilesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBackDeleted.setOnClickListener { finish() }
        binding.btnRescanDeleted.setOnClickListener { scanDeletedFiles() }
        binding.btnGrantMediaPerm.setOnClickListener { requestFileAccessPermission() }
    }

    override fun onResume() {
        super.onResume()
        scanDeletedFiles()
    }

    private fun requestFileAccessPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (e2: Exception) {
                    android.widget.Toast.makeText(this, "Open Settings → Apps → Special access → All files access", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        } else {
            legacyStoragePermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun scanDeletedFiles() {
        // Cancel any scan still running: onResume + permission callback + Rescan could overlap
        // and each one appended its own cards, producing duplicated results.
        scanJob?.cancel()
        val hasPerm = DeletedFilesScanner.hasRequiredFilePermission(this)
        binding.cardMediaPermWarning.isVisible = !hasPerm
        if (!hasPerm) {
            binding.tvDeletedStatus.text = "Waiting for All Files Access permission to inspect 30-day trashed files."
            binding.layoutDeletedResults.removeAllViews()
            binding.progressDeleted.isVisible = false
            return
        }

        binding.progressDeleted.isVisible = true
        binding.tvDeletedStatus.text = "Scanning last 30 days of trashed Documents, APKs, ZIPs & .Trash folders…"
        binding.layoutDeletedResults.removeAllViews()

        scanJob = lifecycleScope.launch {
            val summary = DeletedFilesScanner.scanLast30Days(this@DeletedFilesActivity)
            binding.progressDeleted.isVisible = false

            val locStr = if (summary.scannedLocations.isNotEmpty()) {
                summary.scannedLocations.joinToString(", ")
            } else {
                "Shared Storage"
            }

            binding.tvDeletedStatus.text = "Found ${summary.files.size} recoverable trashed files (last 30 days, media excluded) • $locStr"

            if (summary.files.isEmpty()) {
                val emptyTv = TextView(this@DeletedFilesActivity).apply {
                    text = "No recoverable trashed files (PDF, APK, ZIP, Docs, etc.) found in .Trash / MediaStore Trash within the last 30 days.\n\nNote: If Trash was permanently emptied, local recovery on encrypted flash storage is blocked by OS encryption — check Google Drive / cloud backups."
                    setTextColor(ContextCompat.getColor(this@DeletedFilesActivity, R.color.text_secondary))
                    textSize = 12f
<<<<<<< HEAD
                    setPadding(dp(14), dp(14), dp(14), dp(14))
=======
                    setPadding(16.dp(), 16.dp(), 16.dp(), 16.dp())
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
                    setBackgroundResource(R.drawable.bg_rounded_card)
                }
                binding.layoutDeletedResults.addView(emptyTv)
            } else {
                for (item in summary.files) {
                    binding.layoutDeletedResults.addView(buildFileCard(item))
                }
            }
        }
    }

    private fun buildFileCard(item: DeletedFilesScanner.RecoverableFile): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_rounded_card)
<<<<<<< HEAD
            setPadding(dp(14), dp(10), dp(14), dp(10))
=======
            setPadding(16.dp(), 12.dp(), 16.dp(), 12.dp())
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
<<<<<<< HEAD
            lp.bottomMargin = dp(10)
=======
            lp.bottomMargin = 10.dp()
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
            layoutParams = lp
        }

        val tvName = TextView(this).apply {
            text = item.displayName
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val expNote = if (item.expiresAtMs > 0L) {
            " • Auto-purge: ${FormatUtils.formatDateOnly(item.expiresAtMs)}"
        } else {
            ""
        }

        val tvMeta = TextView(this).apply {
            text = "${item.sourceType} • ${DeletedFilesScanner.formatSize(item.sizeBytes)}\nDeleted/Modified: ${FormatUtils.formatExactDateTime(item.timestampMs)}$expNote"
            setTextColor(ContextCompat.getColor(this@DeletedFilesActivity, R.color.text_secondary))
            textSize = 11f
<<<<<<< HEAD
            setPadding(0, dp(3), 0, dp(6))
=======
            setPadding(0, 6.dp(), 0, 10.dp())
>>>>>>> 3a36aef (feat: Complete overhaul - real-time uninstalled app receiver, multi-format export, forensic analytics dashboard, tamper engine 2.0 & keygen suite)
        }

        val btnRecover = Button(this).apply {
            text = "📥 Recover File to Downloads"
            isAllCaps = false
            textSize = 12f
            minHeight = 48.dp()
            setTextColor(Color.WHITE)
            setBackgroundColor(ContextCompat.getColor(this@DeletedFilesActivity, R.color.primary))
            gravity = Gravity.CENTER
            setOnClickListener {
                isEnabled = false
                text = "Recovering…"
                lifecycleScope.launch {
                    val savedPath = DeletedFilesScanner.recoverCopyToDownloads(this@DeletedFilesActivity, item)
                    if (savedPath != null) {
                        text = "✅ Saved to $savedPath"
                        setBackgroundColor(ContextCompat.getColor(this@DeletedFilesActivity, R.color.active_green))
                        Toast.makeText(this@DeletedFilesActivity, "Recovered to $savedPath", Toast.LENGTH_LONG).show()
                    } else {
                        isEnabled = true
                        text = "❌ Could not read file"
                        Toast.makeText(this@DeletedFilesActivity, "Recovery failed or file expired", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        card.addView(tvName)
        card.addView(tvMeta)
        card.addView(btnRecover)
        return card
    }
}
