package com.scariflabs.horus.terminal

import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HorusFileManagerTest {
  private lateinit var root: java.nio.file.Path
  private lateinit var home: java.nio.file.Path
  private lateinit var workspace: java.nio.file.Path
  private lateinit var manager: HorusFileManager

  @Before
  fun setUp() {
    root = Files.createTempDirectory("horus-file-manager-test")
    home = Files.createDirectory(root.resolve("home"))
    workspace = Files.createDirectory(root.resolve("workspace"))
    manager = HorusFileManager(home, workspace)
  }

  @After
  fun tearDown() {
    root.toFile().deleteRecursively()
  }

  @Test
  fun createsRenamesCopiesMovesAndDeletesFiles() {
    assertTrue(manager.perform("create_directory", "workspace", listOf("project"), null, null, null) is HorusFileManager.Outcome.Success)
    assertTrue(manager.perform("create_file", "workspace", listOf("project", "notes.txt"), null, null, null) is HorusFileManager.Outcome.Success)
    assertTrue(Files.isRegularFile(workspace.resolve("project/notes.txt")))

    assertTrue(manager.perform("rename", "workspace", listOf("project", "notes.txt"), null, null, "readme.txt") is HorusFileManager.Outcome.Success)
    assertTrue(Files.isRegularFile(workspace.resolve("project/readme.txt")))

    assertTrue(manager.perform("copy", "workspace", listOf("project"), "home", emptyList(), null) is HorusFileManager.Outcome.Success)
    assertTrue(Files.isRegularFile(home.resolve("project/readme.txt")))

    assertTrue(manager.perform("move", "workspace", listOf("project"), "home", emptyList(), null) is HorusFileManager.Outcome.Failure)
    assertTrue(manager.perform("delete", "home", listOf("project"), null, null, null) is HorusFileManager.Outcome.Success)
    assertFalse(Files.exists(home.resolve("project")))

    assertTrue(manager.perform("move", "workspace", listOf("project"), "home", emptyList(), null) is HorusFileManager.Outcome.Success)
    assertFalse(Files.exists(workspace.resolve("project")))
    assertTrue(Files.isRegularFile(home.resolve("project/readme.txt")))
  }

  @Test
  fun refusesCopyingOrMovingDirectoryIntoItself() {
    val tree = Files.createDirectory(workspace.resolve("tree"))
    Files.writeString(tree.resolve("notes.txt"), "safe")
    val child = Files.createDirectory(tree.resolve("child"))

    assertTrue(
      manager.perform("copy", "workspace", listOf("tree"), "workspace", listOf("tree"), null)
        is HorusFileManager.Outcome.Failure,
    )
    assertTrue(
      manager.perform("move", "workspace", listOf("tree"), "workspace", listOf("tree", "child"), null)
        is HorusFileManager.Outcome.Failure,
    )
    assertTrue(Files.isRegularFile(tree.resolve("notes.txt")))
    assertTrue(Files.isDirectory(child))
    assertFalse(Files.exists(child.resolve("tree")))
  }

  @Test
  fun rejectsTraversalAndSymbolicLinks() {
    assertTrue(manager.perform("create_file", "workspace", listOf("..", "escape"), null, null, null) is HorusFileManager.Outcome.Failure)
    val outside = Files.createTempFile(root, "outside", ".txt")
    val link = workspace.resolve("escape-link")
    try {
      Files.createSymbolicLink(link, outside)
      assertTrue(manager.perform("delete", "workspace", listOf("escape-link"), null, null, null) is HorusFileManager.Outcome.Failure)
      assertTrue(Files.exists(outside))
    } catch (_: UnsupportedOperationException) {
      // The platform does not support symlinks; traversal validation still ran.
    }
  }

  @Test
  fun renameRejectsMalformedUnicodeNames() {
    Files.writeString(workspace.resolve("source.txt"), "safe")
    val malformed = "bad\uD800name"
    val result = manager.perform("rename", "workspace", listOf("source.txt"), null, null, malformed)
    assertTrue(result == HorusFileManager.Outcome.Failure("invalid_path"))
    assertTrue(Files.isRegularFile(workspace.resolve("source.txt")))
  }

  @Test
  fun refusesOverwritesAndRootDeletion() {
    assertTrue(manager.perform("create_file", "home", listOf("a.txt"), null, null, null) is HorusFileManager.Outcome.Success)
    assertTrue(manager.perform("create_file", "home", listOf("a.txt"), null, null, null) is HorusFileManager.Outcome.Failure)
    assertTrue(manager.perform("delete", "home", emptyList(), null, null, null) is HorusFileManager.Outcome.Failure)
  }
}
