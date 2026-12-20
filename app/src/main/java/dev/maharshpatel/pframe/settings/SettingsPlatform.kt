package dev.maharshpatel.pframe.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import dev.maharshpatel.pframe.BuildConfig
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.store.SettingsFiles
import dev.maharshpatel.pframe.system.AndroidHomeRole
import dev.maharshpatel.pframe.system.SystemActions
import java.io.File
import android.provider.Settings as AndroidSettings

/**
 * Android calls of the settings screen, behind an interface so the ViewModel is testable on
 * the JVM. Callers tell F11's watchdog before anything here takes the owner out of PFrame.
 */
interface SettingsPlatform {

    /** Opens Android Settings (NAV-4). */
    fun openAndroidSettings()

    /**
     * Opens Android's "Alarms & reminders" page for PFrame (Android 12+,
     * `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` with `package:` data); does nothing below 12.
     */
    fun openExactAlarmSettings()

    /** Opens "Display over other apps" for PFrame. */
    fun openOverlaySettings()

    /** Whether "Display over other apps" is allowed. */
    fun canDrawOverlays(): Boolean

    /** Probes `su` again and, with root, allows overlays and Doze (F11 "Grant"). */
    suspend fun grantRoot()

    /** Label of the current Home app, or null if none or unknown. */
    fun currentHomeLabel(): String?

    /** `Settings.Secure.ANDROID_ID`. */
    fun deviceId(): String

    /** The settings export and import file (F01). */
    fun settingsFile(): File

    /** Debug builds only: throws, to check restart after crash. */
    fun throwTestCrash()

    /** `versionName (versionCode)`. */
    val appVersion: String

    /** True in debug builds (shows the test crash button). */
    val isDebug: Boolean
}

/**
 * [SettingsPlatform] on Android, using F11's [SystemActions].
 *
 * @param context application context.
 * @param rootShell for the Grant button.
 * @param homeRole for the current Home label.
 */
class AndroidSettingsPlatform(
    private val context: Context,
    private val rootShell: RootShell,
    private val homeRole: HomeRole,
) : SettingsPlatform {

    override fun openAndroidSettings() {
        start(Intent(AndroidSettings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        start(
            Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override fun openOverlaySettings() {
        start(SystemActions.overlaySettingsIntent(context))
    }

    override fun canDrawOverlays(): Boolean = SystemActions.canDrawOverlays(context)

    override suspend fun grantRoot() = SystemActions.grantRoot(context, rootShell)

    override fun currentHomeLabel(): String? = (homeRole as? AndroidHomeRole)?.currentHomeLabel()

    @SuppressLint("HardwareIds")
    override fun deviceId(): String =
        AndroidSettings.Secure.getString(context.contentResolver, AndroidSettings.Secure.ANDROID_ID).orEmpty()

    override fun settingsFile(): File = SettingsFiles.defaultFile()

    override fun throwTestCrash() = SystemActions.throwTestCrash()

    override val appVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    override val isDebug: Boolean = BuildConfig.DEBUG

    private fun start(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            Log.w(TAG, "No activity for ${intent.action}", e)
        }
    }

    private companion object {
        const val TAG = "SettingsPlatform"
    }
}
