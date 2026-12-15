package com.phoenix.launcher.update

/** Checks for, downloads and hands a newer APK to the system installer. */
interface SelfUpdater {
    /** False when no update source is configured. */
    val isEnabled: Boolean

    suspend fun check(): UpdateCheck

    /** Downloads [update] and launches the package installer. Returns an error message, or null on success. */
    suspend fun downloadAndInstall(update: UpdateCheck.Available): String?
}

/** Which APK asset in a GitHub Release an updater targets. */
enum class UpdateAsset(val filePrefix: String) {
    LAUNCHER("launcher"),
    HVAC_BAR("hvac-bar"),
    RECEIVER("receiver"),
}

/** Result of [SelfUpdater.check]. */
sealed interface UpdateCheck {
    data object Disabled : UpdateCheck
    data class UpToDate(val latestTag: String) : UpdateCheck
    data class Available(val tag: String, val apkUrl: String) : UpdateCheck
    data class Error(val message: String) : UpdateCheck
}

private val receiverApk = Regex("""phoenix-receiver-(v\d+\.\d+\.\d+)\.apk""", RegexOption.IGNORE_CASE)

/** Open Headunit's upstream version (e.g. 4.0.0-beta2) predates the -phoenix.0.3.1 suffix. */
internal fun receiverPhoenixVersion(versionName: String?): String =
    versionName?.substringAfter("-phoenix.", "0.0.0") ?: "0.0.0"

/** Keep legacy unnamed launcher APKs eligible, but never substitute a companion app. */
fun selectApkAsset(assetNames: List<String>, target: UpdateAsset): String? {
    val apks = assetNames.filter { it.endsWith(".apk", ignoreCase = true) }
    return when (target) {
        UpdateAsset.LAUNCHER -> apks.firstOrNull { it.contains("launcher", ignoreCase = true) }
            ?: apks.firstOrNull { !it.contains("hvac", ignoreCase = true) && !it.contains("receiver", ignoreCase = true) }
        UpdateAsset.HVAC_BAR -> apks.firstOrNull { it.contains("hvac", ignoreCase = true) }
        UpdateAsset.RECEIVER -> apks.firstOrNull(receiverApk::matches)
    }
}

internal fun checkRelease(
    target: UpdateAsset,
    currentVersion: String,
    releaseTag: String,
    assetUrls: Map<String, String>,
): UpdateCheck {
    val name = selectApkAsset(assetUrls.keys.toList(), target)
    // A newer launcher release may carry the same receiver APK under its original filename.
    val tag = if (target == UpdateAsset.RECEIVER) {
        name?.let(receiverApk::matchEntire)?.groupValues?.get(1)
            ?: return UpdateCheck.Error("release $releaseTag has no versioned receiver APK")
    } else releaseTag
    if (!isNewerVersion(tag, currentVersion)) return UpdateCheck.UpToDate(tag)
    val url = assetUrls[name]?.takeIf { it.isNotBlank() }
        ?: return UpdateCheck.Error("release $releaseTag has no ${target.filePrefix} APK download")
    return UpdateCheck.Available(tag, url)
}

/**
 * True when release [tag] (e.g. `v0.2.0`) is newer than [current] (e.g. `0.1.0`). Compares dot-separated
 * numeric components; non-numeric suffixes such as `-beta` are ignored.
 */
fun isNewerVersion(tag: String, current: String): Boolean {
    fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V")
        .substringBefore('-').substringBefore('+')
        .split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(tag)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}
