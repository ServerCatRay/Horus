package com.scariflabs.horus.terminal

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReadableType
import com.facebook.react.bridge.ReactMethod
import java.io.File
import java.util.concurrent.Executors

/** Explicit file operations, scoped to HORUS guest home/workspace. */
class HorusFileManagerModule(
  private val context: ReactApplicationContext,
) : ReactContextBaseJavaModule(context) {
  private val executor = Executors.newSingleThreadExecutor { task ->
    Thread(task, "horus-file-manager").apply { isDaemon = true }
  }

  override fun getName(): String = NAME

  @ReactMethod
  fun perform(request: ReadableMap, promise: Promise) {
    val operation = string(request, "operation")
    val root = string(request, "root")
    val path = stringArray(request, "path")
    val destinationRoot = string(request, "destinationRoot")
    val destinationPath = stringArray(request, "destinationPath")
    val newName = string(request, "newName")
    if (operation == null || root == null || path == null) {
      promise.resolve(error("invalid_request"))
      return
    }
    try {
      executor.execute {
        val distro = runCatching {
          DistroStoreCore(
            paths = DistroStorePaths(File(context.filesDir, TerminalRuntimeContract.STORAGE_ROOT_DIR_NAME)),
            downloader = HttpArchiveDownloader(),
            extractor = SafeTarExtractor(),
            prober = UnavailableGuestProber("not_used"),
          ).readActiveRecord()?.distro
        }.getOrNull() ?: RootfsCatalog.DISTRO_ALPINE
        val paths = DistroStorePaths(File(context.filesDir, TerminalRuntimeContract.STORAGE_ROOT_DIR_NAME))
        val manager = HorusFileManager(paths.homeFor(distro).toPath(), paths.defaultWorkspace.toPath())
        val outcome = manager.perform(operation, root, path, destinationRoot, destinationPath, newName)
        val result = when (outcome) {
          is HorusFileManager.Outcome.Success -> Arguments.createMap().apply {
            putString("status", "success")
          }
          is HorusFileManager.Outcome.Failure -> error(outcome.code)
        }
        promise.resolve(result)
      }
    } catch (_: Exception) {
      promise.resolve(error("internal_error"))
    }
  }

  private fun string(map: ReadableMap, key: String): String? =
    if (map.hasKey(key) && map.getType(key) == ReadableType.String) map.getString(key) else null

  private fun stringArray(map: ReadableMap, key: String): List<String>? {
    if (!map.hasKey(key) || map.getType(key) != ReadableType.Array) return null
    val array = map.getArray(key) ?: return null
    if (array.size() > 16) return null
    val values = ArrayList<String>(array.size())
    for (i in 0 until array.size()) {
      if (array.getType(i) != ReadableType.String) return null
      values += array.getString(i) ?: return null
    }
    return values
  }

  private fun error(code: String) = Arguments.createMap().apply {
    putString("status", "error")
    putString("errorCode", code)
  }

  companion object {
    const val NAME = "HorusFileManager"
  }
}
