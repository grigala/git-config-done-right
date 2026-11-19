package io.github.grigala

import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

/** Exercises the `.git/config` editing against real git repositories. */
class ProfileIncludeUpdaterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: Path
    private lateinit var files: GitProfileFiles
    private val calls = mutableListOf<List<String>>()

    private val work = GitProfile(id = "aaaaaaaa-1", name = "Work GitLab", content = "[user]\n\temail = me@work.com\n\tsigningkey = AAAA\n[commit]\n\tgpgsign = true")
    private val private = GitProfile(id = "bbbbbbbb-1", name = "Private", content = "[user]\n\temail = me@private.dev")

    @Before
    fun setUp() {
        TestGit.assumeAvailable()
        repo = TestGit.init(tmp.root.toPath().resolve("repo"))
        files = GitProfileFiles(tmp.root.toPath().resolve("profiles"))
    }

    private fun apply(profile: GitProfile?) {
        val include = profile?.let { GitProfileFiles.gitPath(files.write(it)) }
        ProfileIncludeUpdater(files, TestGit.configRunner(repo, calls)).update(include)
    }

    private fun pathOf(profile: GitProfile) = GitProfileFiles.gitPath(files.fileFor(profile))
    private fun writes() = calls.filter { "--get-all" !in it }

    @Test
    fun `applying a profile makes git use its values`() {
        apply(work)
        assertEquals("me@work.com", TestGit.get(repo, "user.email"))
        assertEquals("AAAA", TestGit.get(repo, "user.signingkey"))
        assertEquals("true", TestGit.get(repo, "commit.gpgsign"))
        assertEquals(listOf(pathOf(work)), TestGit.localIncludes(repo))
    }

    @Test
    fun `switching profiles replaces the include and drops the old values`() {
        apply(work)
        apply(private)
        assertEquals("me@private.dev", TestGit.get(repo, "user.email"))
        assertNull("signing key of the previous profile must not leak", TestGit.get(repo, "user.signingkey"))
        assertEquals(listOf(pathOf(private)), TestGit.localIncludes(repo))
    }

    @Test
    fun `selecting no profile removes the include`() {
        apply(work)
        apply(null)
        assertNull(TestGit.get(repo, "user.email"))
        assertEquals(emptyList<String>(), TestGit.localIncludes(repo))
    }

    @Test
    fun `selecting no profile on an untouched repository is a no-op`() {
        apply(null)
        assertEquals(emptyList<List<String>>(), writes())
    }

    @Test
    fun `re-applying the same profile does not modify the git config`() {
        apply(work)
        calls.clear()
        apply(work)
        assertEquals(emptyList<List<String>>(), writes())
    }

    @Test
    fun `includes added by the user are preserved`() {
        val mine = tmp.newFile("my-extra.gitconfig").absolutePath.replace('\\', '/')
        TestGit.run(repo, listOf("config", "--local", "--add", "include.path", mine))

        apply(work)
        apply(private)
        apply(null)

        assertEquals(listOf(mine), TestGit.localIncludes(repo))
    }

    @Test
    fun `other local settings are preserved`() {
        TestGit.run(repo, listOf("config", "--local", "core.autocrlf", "input"))
        apply(work)
        apply(null)
        assertEquals("input", TestGit.get(repo, "core.autocrlf"))
    }

    @Test
    fun `profile values override the global config`() {
        repo.resolve(".no-global-gitconfig").toFile().writeText("[user]\n\temail = global@example.com\n")
        assertEquals("global@example.com", TestGit.get(repo, "user.email"))
        apply(work)
        assertEquals("me@work.com", TestGit.get(repo, "user.email"))
    }

    @Test
    fun `duplicate and stale includes of the plugin are cleaned up`() {
        val stale = GitProfileFiles.gitPath(files.profilesDir.resolve("deleted.cccccccc.gitconfig"))
        for (value in listOf(stale, pathOf(work), pathOf(work))) {
            TestGit.run(repo, listOf("config", "--local", "--add", "include.path", value))
        }
        apply(work)
        assertEquals(listOf(pathOf(work)), TestGit.localIncludes(repo))
    }

    @Test
    fun `works when the profiles directory contains regex special characters`() {
        files = GitProfileFiles(tmp.root.toPath().resolve("dir (1)+[x].{y}^\$|*?"))
        apply(work)
        apply(private)
        assertEquals(listOf(pathOf(private)), TestGit.localIncludes(repo))
        assertEquals("me@private.dev", TestGit.get(repo, "user.email"))
    }

    @Test
    fun `escaped regex only matches the exact value`() {
        val value = "/a.b/c+d/(e)"
        val regex = Regex("^${ProfileIncludeUpdater.escapeRegex(value)}$")
        assertTrue(regex.matches(value))
        assertFalse(regex.matches("/aXb/c+d/(e)"))
        assertFalse(regex.matches("/a.b/cd/(e)"))
    }

    @Test
    fun `git failures are reported`() {
        val broken = { _: List<String>, _: Set<Int> -> error("boom") }
        assertThrows(IllegalStateException::class.java) {
            ProfileIncludeUpdater(files, broken).update(pathOf(work))
        }
    }
}
