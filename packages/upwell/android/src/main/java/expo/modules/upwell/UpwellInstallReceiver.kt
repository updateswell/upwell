package expo.modules.upwell

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build

/** PackageInstaller's result for an APK update: asks the user when Android needs to, reports the rest. */
class UpwellInstallReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      val confirm: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
      } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(Intent.EXTRA_INTENT)
      }
      if (confirm != null) {
        try {
          context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
          return
        } catch (_: Exception) {
          // Reported as a failed install below.
        }
      }
    }
    InstallResults.listener?.invoke(code, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
  }
}

/**
 * Android doesn't reopen an app that updated itself. When Upwell started the install, open it
 * again once the new version is in place. Android 10+ blocks that start from the background
 * unless the app holds "Display over other apps", and the block is silent, so a tap-to-open
 * notification goes up first; the app clears it when it opens ([UpdatedNotice.clear]).
 */
class UpwellPackageReplacedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || !Relaunch.consume(context)) return
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
      ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
    UpdatedNotice.show(context, launch)
    try {
      context.startActivity(launch)
    } catch (_: Exception) {
      // Background start not allowed; the notification opens it.
    }
  }
}

/** "<App> updated · Tap to open", shown after a self-update; needs notification permission. */
internal object UpdatedNotice {
  private const val CHANNEL = "upwell-updates"
  private const val ID = 0x5570

  fun show(context: Context, launch: Intent) {
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
      ) return
      val nm = context.getSystemService(NotificationManager::class.java) ?: return
      val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        nm.createNotificationChannel(
          NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_HIGH)
        )
        Notification.Builder(context, CHANNEL)
      } else {
        @Suppress("DEPRECATION")
        Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
      }
      val open = PendingIntent.getActivity(
        context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      )
      val label = context.applicationInfo.loadLabel(context.packageManager)
      nm.notify(
        ID,
        builder
          .setSmallIcon(android.R.drawable.stat_sys_download_done)
          .setContentTitle("$label updated")
          .setContentText("Tap to open")
          .setContentIntent(open)
          .setAutoCancel(true)
          .build()
      )
    } catch (_: Exception) {
      // A missing notice only means the user opens the app from the launcher.
    }
  }

  fun clear(context: Context) {
    try {
      context.getSystemService(NotificationManager::class.java)?.cancel(ID)
    } catch (_: Exception) {
    }
  }
}

/** Marks an install Upwell started, so only those reopen the app (never Play's or the user's). */
internal object Relaunch {
  private const val KEY = "apkRelaunchAt"
  private const val WINDOW_MS = 15 * 60 * 1000L

  private fun prefs(context: Context) = context.getSharedPreferences("upwell", Context.MODE_PRIVATE)

  fun arm(context: Context) = prefs(context).edit().putLong(KEY, System.currentTimeMillis()).commit()

  fun disarm(context: Context) = prefs(context).edit().remove(KEY).apply()

  fun consume(context: Context): Boolean {
    val at = prefs(context).getLong(KEY, 0L)
    disarm(context)
    return at > 0 && System.currentTimeMillis() - at < WINDOW_MS
  }
}
