package expo.modules.upwell

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Self-hosted APK updates for sideloaded installs: downloads the policy's `android.apk`, checks
 * it (SHA-256, package name, signing certificate, versionCode), and installs it through
 * PackageInstaller. On Android 12+ an app that installed itself before updates without asking.
 *
 * State lives in a small JSON file next to the APK, so a download finished in an earlier
 * session is still ready to install.
 */
internal class ApkUpdater(
  private val context: Context,
  private val emit: (Map<String, Any?>) -> Unit
) {
  private val executor = Executors.newSingleThreadExecutor()
  private val main = Handler(Looper.getMainLooper())
  private val dir = File(context.noBackupFilesDir, "upwell-apk")
  private val apkFile = File(dir, "update.apk")
  private val metaFile = File(dir, "update.json")

  @Volatile private var status = "unknown"
  @Volatile private var build: String? = null
  @Volatile private var bytes = 0L
  @Volatile private var total = 0L
  @Volatile private var error: String? = null
  @Volatile private var installWhenDone = false
  /** "Install unknown apps" was opened; install when the user comes back with it allowed. */
  @Volatile private var awaitingPermission = false

  init {
    restore()
    InstallResults.listener = { code, message -> onInstallResult(code, message) }
  }

  fun dispose() {
    if (InstallResults.listener != null) InstallResults.listener = null
    executor.shutdownNow()
  }

  /** Whether the app declares REQUEST_INSTALL_PACKAGES (the config plugin's `apkUpdates`). */
  fun declared(): Boolean = try {
    @Suppress("DEPRECATION")
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    info.requestedPermissions?.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES) == true
  } catch (_: Exception) {
    false
  }

  /** Android 12+ installs without a prompt when this app is the installer of record. */
  fun silent(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
      InstallSource.installerPackage(context) == context.packageName &&
      canInstall()

  private fun canInstall(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

  fun state(): Map<String, Any?> = mapOf(
    "kind" to "apk",
    "build" to build,
    "installStatus" to status,
    "bytesDownloaded" to bytes.toDouble(),
    "totalBytesToDownload" to total.toDouble(),
    "silent" to silent(),
    "error" to error
  )

  private fun publish() {
    val s = state()
    main.post { emit(s) }
  }

  private fun set(newStatus: String, err: String? = null) {
    status = newStatus
    error = err
    publish()
  }

  /** Downloads the APK of `targetBuild` (or reuses a finished download) and, if asked, installs it. */
  fun start(url: String, sha256: String?, targetBuild: String, install: Boolean): String {
    if (status == "pending" || status == "downloading" || status == "installing") {
      if (build == targetBuild) {
        installWhenDone = installWhenDone || install
        return "accepted"
      }
    }
    if (status == "downloaded" && build == targetBuild && apkFile.exists()) {
      return if (install) install() else "accepted"
    }
    installWhenDone = install
    build = targetBuild
    bytes = 0
    total = 0
    set("pending")
    executor.execute { download(url, sha256, targetBuild) }
    return "accepted"
  }

  private fun download(url: String, sha256: String?, targetBuild: String) {
    try {
      dir.mkdirs()
      metaFile.delete()
      val partial = File(dir, "update.apk.part")
      val digest = MessageDigest.getInstance("SHA-256")
      val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = true
      }
      try {
        if (conn.responseCode !in 200..299) throw IllegalStateException("download failed: HTTP ${conn.responseCode}")
        total = conn.contentLengthLong.coerceAtLeast(0)
        status = "downloading"
        publish()
        var lastEmit = 0L
        conn.inputStream.use { input ->
          partial.outputStream().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              val n = input.read(buf)
              if (n < 0) break
              out.write(buf, 0, n)
              digest.update(buf, 0, n)
              bytes += n
              val now = SystemClock.elapsedRealtime()
              if (now - lastEmit > 250) {
                lastEmit = now
                publish()
              }
            }
          }
        }
      } finally {
        conn.disconnect()
      }
      val hex = digest.digest().joinToString("") { "%02x".format(it) }
      if (sha256 != null && !hex.equals(sha256, ignoreCase = true)) {
        partial.delete()
        throw IllegalStateException("checksum mismatch")
      }
      verify(partial, targetBuild)?.let {
        partial.delete()
        throw IllegalStateException(it)
      }
      if (!partial.renameTo(apkFile)) throw IllegalStateException("could not save the APK")
      metaFile.writeText(JSONObject().put("build", targetBuild).put("sha256", hex).toString())
      total = apkFile.length()
      bytes = total
      set("downloaded")
      if (installWhenDone) main.post { install() }
    } catch (e: Exception) {
      set("failed", e.message ?: "download failed")
    }
  }

  /** Why this APK can't update the app, or null when it can. */
  private fun verify(file: File, targetBuild: String): String? {
    val pm = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else {
      @Suppress("DEPRECATION")
      PackageManager.GET_SIGNATURES
    }
    val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return "not a valid APK"
    if (archive.packageName != context.packageName) {
      return "APK is for ${archive.packageName}, not ${context.packageName}"
    }
    val code = versionCode(archive)
    if (code.toString() != targetBuild) return "APK is build $code, the policy says $targetBuild"
    val installed = pm.getPackageInfo(context.packageName, flags)
    val theirs = ApkChecks.fingerprints(signers(archive))
    // Some Android versions can't read an archive's signers; PackageInstaller still refuses a mismatch.
    if (theirs.isNotEmpty() && !ApkChecks.sameSigners(ApkChecks.fingerprints(signers(installed)), theirs)) {
      return "APK is signed with a different key than the installed app"
    }
    return null
  }

  private fun signers(info: PackageInfo): List<ByteArray> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val s = info.signingInfo ?: return emptyList()
      val certs = if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
      return certs?.map { it.toByteArray() } ?: emptyList()
    }
    @Suppress("DEPRECATION")
    return info.signatures?.map { it.toByteArray() } ?: emptyList()
  }

  private fun versionCode(info: PackageInfo): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
      @Suppress("DEPRECATION")
      info.versionCode.toLong()
    }

  /** Installs the downloaded APK. The app is replaced and restarts. */
  fun install(): String {
    if (status != "downloaded" || !apkFile.exists()) return "failed"
    if (!canInstall()) {
      awaitingPermission = true
      return if (openInstallSettings()) "opened" else {
        set("downloaded", "allow this app to install apps in Settings")
        "failed"
      }
    }
    awaitingPermission = false
    set("installing")
    executor.execute { commit() }
    return "accepted"
  }

  /** The user came back to the app: carry on if they allowed installs. */
  fun onForeground() {
    if (!awaitingPermission) return
    awaitingPermission = false
    if (canInstall()) install() else set("downloaded", "installs from this app are not allowed")
  }

  private fun openInstallSettings(): Boolean = try {
    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
  } catch (_: Exception) {
    false
  }

  private fun commit() {
    try {
      val installer = context.packageManager.packageInstaller
      val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        setSize(apkFile.length())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
      }
      val id = installer.createSession(params)
      installer.openSession(id).use { session ->
        session.openWrite("base.apk", 0, apkFile.length()).use { out ->
          apkFile.inputStream().use { it.copyTo(out) }
          session.fsync(out)
        }
        val intent = Intent(context, UpwellInstallReceiver::class.java).setPackage(context.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
          (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val pending = PendingIntent.getBroadcast(context, id, intent, flags)
        Relaunch.arm(context)
        session.commit(pending.intentSender)
      }
    } catch (e: Exception) {
      Relaunch.disarm(context)
      set("downloaded", e.message ?: "install failed")
    }
  }

  private fun onInstallResult(code: Int, message: String?) {
    when (code) {
      PackageInstaller.STATUS_SUCCESS -> Unit // The process is replaced; nothing to report.
      PackageInstaller.STATUS_FAILURE_ABORTED -> {
        Relaunch.disarm(context)
        set("downloaded", "install canceled")
      }
      PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_INVALID -> {
        // Retrying the same file can't work.
        Relaunch.disarm(context)
        clear()
        set("failed", message ?: "the APK can't update this app")
      }
      else -> {
        Relaunch.disarm(context)
        set("downloaded", message ?: "install failed")
      }
    }
  }

  private fun clear() {
    apkFile.delete()
    metaFile.delete()
    bytes = 0
    total = 0
  }

  /** Picks up a download from an earlier session, or drops one the app already has. */
  private fun restore() {
    try {
      if (!metaFile.exists() || !apkFile.exists()) {
        dir.listFiles()?.forEach { it.delete() }
        return
      }
      val saved = JSONObject(metaFile.readText()).optString("build").ifEmpty { null } ?: return clear()
      @Suppress("DEPRECATION")
      val installed = versionCode(context.packageManager.getPackageInfo(context.packageName, 0))
      if ((saved.toLongOrNull() ?: 0L) <= installed) return clear()
      build = saved
      total = apkFile.length()
      bytes = total
      status = "downloaded"
    } catch (_: Exception) {
      clear()
    }
  }
}

/** Pure helpers, unit-tested. */
internal object ApkChecks {
  fun fingerprints(certs: List<ByteArray>): Set<String> = certs.map { cert ->
    MessageDigest.getInstance("SHA-256").digest(cert).joinToString("") { "%02x".format(it) }
  }.toSet()

  /** The update's signers must be the installed app's (or include its current one, after a key rotation). */
  fun sameSigners(installed: Set<String>, update: Set<String>): Boolean =
    installed.isNotEmpty() && update.isNotEmpty() && update.any { it in installed }
}

/** Hands PackageInstaller results from the receiver to the live ApkUpdater. */
internal object InstallResults {
  @Volatile var listener: ((Int, String?) -> Unit)? = null
}
