package io.github.geethagee02.panelkiosk.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Lock task ("kiosk") helpers.
 *
 * - If the app is device owner (set with `adb shell dpm set-device-owner …` on a test device, or by an MDM),
 *   it allow-lists itself and [start] enters full lock task mode with no prompt.
 * - Otherwise Android falls back to screen pinning: the user sees a confirmation and can leave by holding
 *   Back + Overview. That is the honest limit of a sample without an MDM.
 */
object Kiosk {
    fun admin(context: Context) = ComponentName(context, PanelDeviceAdminReceiver::class.java)

    fun isDeviceOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)

    fun allowListSelf(context: Context) {
        if (!isDeviceOwner(context)) return
        context.getSystemService(DevicePolicyManager::class.java)
            .setLockTaskPackages(admin(context), arrayOf(context.packageName))
    }

    fun isActive(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java).lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE

    fun start(activity: Activity) {
        allowListSelf(activity)
        activity.startLockTask()
    }

    fun stop(activity: Activity) {
        activity.stopLockTask()
    }
}

class PanelDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        Kiosk.allowListSelf(context)
    }
}
