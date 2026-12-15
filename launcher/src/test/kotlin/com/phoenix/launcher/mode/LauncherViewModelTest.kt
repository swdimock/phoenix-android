package com.phoenix.launcher.mode

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.phoenix.launcher.settings.AaTransport
import com.phoenix.launcher.settings.LauncherSettings
import com.phoenix.launcher.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModelTest {

    /** In-memory stand-in for DataStore; outlives view models like the real file does. */
    private class FakeRepository(initial: LauncherSettings = LauncherSettings()) : SettingsRepository {
        private val state = MutableStateFlow(initial)
        override val settings: StateFlow<LauncherSettings> = state
        override suspend fun update(transform: (LauncherSettings) -> LauncherSettings) = state.update(transform)
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun freshProcess_startsInPersistedDefaultMode() = runTest {
        val vm = LauncherViewModel(FakeRepository(LauncherSettings(defaultMode = LauncherMode.RADIO)), SavedStateHandle())
        assertThat(vm.mode.value).isEqualTo(LauncherMode.RADIO)
    }

    @Test
    fun dashboardShortcutsDoNotLaunchGamesFromBootOrIntents() = runTest {
        val repo = FakeRepository()
        val vm = LauncherViewModel(repo, SavedStateHandle())
        assertThat(LauncherMode.entries.map { it.name })
            .containsExactly("AA", "RADIO", "PHONE", "SETTINGS", "DOOM").inOrder()
        assertThat(LauncherMode.startupModes).doesNotContain(LauncherMode.DOOM)
        vm.setDefaultMode(LauncherMode.DOOM)
        vm.showPanel(LauncherMode.DOOM)
        assertThat(vm.mode.value).isEqualTo(LauncherMode.AA)
        assertThat(repo.settings.value.defaultMode).isEqualTo(LauncherMode.AA)
        assertThat(LauncherMode.requestedPanel("RADIO", false)).isEqualTo(LauncherMode.RADIO)
        assertThat(LauncherMode.requestedPanel("PHONE", false)).isEqualTo(LauncherMode.PHONE)
        assertThat(LauncherMode.requestedPanel("RADIO", true)).isNull()
        assertThat(LauncherMode.requestedPanel("DOOM", false)).isNull()
        assertThat(LauncherMode.requestedPanel("AA", false)).isNull()
    }

    @Test
    fun defaultIsAndroidAuto() = runTest {
        val vm = LauncherViewModel(FakeRepository(), SavedStateHandle())
        assertThat(vm.mode.value).isEqualTo(LauncherMode.AA)
    }

    @Test
    fun selectMode_changesCurrentButNotDefault() = runTest {
        val repo = FakeRepository()
        val vm = LauncherViewModel(repo, SavedStateHandle())
        vm.selectMode(LauncherMode.PHONE)
        assertThat(vm.mode.value).isEqualTo(LauncherMode.PHONE)
        assertThat(repo.settings.value.defaultMode).isEqualTo(LauncherMode.AA)
    }

    @Test
    fun settingsAndFailedLaunchesDoNotReplaceTheSelectedSource() = runTest {
        val handle = SavedStateHandle()
        val repo = FakeRepository()
        val vm = LauncherViewModel(repo, handle)
        vm.selectMode(LauncherMode.RADIO)
        vm.showPanel(LauncherMode.PHONE)
        vm.showPanel(LauncherMode.SETTINGS)
        val restored = LauncherViewModel(repo, handle)
        assertThat(restored.panel.value).isEqualTo(LauncherMode.SETTINGS)
        restored.showPanel(null)
        assertThat(restored.mode.value).isEqualTo(LauncherMode.RADIO)
        assertThat(restored.panel.value).isNull()
        assertThat(repo.settings.value.defaultMode).isEqualTo(LauncherMode.AA)
    }

    @Test
    fun successfulRetryDismissesRecoveryPanel() = runTest {
        val vm = LauncherViewModel(FakeRepository(), SavedStateHandle())
        vm.showPanel(LauncherMode.PHONE)
        vm.selectMode(LauncherMode.PHONE)
        assertThat(vm.panel.value).isNull()
        assertThat(vm.mode.value).isEqualTo(LauncherMode.PHONE)
    }

    @Test
    fun setDefaultMode_survivesProcessDeath() = runTest {
        val repo = FakeRepository()
        LauncherViewModel(repo, SavedStateHandle()).setDefaultMode(LauncherMode.SETTINGS)

        val recreated = LauncherViewModel(repo, SavedStateHandle())
        assertThat(recreated.mode.value).isEqualTo(LauncherMode.SETTINGS)
        assertThat(recreated.settings.value?.defaultMode).isEqualTo(LauncherMode.SETTINGS)
    }

    @Test
    fun savedState_winsOverDefaultOnRecreate() = runTest {
        val handle = SavedStateHandle()
        LauncherViewModel(FakeRepository(), handle).selectMode(LauncherMode.RADIO)

        val recreated = LauncherViewModel(FakeRepository(), handle)
        assertThat(recreated.mode.value).isEqualTo(LauncherMode.RADIO)
    }

    @Test
    fun blankAaPackage_fallsBackToDefault() = runTest {
        val repo = FakeRepository()
        val vm = LauncherViewModel(repo, SavedStateHandle())
        vm.setAaReceiverPackage("  ")
        assertThat(repo.settings.value.aaReceiverPackage).isEqualTo(LauncherSettings.DEFAULT_AA_RECEIVER_PACKAGE)
        vm.setAaReceiverPackage(" org.example.aa ")
        assertThat(repo.settings.value.aaReceiverPackage).isEqualTo("org.example.aa")
    }

    @Test
    fun aaTcpEndpoint_trimsAndFallsBack() = runTest {
        val repo = FakeRepository()
        val vm = LauncherViewModel(repo, SavedStateHandle())
        vm.setAaTransport(AaTransport.TCP)
        vm.setAaTcpEndpoint(" 192.168.1.5 ", 6000)
        assertThat(repo.settings.value.aaTransport).isEqualTo(AaTransport.TCP)
        assertThat(repo.settings.value.aaTcpHost).isEqualTo("192.168.1.5")
        assertThat(repo.settings.value.aaTcpPort).isEqualTo(6000)
        vm.setAaTcpEndpoint("", 0)
        assertThat(repo.settings.value.aaTcpHost).isEqualTo(LauncherSettings.DEFAULT_AA_TCP_HOST)
        assertThat(repo.settings.value.aaTcpPort).isEqualTo(LauncherSettings.DEFAULT_AA_TCP_PORT)
    }
}
