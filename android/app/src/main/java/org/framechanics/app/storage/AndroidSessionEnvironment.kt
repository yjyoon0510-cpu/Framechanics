package org.framechanics.app.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import org.framechanics.app.BuildConfig
import org.framechanics.app.contract.DeviceProvenance
import java.io.File

data class StorageSelection(
    val sessionsRoot: File,
    val description: String,
    val warnings: List<String>,
)

object AndroidSessionEnvironment {
    fun selectStorage(context: Context): StorageSelection {
        val externalRoot = context.getExternalFilesDir(null)
        return selectStorageCandidate(
            externalRoot = externalRoot,
            externalMounted = externalRoot != null &&
                Environment.getExternalStorageState(externalRoot) == Environment.MEDIA_MOUNTED,
            externalUsableBytes = externalRoot?.usableSpace ?: 0L,
            internalFilesRoot = context.filesDir,
        )
    }

    fun deviceProvenance(): DeviceProvenance = DeviceProvenance(
        appVersionName = BuildConfig.VERSION_NAME,
        appVersionCode = BuildConfig.VERSION_CODE.toLong(),
        buildType = BuildConfig.BUILD_TYPE,
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        device = Build.DEVICE,
        product = Build.PRODUCT,
        osRelease = Build.VERSION.RELEASE,
        sdkInt = Build.VERSION.SDK_INT,
    )

}

internal fun selectStorageCandidate(
    externalRoot: File?,
    externalMounted: Boolean,
    externalUsableBytes: Long,
    internalFilesRoot: File,
): StorageSelection {
    if (externalRoot != null && externalMounted && externalUsableBytes >= MINIMUM_FREE_BYTES) {
        return StorageSelection(
            sessionsRoot = File(externalRoot, "sessions"),
            description = "APP_SPECIFIC_EXTERNAL_PERSISTENT",
            warnings = emptyList(),
        )
    }
    val warning = if (externalRoot == null) {
        "APP_SPECIFIC_EXTERNAL_UNAVAILABLE"
    } else {
        "APP_SPECIFIC_EXTERNAL_NOT_WRITABLE_OR_LOW_SPACE"
    }
    return StorageSelection(
        sessionsRoot = File(internalFilesRoot, "sessions"),
        description = "APP_SPECIFIC_INTERNAL_PERSISTENT_FALLBACK",
        warnings = listOf(warning),
    )
}

private const val MINIMUM_FREE_BYTES = 256L * 1024L * 1024L
