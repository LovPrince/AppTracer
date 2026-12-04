package com.princeyy.ghosttracker.ui

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.princeyy.ghosttracker.R
import com.princeyy.ghosttracker.model.AppCategory
import com.princeyy.ghosttracker.model.AppUsageInfo
import com.princeyy.ghosttracker.model.InstallerOrigin
import com.princeyy.ghosttracker.util.FormatUtils

/**
 * RecyclerView Adapter displaying Whole Uninstalled Apps, Unknown/Sideloaded APKs
 * (including BOTH installed and deleted unknown apps), Installer Origin categorizer,
 * and active Background Running Packages.
 *
 * Designed and engineered by Princeyy.
 */
class AppAdapter(
    private val context: Context,
    private val onItemClick: (AppUsageInfo) -> Unit
) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

    private val allItems = mutableListOf<AppUsageInfo>()
    private val displayedItems = mutableListOf<AppUsageInfo>()
    private var currentSort = SortOption.DEFAULT
    private var lastQuery = ""
    private var lastFilterMode = FilterMode.UNINSTALLED_ONLY
    private var lastOriginFilter: InstallerOrigin? = null

    fun setData(items: List<AppUsageInfo>) {
        allItems.clear()
        allItems.addAll(items)
        applyCurrentFilterAndSort()
    }

    fun filter(query: String, filterMode: FilterMode, originFilter: InstallerOrigin? = lastOriginFilter) {
        lastQuery = query
        lastFilterMode = filterMode
        lastOriginFilter = originFilter
        applyCurrentFilterAndSort()
    }

    fun setSortOption(sortOption: SortOption) {
        currentSort = sortOption
        applyCurrentFilterAndSort()
    }

    private fun applyCurrentFilterAndSort() {
        displayedItems.clear()
        val lowerQuery = lastQuery.trim().lowercase()

        val filtered = allItems.filter { item ->
            val matchesQuery = if (lowerQuery.isEmpty()) {
                true
            } else {
                item.appName.lowercase().contains(lowerQuery) ||
                    item.packageName.lowercase().contains(lowerQuery) ||
                    item.installerSourceLabel.lowercase().contains(lowerQuery) ||
                    item.installerOrigin.displayName.lowercase().contains(lowerQuery) ||
                    item.category.title.lowercase().contains(lowerQuery) ||
                    (lowerQuery == "ghost" && !item.isInstalled) ||
                    (lowerQuery == "unknown" && item.installerOrigin.isSideloadedOrUnknown) ||
                    (lowerQuery == "sideload" && item.installerOrigin.isSideloadedOrUnknown) ||
                    (lowerQuery == "chrome" && item.installerOrigin == InstallerOrigin.CHROME_SIDELOAD) ||
                    (lowerQuery == "whatsapp" && item.installerOrigin == InstallerOrigin.WHATSAPP_SIDELOAD) ||
                    (lowerQuery == "play" && item.installerOrigin == InstallerOrigin.PLAY_STORE) ||
                    (lowerQuery == "shell" && item.packageName == "com.android.shell") ||
                    (lowerQuery == "background" && item.isCurrentlyRunningBackground) ||
                    (lowerQuery == "root" && item.category == AppCategory.TAMPER_TOOL)
            }

            val matchesFilter = when (lastFilterMode) {
                FilterMode.UNINSTALLED_ONLY -> !item.isInstalled
                FilterMode.UNKNOWN_OR_SIDELOADED ->
                    item.installerOrigin.isSideloadedOrUnknown || item.category == AppCategory.SIDELOADED_APK
                FilterMode.BACKGROUND_ACTIVE -> item.isCurrentlyRunningBackground
                FilterMode.INSTALLED_ONLY -> item.isInstalled
                FilterMode.ALL -> true
            }

            val matchesOrigin = lastOriginFilter == null || item.installerOrigin == lastOriginFilter

            matchesQuery && matchesFilter && matchesOrigin
        }

        val sorted = when (currentSort) {
            SortOption.DEFAULT -> filtered.sortedWith(
                compareByDescending<AppUsageInfo> { !it.isInstalled }
                    .thenByDescending { it.category == AppCategory.SYSTEM_SHELL }
                    .thenByDescending { it.installerOrigin.isSideloadedOrUnknown }
                    .thenByDescending { it.lastTimeUsed }
            )
            SortOption.SCREEN_TIME_DESC -> filtered.sortedByDescending { it.totalForegroundTimeMs }
            SortOption.LAST_USED_DESC -> filtered.sortedByDescending { it.lastTimeUsed }
            SortOption.LAUNCHES_DESC -> filtered.sortedByDescending { it.sessionCount }
            SortOption.NAME_ASC -> filtered.sortedBy { it.appName.lowercase() }
        }

        displayedItems.addAll(sorted)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app_card, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(displayedItems[position])
    }

    override fun getItemCount(): Int = displayedItems.size

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val cardApp: CardView = itemView.findViewById(R.id.cardApp)
        private val ivAppIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
        private val tvAppInitial: TextView = itemView.findViewById(R.id.tvAppInitial)
        private val tvAppName: TextView = itemView.findViewById(R.id.tvAppName)
        private val tvPackageName: TextView = itemView.findViewById(R.id.tvPackageName)
        private val tvStatusBadge: TextView = itemView.findViewById(R.id.tvStatusBadge)
        private val tvCategoryBadge: TextView = itemView.findViewById(R.id.tvCategoryBadge)
        private val tvFgTime: TextView = itemView.findViewById(R.id.tvFgTime)
        private val tvSessions: TextView = itemView.findViewById(R.id.tvSessions)
        private val tvLastUsed: TextView = itemView.findViewById(R.id.tvLastUsed)
        private val tvFirstUsed: TextView = itemView.findViewById(R.id.tvFirstUsed)
        private val tvInstallerSource: TextView = itemView.findViewById(R.id.tvInstallerSource)
        private val tvBackgroundBadge: TextView = itemView.findViewById(R.id.tvBackgroundBadge)

        fun bind(item: AppUsageInfo) {
            tvAppName.text = item.appName
            tvPackageName.text = item.packageName
            tvFgTime.text = FormatUtils.formatDuration(item.totalForegroundTimeMs)
            tvSessions.text = "${item.sessionCount} launches"

            if (!item.isInstalled && item.uninstalledAtMs > 0) {
                tvLastUsed.text = "🗑️ " + FormatUtils.formatRelativeTime(item.uninstalledAtMs)
            } else {
                tvLastUsed.text = FormatUtils.formatRelativeTime(item.lastTimeUsed)
            }

            tvFirstUsed.text = FormatUtils.formatExactDateTime(item.firstTimeStamp)

            // Category / Origin badge
            when {
                item.category != AppCategory.GENERAL -> {
                    tvCategoryBadge.text = item.category.badge
                    tvCategoryBadge.setTextColor(Color.parseColor(item.category.colorHex))
                    tvCategoryBadge.visibility = View.VISIBLE
                }
                item.installerOrigin == InstallerOrigin.PLAY_STORE -> {
                    tvCategoryBadge.text = "🛡️ PLAY STORE"
                    tvCategoryBadge.setTextColor(Color.parseColor("#10B981"))
                    tvCategoryBadge.visibility = View.VISIBLE
                }
                else -> {
                    tvCategoryBadge.visibility = View.GONE
                }
            }

            // Installer origin label & color
            tvInstallerSource.text = item.installerSourceLabel
            val installerColor = when (item.installerOrigin) {
                InstallerOrigin.PLAY_STORE, InstallerOrigin.OEM_STORE -> "#10B981"
                InstallerOrigin.CHROME_SIDELOAD,
                InstallerOrigin.WHATSAPP_SIDELOAD,
                InstallerOrigin.TELEGRAM_SIDELOAD,
                InstallerOrigin.PACKAGE_INSTALLER,
                InstallerOrigin.UNKNOWN_ORIGIN -> "#F59E0B"
                InstallerOrigin.SYSTEM_SHELL -> "#EF4444"
                InstallerOrigin.SYSTEM_PRELOAD -> "#9CA3AF"
            }
            tvInstallerSource.setTextColor(Color.parseColor(installerColor))

            // Background process badge
            if (item.isCurrentlyRunningBackground) {
                val detail = item.backgroundDetail.orEmpty()
                tvBackgroundBadge.text = when {
                    detail.startsWith("Active Foreground Service") -> "🔄 ACTIVE BG SVC"
                    detail.contains("recent", ignoreCase = true) -> "🔄 RECENT BG"
                    else -> "🔄 IN MEMORY"
                }
                tvBackgroundBadge.visibility = View.VISIBLE
            } else {
                tvBackgroundBadge.visibility = View.GONE
            }

            if (item.isInstalled) {
                tvStatusBadge.text = "🟢 INSTALLED"
                tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_installed)
                tvStatusBadge.setTextColor(ContextCompat.getColor(context, R.color.active_green))
                cardApp.setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_card))

                if (item.icon != null) {
                    ivAppIcon.setImageDrawable(item.icon)
                    ivAppIcon.visibility = View.VISIBLE
                    tvAppInitial.visibility = View.GONE
                } else {
                    setupInitialAvatar(item.appName)
                }
            } else {
                tvStatusBadge.text = "👻 UNINSTALLED"
                tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_uninstalled)
                tvStatusBadge.setTextColor(ContextCompat.getColor(context, R.color.ghost_red_light))
                cardApp.setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_card_uninstalled))

                setupInitialAvatar(item.appName, isGhost = true)
            }

            itemView.setOnClickListener {
                onItemClick(item)
            }
        }

        private fun setupInitialAvatar(name: String, isGhost: Boolean = false) {
            ivAppIcon.visibility = View.GONE
            tvAppInitial.visibility = View.VISIBLE
            val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            tvAppInitial.text = initial
            if (isGhost) {
                tvAppInitial.setTextColor(Color.parseColor("#EF4444"))
            } else {
                tvAppInitial.setTextColor(Color.parseColor("#6366F1"))
            }
        }
    }

    enum class FilterMode {
        UNINSTALLED_ONLY,
        UNKNOWN_OR_SIDELOADED,
        BACKGROUND_ACTIVE,
        INSTALLED_ONLY,
        ALL
    }

    enum class SortOption {
        DEFAULT,
        SCREEN_TIME_DESC,
        LAST_USED_DESC,
        LAUNCHES_DESC,
        NAME_ASC
    }
}
