package com.princeyy.ghosttracker.license

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.princeyy.ghosttracker.BuildConfig
import com.princeyy.ghosttracker.model.AppUsageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Sends the license-request and (optional) audit messages to Princeyy's Discord webhook.
 *
 * - The webhook URL is NOT in the source code. It is injected at build time from the
 *   DISCORD_WEBHOOK_URL environment variable / local.properties (see app/build.gradle.kts).
 *   If it is blank, every send simply returns false and the UI falls back gracefully.
 * - Nothing here runs automatically. Every call is triggered by a button the user pressed
 *   (and the audit upload is behind a confirmation dialog that lists what is sent).
 *
 * Developed by Princeyy
 */
object DiscordNotifier {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val FIELD_LIMIT = 1000 // Discord embed field values max out at 1024 chars

    val webhookUrl: String get() = BuildConfig.DISCORD_WEBHOOK_URL
    val inviteUrl: String get() = BuildConfig.DISCORD_INVITE_URL

    val isConfigured: Boolean get() = webhookUrl.startsWith("https://")

    private fun clip(text: String): String =
        if (text.length <= FIELD_LIMIT) text else text.take(FIELD_LIMIT - 1) + "…"

    private fun field(name: String, value: String, inline: Boolean): JSONObject =
        JSONObject()
            .put("name", name)
            .put("value", clip(value).ifBlank { "-" })
            .put("inline", inline)

    private fun post(payload: JSONObject): Boolean {
        if (!isConfigured) return false
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(webhookUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "GhostTrack-App")
                doOutput = true
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Sends an access approval request. Triggered only by the "Send access request" button.
     * Contains: Discord name typed by the user, device model and the device HWID.
     */
    suspend fun sendDiscordWebhookRequest(
        hwid: String,
        discordTag: String,
        requestedPlan: String
    ): Boolean = withContext(Dispatchers.IO) {
        val embed = JSONObject()
            .put("title", "👑 New GhostTrack License Request")
            .put("description", "A user is requesting an approval key.")
            .put("color", 0x8B5CF6)
            .put(
                "fields",
                JSONArray()
                    .put(field("👤 Discord User", discordTag.ifBlank { "Not specified" }, true))
                    .put(field("⏳ Requested Limit", requestedPlan, true))
                    .put(field("📱 Device Model", "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})", false))
                    .put(field("🔑 Hardware HWID", "```$hwid```", false))
            )
            .put("footer", JSONObject().put("text", "GhostTrack Forensics • Made by Princeyy"))

        post(
            JSONObject()
                .put("username", "GhostTrack Access Gate")
                .put("embeds", JSONArray().put(embed))
        )
    }

    /**
     * Sends a scan summary. Triggered only after the user confirms the "Send audit" dialog.
     */
    suspend fun sendScanAuditReport(
        hwid: String,
        ghostCount: Int,
        ghostTimeFormatted: String,
        installedCount: Int,
        timeWindowDays: Int,
        sideloadedApps: List<AppUsageInfo> = emptyList(),
        topGhosts: List<AppUsageInfo> = emptyList(),
        shellApp: AppUsageInfo? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val scopeText = if (timeWindowDays <= 0) "All history" else "Last $timeWindowDays days"

        val fields = JSONArray()
            .put(field("📱 Device Model", "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})", true))
            .put(field("⏳ Scan Scope", scopeText, true))
            .put(field("🔑 HWID", "`$hwid`", false))
            .put(field("👻 Ghost Apps", "**$ghostCount** uninstalled ($ghostTimeFormatted)", true))
            .put(field("📦 Unknown / Sideloaded", "${sideloadedApps.size} apps", true))
            .put(field("📱 Installed", "$installedCount apps", true))

        if (shellApp != null) {
            fields.put(
                field(
                    "⚡ Shell / ADB Activity Logged",
                    "Foreground time: ${shellApp.totalForegroundTimeMs / 1000}s\nAttribution: ${shellApp.shellTriggerCorrelation ?: "not identified"}",
                    false
                )
            )
        }

        if (topGhosts.isNotEmpty()) {
            val text = buildString {
                topGhosts.take(6).forEachIndexed { i, app ->
                    appendLine("${i + 1}. **${app.appName}** (`${app.packageName}`) • ${app.installerSourceLabel}")
                }
            }
            fields.put(field("🕵️ Top Detected Ghost Apps", text, false))
        }

        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val embed = JSONObject()
            .put("title", "👑 GhostTrack Audit Summary")
            .put("description", "The user chose to send this scan summary.")
            .put("color", if (ghostCount > 0 || shellApp != null) 0xEF4444 else 0x10B981)
            .put("fields", fields)
            .put("footer", JSONObject().put("text", "GhostTrack Forensic System • Crafted by Princeyy"))
            .put("timestamp", timestamp)

        post(
            JSONObject()
                .put("username", "GhostTrack Forensics")
                .put("embeds", JSONArray().put(embed))
        )
    }

    /**
     * Opens the Discord invite (if one was configured at build time).
     * @return true if something was opened.
     */
    fun openDiscord(context: Context): Boolean {
        val link = inviteUrl
        if (!link.startsWith("https://")) return false
        return try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
