package com.me.focus

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Opens a system settings screen; falls back to broader screens if the phone maker blocks the direct link. */
fun openSettings(ctx: Context, action: String) {
    try {
        ctx.startActivity(Intent(action, Uri.parse("package:${ctx.packageName}")))
    } catch (e: Exception) {
        try {
            ctx.startActivity(Intent(action))
        } catch (e2: Exception) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e3: Exception) {
                // nothing more we can do
            }
        }
    }
}

fun openAppDetails(ctx: Context) = openSettings(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)

fun openUsageAccess(ctx: Context) = openSettings(ctx, Settings.ACTION_USAGE_ACCESS_SETTINGS)

fun openNotificationSettings(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        )
    } catch (e: Exception) {
        openAppDetails(ctx)
    }
}

fun requestBatteryExemption(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        )
    } catch (e: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e2: Exception) {
            openAppDetails(ctx)
        }
    }
}

/** true when PaceCheck may draw the blocking screen over other apps */
fun canDrawOverlay(ctx: Context): Boolean = try {
    Settings.canDrawOverlays(ctx)
} catch (e: Exception) {
    false
}

fun openOverlaySettings(ctx: Context) = openSettings(ctx, Settings.ACTION_MANAGE_OVERLAY_PERMISSION)

fun openPopupSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT >= 34) {
        openSettings(ctx, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
    } else {
        openNotificationSettings(ctx)
    }
}

fun shareText(ctx: Context, text: String, chooserTitle: String) {
    try {
        ctx.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                chooserTitle
            )
        )
    } catch (e: Exception) {
        // no app can share
    }
}

fun readClipboardText(ctx: Context): String? = try {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = cm.primaryClip
    if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx).toString() else null
} catch (e: Exception) {
    null
}

fun appVersion(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
} catch (e: Exception) {
    ""
}
