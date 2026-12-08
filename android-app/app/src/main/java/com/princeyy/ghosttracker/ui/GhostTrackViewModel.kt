package com.princeyy.ghosttracker.ui

import androidx.lifecycle.ViewModel
import com.princeyy.ghosttracker.model.AppUsageInfo
import com.princeyy.ghosttracker.model.InstallerOrigin

/**
 * Retains scan dataset and filter selections across configuration changes (screen rotation)
 * and Activity resume cycles so dialog returns, share sheets, or rotation never waste a license scan.
 */
class GhostTrackViewModel : ViewModel() {
    var cachedDataset: List<AppUsageInfo>? = null
    var lastScannedWindowDays: Int? = null

    var currentFilterMode: AppAdapter.FilterMode = AppAdapter.FilterMode.UNINSTALLED_ONLY
    var currentOriginFilter: InstallerOrigin? = null
    var currentQuery: String = ""
    var currentTimeWindowDays: Int = -1
    var currentSort: AppAdapter.SortOption = AppAdapter.SortOption.DEFAULT
}
