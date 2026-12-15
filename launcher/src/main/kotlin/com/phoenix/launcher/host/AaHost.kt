package com.phoenix.launcher.host

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.toArgb
import com.phoenix.launcher.audio.AudioPathBroadcasts
import com.phoenix.launcher.settings.AaTransport
import com.phoenix.launcher.settings.LauncherSettings
import com.phoenix.uitheme.AccentPreset
import com.phoenix.uitheme.HVAC_BAR_HEIGHT_PX

/** Open Headunit's RemoteControlReceiver forwards these to the connected phone. */
enum class ProjectionCommand(private val command: String) {
    PREVIOUS("previous"), PLAY_PAUSE("playpause"), NEXT("next");

    fun send(context: Context) {
        context.sendBroadcast(
            Intent("com.syu.ms.action.external_command")
                .setPackage(LauncherSettings.DEFAULT_AA_RECEIVER_PACKAGE)
                .putExtra("command", command),
        )
    }
}

/** Hosts the external Android Auto receiver app. */
interface AaHost {
    /** Package currently configured as the receiver. */
    val receiverPackage: String

    fun isInstalled(): Boolean

    /**
     * Tells the receiver whether the audio path is ready (so it can hold audio), then starts it with the
     * Phoenix launch extras ([AaLaunchExtras]). Returns false if the receiver is not installed.
     */
    fun launch(): Boolean
}

/** [AaHost] that starts [packageName] via its launcher intent. */
class PackageAaHost(
    private val context: Context,
    private val settings: () -> LauncherSettings,
    private val audioReady: () -> Boolean,
    private val accentPreset: () -> AccentPreset,
) : AaHost {

    private val app = VendorApp(context, { settings().aaReceiverPackage })

    override val receiverPackage: String get() = settings().aaReceiverPackage

    override fun isInstalled(): Boolean = app.resolve() != null

    override fun launch(): Boolean {
        if (!isInstalled()) return false
        AudioPathBroadcasts.send(context, audioReady(), receiverPackage)
        val extras = AaLaunchExtras.from(settings(), accentPreset())
        return app.launch { intent ->
            extras.forEach { (key, value) ->
                when (value) {
                    is Int -> intent.putExtra(key, value)
                    is Boolean -> intent.putExtra(key, value)
                    else -> intent.putExtra(key, value.toString())
                }
            }
        }
    }
}

/** Launch extras understood by our Open Headunit fork (see docs/ANDROID-AUTO-EMULATOR.md). */
object AaLaunchExtras {
    const val EXTRA_TRANSPORT = "phoenix.transport"
    const val EXTRA_HOST = "phoenix.host"
    const val EXTRA_PORT = "phoenix.port"
    const val EXTRA_INSET_BOTTOM = "phoenix.inset_bottom"
    const val EXTRA_ACCENT = "phoenix.accent_argb"

    /** Android Auto display density. Higher values draw larger icons and text. */
    const val EXTRA_DPI = "phoenix.dpi"

    /** Whether the receiver should draw its own floating HOME button over the projection. */
    const val EXTRA_HOME_BUTTON = "phoenix.home_button"

    /**
     * Density confirmed on the truck panel. The receiver otherwise announces a smaller automatic
     * value, which draws Android Auto icons too small to use while driving.
     */
    const val AA_DPI = 320

    fun from(settings: LauncherSettings, preset: AccentPreset): Map<String, Any> = buildMap {
        put(EXTRA_TRANSPORT, settings.aaTransport.id)
        put(EXTRA_ACCENT, preset.accent.toArgb())
        if (settings.aaTransport == AaTransport.TCP) {
            put(EXTRA_HOST, settings.aaTcpHost)
            put(EXTRA_PORT, settings.aaTcpPort)
        }
        put(EXTRA_INSET_BOTTOM, HVAC_BAR_HEIGHT_PX)
        put(EXTRA_DPI, AA_DPI)
        // The HVAC bar carries HOME; the receiver's floating button would only cover Android Auto's own controls.
        put(EXTRA_HOME_BUTTON, false)
    }

    /** Only developer TCP connections use the launcher's host and port. */
    fun describe(settings: LauncherSettings): String = when (settings.aaTransport) {
        AaTransport.TCP -> "TCP ${settings.aaTcpHost}:${settings.aaTcpPort}"
        AaTransport.USB, AaTransport.WIRELESS -> settings.aaTransport.label
    }
}
