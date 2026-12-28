package com.scariflabs.horus.terminal

import android.content.Context
import java.io.File

/** Resolves the active HORUS guest home and workspace without starting a guest process. */
internal object HorusGuestStorage {
  fun paths(context: Context): DistroStorePaths {
    val paths = DistroStorePaths(File(context.filesDir, TerminalRuntimeContract.STORAGE_ROOT_DIR_NAME))
    val distro = runCatching {
      DistroStoreCore(
        paths = paths,
        downloader = HttpArchiveDownloader(),
        extractor = SafeTarExtractor(),
        prober = object : GuestProber {
          override fun probe(
            rootfsDir: File,
            guestHomeDir: File,
            timeoutMs: Long,
            entry: RootfsCatalogEntry,
          ): GuestProbeResult = throw UnsupportedOperationException("Storage lookup does not run guest probes")
        },
      ).readActiveRecord()?.distro
    }.getOrNull() ?: RootfsCatalog.DISTRO_ALPINE
    return paths.copy(base = paths.base).let { resolved ->
      // The base layout is shared; homeFor selects the correct distribution below.
      resolved
    }.also { resolved ->
      activeDistroByContext[context.applicationContext] = distro
    }
  }

  private val activeDistroByContext = java.util.WeakHashMap<Context, String>()

  fun home(context: Context): File {
    val paths = paths(context)
    val distro = activeDistroByContext[context.applicationContext] ?: RootfsCatalog.DISTRO_ALPINE
    return paths.homeFor(distro)
  }
}
