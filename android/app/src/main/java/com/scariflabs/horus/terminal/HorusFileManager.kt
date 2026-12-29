package com.scariflabs.horus.terminal

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Mutating guest-file operations for HORUS's app-private home/workspace.
 * Every component is validated and symlinks are rejected rather than followed.
 */
internal class HorusFileManager(
  private val homeRoot: Path,
  private val workspaceRoot: Path,
) {
  sealed interface Outcome {
    data object Success : Outcome
    data class Failure(val code: String) : Outcome
  }

  fun perform(
    operation: String,
    rootName: String,
    path: List<String>,
    destinationRootName: String?,
    destinationPath: List<String>?,
    newName: String?,
  ): Outcome {
    if (!GuestFileBrowser.isValidPath(path) || path.isEmpty()) return Outcome.Failure("invalid_path")
    val root = rootFor(rootName) ?: return Outcome.Failure("invalid_path")
    val source = resolve(root, path, allowMissingLeaf = operation == "create_file" || operation == "create_directory")
      ?: return Outcome.Failure("not_found")

    return try {
      when (operation) {
        "create_file" -> {
          if (path.isEmpty() || Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return Outcome.Failure("already_exists")
          requireSafeParent(root, source.parent)
          Files.createFile(source)
        }
        "create_directory" -> {
          if (path.isEmpty() || Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return Outcome.Failure("already_exists")
          requireSafeParent(root, source.parent)
          Files.createDirectory(source)
        }
        "rename" -> {
          val name = validName(newName) ?: return Outcome.Failure("invalid_path")
          if (path.isEmpty()) return Outcome.Failure("invalid_path")
          val target = source.parent.resolve(name)
          requireSafeParent(root, source.parent)
          rejectExistingOrLink(source)
          if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return Outcome.Failure("already_exists")
          Files.move(source, target)
        }
        "delete" -> {
          if (path.isEmpty()) return Outcome.Failure("invalid_path")
          rejectExistingOrLink(source)
          deleteTree(source)
        }
        "copy", "move" -> {
          if (path.isEmpty() || destinationRootName == null || destinationPath == null ||
            !GuestFileBrowser.isValidPath(destinationPath)) return Outcome.Failure("invalid_path")
          val destinationRoot = rootFor(destinationRootName) ?: return Outcome.Failure("invalid_path")
          val destinationParent = resolve(destinationRoot, destinationPath, false)
            ?: return Outcome.Failure("not_found")
          if (!Files.isDirectory(destinationParent, LinkOption.NOFOLLOW_LINKS)) return Outcome.Failure("not_found")
          rejectExistingOrLink(source)
          val sourceAttrs = lstat(source) ?: return Outcome.Failure("not_found")
          if (!sourceAttrs.isRegularFile && !sourceAttrs.isDirectory) return Outcome.Failure("invalid_path")
          if (operation == "copy" && sourceAttrs.isRegularFile && sourceAttrs.size() > MAX_COPY_BYTES) {
            return Outcome.Failure("copy_limit_exceeded")
          }
          // Copying or moving a directory into itself (or one of its descendants)
          // can recurse indefinitely or invalidate the source while it is traversed.
          if (sourceAttrs.isDirectory && destinationParent.startsWith(source)) {
            return Outcome.Failure("invalid_path")
          }
          requireSafeParent(destinationRoot, destinationParent)
          val target = destinationParent.resolve(source.fileName)
          if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return Outcome.Failure("already_exists")
          if (operation == "move") {
            // Do not request ATOMIC_MOVE: some providers may replace an existing target
            // despite the earlier NOFOLLOW_EXISTS check. Default move semantics fail closed.
            Files.move(source, target)
          } else if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            copyTree(source, target)
          } else {
            Files.copy(source, target, LinkOption.NOFOLLOW_LINKS)
          }
        }
        else -> return Outcome.Failure("invalid_request")
      }
      Outcome.Success
    } catch (_: SecurityException) {
      Outcome.Failure("permission_denied")
    } catch (_: java.nio.file.FileAlreadyExistsException) {
      Outcome.Failure("already_exists")
    } catch (_: IOException) {
      Outcome.Failure("command_failed")
    } catch (_: Exception) {
      Outcome.Failure("command_failed")
    }
  }

  private fun rootFor(name: String): Path? = when (name) {
    "home" -> homeRoot
    "workspace" -> workspaceRoot
    else -> null
  }

  private fun resolve(root: Path, parts: List<String>, allowMissingLeaf: Boolean): Path? {
    val rootAttrs = lstat(root) ?: return null
    if (!rootAttrs.isDirectory || rootAttrs.isSymbolicLink) return null
    var current = root
    for ((index, part) in parts.withIndex()) {
      current = current.resolve(part)
      val attrs = lstat(current)
      if (attrs == null) {
        if (allowMissingLeaf && index == parts.lastIndex) return current
        return null
      }
      if (attrs.isSymbolicLink) return null
      if (index != parts.lastIndex && !attrs.isDirectory) return null
    }
    if (!staysUnder(root, current)) return null
    return current
  }

  private fun requireSafeParent(root: Path, parent: Path) {
    if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS) || !staysUnder(root, parent)) {
      throw IOException("unsafe parent")
    }
  }

  private fun rejectExistingOrLink(path: Path) {
    val attrs = lstat(path) ?: throw IOException("missing source")
    if (attrs.isSymbolicLink) throw IOException("symlink not allowed")
  }

  private fun validName(name: String?): String? {
    if (name.isNullOrBlank() || name == "." || name == ".." ||
      name.contains('/') || name.contains('\u0000') || name.toByteArray(Charsets.UTF_8).size > 255) return null
    return name
  }

  private fun deleteTree(target: Path) {
    Files.walkFileTree(target, object : SimpleFileVisitor<Path>() {
      override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
        if (attrs.isSymbolicLink) throw IOException("symlink appeared during delete")
        Files.delete(file)
        return FileVisitResult.CONTINUE
      }
      override fun postVisitDirectory(dir: Path, error: IOException?): FileVisitResult {
        if (error != null) throw error
        Files.delete(dir)
        return FileVisitResult.CONTINUE
      }
    })
  }

  private fun copyTree(source: Path, target: Path) {
    var count = 0
    var totalBytes = 0L
    try {
      Files.walkFileTree(source, object : SimpleFileVisitor<Path>() {
      override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
        if (attrs.isSymbolicLink) throw IOException("symlink not allowed")
        val relative = source.relativize(dir)
        val out = target.resolve(relative)
        Files.createDirectory(out)
        return FileVisitResult.CONTINUE
      }
      override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
        if (!attrs.isRegularFile || attrs.isSymbolicLink) throw IOException("special file not allowed")
        count += 1
        totalBytes += attrs.size().coerceAtLeast(0)
        if (count > MAX_COPY_FILES || totalBytes > MAX_COPY_BYTES) throw IOException("copy limit exceeded")
        Files.copy(file, target.resolve(source.relativize(file)), LinkOption.NOFOLLOW_LINKS)
        return FileVisitResult.CONTINUE
      }
      })
    } catch (error: Exception) {
      runCatching { if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) deleteTree(target) }
      throw error
    }
  }

  private fun staysUnder(root: Path, path: Path): Boolean = try {
    val realRoot = root.toRealPath()
    val realParent = (if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) path else path.parent).toRealPath()
    realParent == realRoot || realParent.startsWith(realRoot)
  } catch (_: IOException) {
    false
  }

  private fun lstat(path: Path): BasicFileAttributes? = try {
    Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
  } catch (_: IOException) {
    null
  } catch (_: SecurityException) {
    null
  }

  companion object {
    private const val MAX_COPY_FILES = 10_000
    private const val MAX_COPY_BYTES = 1L * 1024 * 1024 * 1024
  }
}
