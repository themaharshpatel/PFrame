package dev.maharshpatel.pframe.system

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.net.toUri
import dev.maharshpatel.pframe.BuildConfig
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import android.provider.Settings as AndroidSettings

/**
 * Root actions at app start and from the settings "Grant" button (F11 sections 2, 3, 5).
 */
object SystemActions {

    private const val TAG = "SystemActions"

    /**
     * Probes root; with root, runs `AllowOverlay` if overlays are not allowed yet and
     * `WhitelistDoze` until it succeeded once.
     *
     * @param canDrawOverlays whether "display over other apps" is allowed now.
     * @param dozeDone reads whether `WhitelistDoze` already succeeded.
     * @param markDozeDone records that it succeeded.
     */
    suspend fun probeAndPrepare(
        rootShell: RootShell,
        canDrawOverlays: () -> Boolean,
        dozeDone: () -> Boolean,
        markDozeDone: () -> Unit,
    ) {
        rootShell.probe()
        if (rootShell.status.value != RootStatus.Granted) return
        if (!canDrawOverlays()) {
            val result = rootShell.run(RootCommand.AllowOverlay)
            Log.i(TAG, "AllowOverlay: ${if (result is Outcome.Ok) "ok" else "failed"}")
        }
        if (!dozeDone() && rootShell.run(RootCommand.WhitelistDoze) is Outcome.Ok) markDozeDone()
    }

    /** For the settings "Grant" button: the same as at app start. */
    suspend fun grantRoot(context: Context, rootShell: RootShell) {
        val store = SharedPrefsRestartStore(context)
        probeAndPrepare(
            rootShell = rootShell,
            canDrawOverlays = { canDrawOverlays(context) },
            dozeDone = { store.dozeWhitelisted },
            markDozeDone = { store.dozeWhitelisted = true },
        )
    }

    /** Whether "display over other apps" is allowed. */
    fun canDrawOverlays(context: Context): Boolean = AndroidSettings.canDrawOverlays(context)

    /** Intent to Android's "Display over other apps" screen for PFrame. */
    fun overlaySettingsIntent(context: Context): Intent =
        Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Debug builds only: throws, to check restart after crash (F11 section 10). */
    fun throwTestCrash() {
        if (BuildConfig.DEBUG) throw IllegalStateException("PFrame test crash")
    }
}

/** Settings status lines (F11 section 8), for F09. */
object SystemStatus {

    /** Button text: "Allow display over other apps" (opens [SystemActions.overlaySettingsIntent]). */
    @StringRes
    val overlayButtonText: Int = R.string.system_overlay_button

    /** Shown when [dev.maharshpatel.pframe.core.contracts.HomeRole.enable] opened the chooser. */
    @StringRes
    val chooserHintText: Int = R.string.system_home_chooser_hint

    /** "Granted", "Denied", "Not available" or "Checking". */
    @StringRes
    fun rootText(status: RootStatus): Int = when (status) {
        RootStatus.Granted -> R.string.system_root_granted
        RootStatus.Denied -> R.string.system_root_denied
        RootStatus.Missing -> R.string.system_root_missing
        RootStatus.Unknown -> R.string.system_root_unknown
    }

    /** Autostart is ready when overlays are allowed or root can start the app. */
    fun autostartReady(canDrawOverlays: Boolean, rootStatus: RootStatus): Boolean =
        canDrawOverlays || rootStatus == RootStatus.Granted

    /** "Ready" or "Needs Display over other apps". */
    @StringRes
    fun autostartText(ready: Boolean): Int =
        if (ready) R.string.system_autostart_ready else R.string.system_autostart_needs_overlay

    /** "PFrame is the Home app" or "Home app: <label>". */
    fun homeText(context: Context, homeRole: HomeRole): String {
        if (homeRole.isHome()) return context.getString(R.string.system_home_is_pframe)
        val label = (homeRole as? AndroidHomeRole)?.currentHomeLabel()
            ?: context.getString(R.string.system_home_none)
        return context.getString(R.string.system_home_other, label)
    }
}
