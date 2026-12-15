package com.phoenix.launcher.mode

/** Top-level screens of the launcher, in switcher order. */
enum class LauncherMode(val label: String) {
    AA("Android Auto"),
    RADIO("Radio"),
    PHONE("Phone"),
    SETTINGS("Settings"),
    DOOM("DOOM"),
    ;

    companion object {
        val startupModes = entries.filterNot { it == DOOM }
        fun parse(name: String?): LauncherMode? = entries.firstOrNull { it.name == name }

        // External shortcuts are navigation only. Never send a command or start the game.
        fun requestedPanel(name: String?, home: Boolean): LauncherMode? =
            parse(name)?.takeIf { !home && (it == RADIO || it == PHONE) }
    }
}
