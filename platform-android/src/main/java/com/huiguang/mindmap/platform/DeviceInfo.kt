package com.huiguang.mindmap.platform

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.huiguang.mindmap.util.DeviceSnapshot
import com.huiguang.mindmap.util.formatBytes

/**
 * Fills the `:core` [DeviceSnapshot]. The "is this machine good enough for a local
 * 8 GB model" threshold is passed in by the caller (it is a UI/feature constant),
 * so this module stays independent of `:ui`.
 */
internal fun readDeviceSnapshot(context: Context, memoryBudgetBytes: Long): DeviceSnapshot {
    val activityManager = context.getSystemService(ActivityManager::class.java)
    val memoryInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memoryInfo)

    val storage = StatFs(Environment.getDataDirectory().absolutePath)
    val totalMemory = memoryInfo.totalMem
    val modelVerdict = when {
        memoryInfo.totalMem < memoryBudgetBytes || activityManager.isLowRamDevice ->
            "不建议：设备总内存低于 8 GB 或被系统标记为低内存"
        else ->
            "可尝试：还需扣除系统/APP 占用，并按量化后体积与 KV cache 实测"
    }

    return DeviceSnapshot(
        totalMemory = formatBytes(totalMemory),
        availableStorage = formatBytes(storage.availableBytes),
        abis = Build.SUPPORTED_ABIS.joinToString(),
        smallestScreenWidthDp = context.resources.configuration.smallestScreenWidthDp,
        isLowRamDevice = activityManager.isLowRamDevice,
        modelVerdict = modelVerdict,
        sdkInt = Build.VERSION.SDK_INT,
        model = Build.MODEL,
        totalMemoryBytes = totalMemory,
    )
}
