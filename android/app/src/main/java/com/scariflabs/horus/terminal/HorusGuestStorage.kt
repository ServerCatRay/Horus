package com.scariflabs.horus.terminal

import android.content.Context
import java.io.File

internal data class HorusGuestStoragePaths(
  val workspace: File,
  val home: File,
  val harnessHomes: List<File>,
)

/** Resolves the active HORUS guest home and workspace without starting a guest process. */
internal object HorusGuestStorage {
  fun resolve(context: Context): HorusGuestStoragePaths {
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
    return HorusGuestStoragePaths(
      workspace = paths.defaultWorkspace,
      home = paths.homeFor(distro),
      harnessHomes = listOf("claude", "codex", "opencode").map { paths.harnessHomeFor(distro, it) },
    )
  }
}
