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
    fun selectsMatchingApkAssetForEachApp() {
        val assets = listOf(
            "phoenix-receiver-v0.3.1.apk",
            "phoenix-launcher-v0.3.1.apk",
            "phoenix-overlay-hvac-v0.3.1.apk",
            "checksums.txt",
        )
        assertThat(selectApkAsset(assets, UpdateAsset.LAUNCHER)).isEqualTo("phoenix-launcher-v0.3.1.apk")
        assertThat(selectApkAsset(assets, UpdateAsset.HVAC_BAR)).isEqualTo("phoenix-overlay-hvac-v0.3.1.apk")
        assertThat(selectApkAsset(assets, UpdateAsset.RECEIVER)).isEqualTo("phoenix-receiver-v0.3.1.apk")

        // Alphabetical order still puts launcher first so older v0.2.2 launchers pick the launcher APK.
        assertThat(assets.filter { it.endsWith(".apk") }.sorted().first())
            .isEqualTo("phoenix-launcher-v0.3.1.apk")
    }

    @Test
    fun companionAppsNeverFallBackToEachOtherOrTheLauncher() {
        val launcherOnly = listOf("phoenix-launcher-v0.2.0.apk")
        assertThat(selectApkAsset(launcherOnly, UpdateAsset.LAUNCHER)).isEqualTo("phoenix-launcher-v0.2.0.apk")
        assertThat(selectApkAsset(launcherOnly, UpdateAsset.HVAC_BAR)).isNull()
        assertThat(selectApkAsset(launcherOnly, UpdateAsset.RECEIVER)).isNull()
        val receiverOnly = listOf("phoenix-receiver-v0.3.1.apk")
        assertThat(selectApkAsset(receiverOnly, UpdateAsset.LAUNCHER)).isNull()
        assertThat(selectApkAsset(receiverOnly, UpdateAsset.HVAC_BAR)).isNull()
    }

    @Test
    fun receiverUpdateUsesPhoenixSuffixAndReceiverAssetVersion() {
        val assets = mapOf(
            "phoenix-launcher-v0.3.2.apk" to "launcher-url",
            "phoenix-overlay-hvac-v0.3.2.apk" to "bar-url",
            "phoenix-receiver-v0.3.1.apk" to "receiver-url",
        )
        fun check(installed: String?) =
            checkRelease(UpdateAsset.RECEIVER, receiverPhoenixVersion(installed), "v0.3.2", assets)

        val update = UpdateCheck.Available("v0.3.1", "receiver-url")
        assertThat(check(null)).isEqualTo(update)
        assertThat(check("4.0.0-beta2")).isEqualTo(update)
        assertThat(check("4.0.0-beta2-phoenix.0.3.0")).isEqualTo(update)
        assertThat(check("4.0.0-beta2-phoenix.0.3.1")).isEqualTo(UpdateCheck.UpToDate("v0.3.1"))
        assertThat(check("4.0.0-beta2-phoenix.0.3.10")).isEqualTo(UpdateCheck.UpToDate("v0.3.1"))
        assertThat(checkRelease(UpdateAsset.LAUNCHER, "0.3.1", "v0.3.2", assets))
            .isEqualTo(UpdateCheck.Available("v0.3.2", "launcher-url"))
        assertThat(checkRelease(UpdateAsset.HVAC_BAR, "0.3.2", "v0.3.2", assets))
            .isEqualTo(UpdateCheck.UpToDate("v0.3.2"))
    }

    @Test
    fun missingOrUnversionedReceiverDoesNotOpenInstaller() {
        val assets = mapOf("phoenix-receiver.apk" to "unversioned", "phoenix-launcher-v0.3.1.apk" to "launcher")
        assertThat(checkRelease(UpdateAsset.RECEIVER, "0.0.0", "v0.3.1", assets))
            .isInstanceOf(UpdateCheck.Error::class.java)
    }
}
