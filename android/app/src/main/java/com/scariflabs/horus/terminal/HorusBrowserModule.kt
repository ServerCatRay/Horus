package com.scariflabs.horus.terminal

import android.content.Intent
import android.net.Uri
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod

/** Opens HORUS's native browser without exposing browser control by default. */
class HorusBrowserModule(
  private val context: ReactApplicationContext,
) : ReactContextBaseJavaModule(context) {
  override fun getName(): String = NAME

  @ReactMethod
  fun openBrowser(rawUrl: String?, promise: Promise) {
    val url = rawUrl?.trim().orEmpty()
    val parsed = if (url.isBlank()) null else runCatching { Uri.parse(url) }.getOrNull()
    if (url.isNotBlank() && (parsed == null || parsed.scheme !in WEB_SCHEMES || parsed.host.isNullOrBlank())) {
      promise.reject("E_INVALID_URL", "HORUS Browser only accepts absolute HTTP or HTTPS URLs.")
      return
    }
    val activity = currentActivity
    if (activity == null) {
      promise.reject("E_NO_ACTIVITY", "HORUS must be in the foreground to open its browser.")
      return
    }
    try {
      val storage = HorusGuestStorage.resolve(context)
      activity.startActivity(
        Intent(activity, HorusBrowserActivity::class.java)
          .putExtra(HorusBrowserActivity.EXTRA_INITIAL_URL, parsed?.toString().orEmpty())
          .putExtra(HorusBrowserActivity.EXTRA_WORKSPACE_PATH, storage.workspace.absolutePath)
          .putExtra(HorusBrowserActivity.EXTRA_HOME_PATH, storage.home.absolutePath)
          .putStringArrayListExtra(HorusBrowserActivity.EXTRA_HARNESS_HOME_PATHS, ArrayList(storage.harnessHomes.map { it.absolutePath })),
      )
      promise.resolve(true)
    } catch (error: Exception) {
      promise.reject("E_BROWSER_LAUNCH", "Unable to open the HORUS browser.", error)
    }
  }

  companion object {
    const val NAME = "HorusBrowser"
    private val WEB_SCHEMES = setOf("http", "https")
  }
}
