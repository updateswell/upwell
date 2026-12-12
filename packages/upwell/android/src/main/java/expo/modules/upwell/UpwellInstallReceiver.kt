package expo.modules.upwell

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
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
 * again once the new version is in place (works when the app may start activities from the
 * background, e.g. it holds "Display over other apps"; otherwise the user opens it).
 */
class UpwellPackageReplacedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || !Relaunch.consume(context)) return
    try {
      context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ?.let { context.startActivity(it) }
    } catch (_: Exception) {
      // Background start not allowed; the user opens the app.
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
