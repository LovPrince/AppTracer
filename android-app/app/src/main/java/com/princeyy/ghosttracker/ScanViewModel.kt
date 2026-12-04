package com.princeyy.ghosttracker

import androidx.lifecycle.ViewModel
import com.princeyy.ghosttracker.model.AppUsageInfo

/**
 * Keeps the last scan result alive across configuration changes (rotation, dark-mode toggle,
 * font-size change). Without this every rotation re-ran a full scan and burned one license scan.
 */
class ScanViewModel : ViewModel() {
    var dataset: List<AppUsageInfo> = emptyList()
    var loaded: Boolean = false
    var timeWindowDays: Int = -1
}
