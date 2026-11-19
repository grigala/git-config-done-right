package io.github.grigala

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.io.path.*

class GitProfileFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val files by lazy { GitProfileFiles(tmp.root.toPath().resolve("profiles")) }

    private fun profile(name: String, content: String = "[user]\n\temail = $name@example.com", id: String = "3f2a1c9e-0000-4000-8000-000000000000") =
        GitProfile(id = id, name = name, content = content)

    private fun fileNames() = files.profilesDir.listDirectoryEntries().map { it.name }.sorted()

    @Test
    fun `file name is a slug of the profile name plus a short id`() {
        assertEquals("work-gitlab.3f2a1c9e.gitconfig", files.fileFor(profile("Work GitLab")).name)
    }

    @Test
    fun `unsafe characters are replaced and never produce path separators or dots`() {
        val name = files.fileFor(profile("  Work / GitHub: (GPG) v2.0!  ")).name
        assertEquals("work-github-gpg-v2-0.3f2a1c9e.gitconfig", name)
    }

    @Test
    fun `non latin names are kept`() {
        assertEquals("პირადი.3f2a1c9e.gitconfig", files.fileFor(profile("პირადი")).name)
    }

    @Test
    fun `blank or symbol-only names fall back to 'profile'`() {
        assertEquals("profile.3f2a1c9e.gitconfig", files.fileFor(profile("")).name)
        assertEquals("profile.3f2a1c9e.gitconfig", files.fileFor(profile("/// ...")).name)
    }

    @Test
    fun `long names are truncated`() {
        val slug = files.fileFor(profile("a".repeat(100))).name.substringBefore('.')
        assertEquals(40, slug.length)
    }

    @Test
    fun `profiles with the same name get different files`() {
        val a = files.fileFor(profile("Work", id = "aaaaaaaa-0000-4000-8000-000000000000"))
        val b = files.fileFor(profile("Work", id = "bbbbbbbb-0000-4000-8000-000000000000"))
        assertNotEquals(a, b)
    }

    @Test
    fun `only includes inside the profiles directory are owned`() {
        val dir = GitProfileFiles.gitPath(files.profilesDir)
        assertTrue(files.isOwnedInclude("$dir/work.3f2a1c9e.gitconfig"))
        assertFalse(files.isOwnedInclude("$dir-backup/work.gitconfig")) // sibling directory with the same prefix
        assertFalse(files.isOwnedInclude("~/.gitconfig-work"))
        assertFalse(files.isOwnedInclude(dir))
    }

    @Test
    fun `write creates the directory and stores the content with a header`() {
        val file = files.write(profile("Work", content = "[user]\n\temail = me@work.com\n\n\n"))
        val text = file.readText()
        assertTrue(text.startsWith("# Managed by Git Config Done Right"))
        assertTrue(text.endsWith("[user]\n\temail = me@work.com\n"))
    }

    @Test
    fun `write does not touch an unchanged file`() {
        val file = files.write(profile("Work"))
        file.setLastModifiedTime(java.nio.file.attribute.FileTime.fromMillis(0))
        files.write(profile("Work"))
        assertEquals(0, file.getLastModifiedTime().toMillis())
    }

    @Test
    fun `sync writes every profile`() {
        files.sync(listOf(profile("A", id = "aaaaaaaa-1"), profile("B", id = "bbbbbbbb-1")))
        assertEquals(listOf("a.aaaaaaaa.gitconfig", "b.bbbbbbbb.gitconfig"), fileNames())
    }

    @Test
    fun `sync deletes files of removed profiles`() {
        files.sync(listOf(profile("A", id = "aaaaaaaa-1"), profile("B", id = "bbbbbbbb-1")))
        files.sync(listOf(profile("B", id = "bbbbbbbb-1")))
        assertEquals(listOf("b.bbbbbbbb.gitconfig"), fileNames())
    }

    @Test
    fun `sync with no profiles and no directory does nothing`() {
        files.sync(emptyList())
        assertFalse(files.profilesDir.exists())
    }

    @Test
    fun `renaming a profile turns the old file into a redirect to the new one`() {
        files.sync(listOf(profile("Old name")))
        files.sync(listOf(profile("New name")))

        assertEquals(listOf("new-name.3f2a1c9e.gitconfig", "old-name.3f2a1c9e.gitconfig"), fileNames())
        val redirect = files.profilesDir.resolve("old-name.3f2a1c9e.gitconfig").readText()
        val target = GitProfileFiles.gitPath(files.profilesDir.resolve("new-name.3f2a1c9e.gitconfig"))
        assertTrue(redirect, redirect.contains("[include]\n\tpath = $target\n"))
        assertFalse("redirect must not keep stale settings", redirect.contains("email"))
    }

    @Test
    fun `after several renames every old file points directly at the current one`() {
        files.sync(listOf(profile("First")))
        files.sync(listOf(profile("Second")))
        files.sync(listOf(profile("Third")))

        val target = GitProfileFiles.gitPath(files.profilesDir.resolve("third.3f2a1c9e.gitconfig"))
        for (old in listOf("first", "second")) {
            assertTrue(files.profilesDir.resolve("$old.3f2a1c9e.gitconfig").readText().contains("path = $target"))
        }
    }

    @Test
    fun `deleting a renamed profile removes its redirects too`() {
        files.sync(listOf(profile("Old name")))
        files.sync(listOf(profile("New name")))
        files.sync(emptyList())
        assertEquals(emptyList<String>(), fileNames())
    }

    @Test
    fun `files from the old uuid naming scheme become redirects`() {
        val id = "3f2a1c9e-1111-4222-8333-444444444444"
        files.profilesDir.createDirectories()
        files.profilesDir.resolve("$id.gitconfig").writeText("[user]\n\temail = stale@example.com\n")

        files.sync(listOf(profile("Work", id = id)))

        assertTrue(files.profilesDir.resolve("$id.gitconfig").readText().contains("[include]"))
    }

    @Test
    fun `sync leaves unrelated files alone`() {
        files.profilesDir.createDirectories()
        val notes = files.profilesDir.resolve("README.txt").apply { writeText("mine") }
        files.sync(emptyList())
        assertEquals("mine", notes.readText())
    }

    @Test
    fun `git follows the rename redirect to the new profile content`() {
        TestGit.assumeAvailable()
        val repo = TestGit.init(tmp.root.toPath().resolve("repo"))

        val oldFile = files.write(profile("Old", content = "[user]\n\temail = old@example.com"))
        TestGit.run(repo, listOf("config", "--local", "include.path", GitProfileFiles.gitPath(oldFile)))

        files.sync(listOf(profile("New", content = "[user]\n\temail = new@example.com")))

        assertEquals("new@example.com", TestGit.get(repo, "user.email"))
    }
}
