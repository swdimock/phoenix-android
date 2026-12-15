package com.phoenix.launcher.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VersionCompareTest {
    @Test
    fun comparesNumericComponents() {
        assertThat(isNewerVersion("v0.2.0", "0.1.0")).isTrue()
        assertThat(isNewerVersion("0.10.0", "0.9.9")).isTrue()
        assertThat(isNewerVersion("v1.0", "1.0.0")).isFalse()
        assertThat(isNewerVersion("0.1.0", "0.1.0")).isFalse()
        assertThat(isNewerVersion("v0.0.9", "0.1.0")).isFalse()
        assertThat(isNewerVersion("v0.1.1-beta", "0.1.0")).isTrue()
    }

    @Test
    fun selectsMatchingApkAssetForLauncherAndHvacBar() {
        val assets = listOf(
            "phoenix-receiver-v0.3.1.apk",
            "phoenix-launcher-v0.3.1.apk",
            "phoenix-overlay-hvac-v0.3.1.apk",
            "checksums.txt",
        )
        assertThat(selectApkAsset(assets, UpdateAsset.LAUNCHER)).isEqualTo("phoenix-launcher-v0.3.1.apk")
        assertThat(selectApkAsset(assets, UpdateAsset.HVAC_BAR)).isEqualTo("phoenix-overlay-hvac-v0.3.1.apk")

        // Alphabetical order still puts launcher first so older v0.2.2 launchers pick the launcher APK.
        assertThat(assets.filter { it.endsWith(".apk") }.sorted().first())
            .isEqualTo("phoenix-launcher-v0.3.1.apk")
    }

    @Test
    fun hvacBarNeverFallsBackToLauncherApk() {
        val launcherOnly = listOf("phoenix-launcher-v0.2.0.apk")
        assertThat(selectApkAsset(launcherOnly, UpdateAsset.LAUNCHER)).isEqualTo("phoenix-launcher-v0.2.0.apk")
        assertThat(selectApkAsset(launcherOnly, UpdateAsset.HVAC_BAR)).isNull()
    }
}
