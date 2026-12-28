package app.fediscrobble.android.scrobble

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.util.Locale

object ListenerRecoveryHelper {

    const val DONT_KILL_MY_APP_BASE_URL = "https://dontkillmyapp.com/"

    /**
     * Maps [Build.MANUFACTURER] (or brand string) to the corresponding
     * dontkillmyapp.com manufacturer slug, or null when no dedicated guide exists.
     */
    fun dontKillMyAppSlug(manufacturer: String?): String? {
        val normalized = manufacturer?.trim()?.lowercase(Locale.US).orEmpty()
        if (normalized.isEmpty()) return null
        return when {
            normalized.contains("samsung") -> "samsung"
            normalized.contains("xiaomi") ||
                normalized.contains("redmi") ||
                normalized.contains("poco") -> "xiaomi"
            normalized.contains("oneplus") -> "oneplus"
            normalized.contains("huawei") || normalized.contains("honor") -> "huawei"
            normalized.contains("realme") -> "realme"
            normalized.contains("oppo") -> "oppo"
            normalized.contains("vivo") || normalized.contains("iqoo") -> "vivo"
            normalized.contains("meizu") -> "meizu"
            normalized.contains("asus") -> "asus"
            normalized.contains("sony") -> "sony"
            normalized.contains("nokia") || normalized.contains("hmd") -> "nokia"
            normalized.contains("motorola") -> "motorola"
            normalized.contains("lenovo") -> "lenovo"
            normalized.contains("tecno") ||
                normalized.contains("infinix") ||
                normalized.contains("itel") -> "tecno"
            normalized.contains("nothing") -> "nothing"
            normalized.contains("google") -> "google"
            else -> null
        }
    }

    fun dontKillMyAppUrl(manufacturer: String?): String {
        val slug = dontKillMyAppSlug(manufacturer)
        return if (slug != null) "$DONT_KILL_MY_APP_BASE_URL$slug" else DONT_KILL_MY_APP_BASE_URL
    }

    /**
     * Returns a concise human-readable summary of the most recent historical process exit reason
     * on Android 11 (API 30) and above, or null on older API levels or when unavailable.
     */
    fun readLastProcessExitReason(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return null
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
            val latest = reasons.firstOrNull() ?: return null
            formatProcessExitReason(
                reason = latest.reason,
                description = latest.description,
                manufacturer = Build.MANUFACTURER,
            )
        }.getOrNull()
    }

    fun formatProcessExitReason(
        reason: Int,
        description: String?,
        manufacturer: String?,
    ): String {
        val label = when (reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "Stopped by user or system"
            ApplicationExitInfo.REASON_USER_STOPPED -> "User stopped"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Excessive resource usage"
            ApplicationExitInfo.REASON_FREEZER -> "Frozen in background"
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "App crash"
            ApplicationExitInfo.REASON_ANR -> "App not responding"
            ApplicationExitInfo.REASON_EXIT_SELF -> "Normal exit"
            ApplicationExitInfo.REASON_SIGNALED -> "Terminated by system signal"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "Permission change"
            ApplicationExitInfo.REASON_OTHER -> "Background restriction"
            else -> description?.trim()?.takeIf { it.isNotEmpty() } ?: "System stopped process"
        }
        val cleanManufacturer = manufacturer?.trim().orEmpty()
        return if (cleanManufacturer.isNotEmpty()) {
            val displayBrand = cleanManufacturer.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
            }
            "$label on $displayBrand device"
        } else {
            label
        }
    }
}
