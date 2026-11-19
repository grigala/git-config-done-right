package io.github.grigala

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.*

/**
 * Profiles are materialized as standalone gitconfig files under [profilesDir], and the selected one is
 * hooked into each repository of the project via `include.path` in the repository's local `.git/config`.
 *
 * This means the profile is effective for command-line git too, not only inside the IDE, and switching
 * profiles only touches a single `include.path` entry the plugin owns.
 */
class GitProfileFiles(val profilesDir: Path) {
    companion object {
        /** The location used by the plugin. */
        val DEFAULT = GitProfileFiles(Path(System.getProperty("user.home"), ".config", "git-config-done-right", "profiles"))

        /** git accepts forward slashes on every platform; backslashes would be treated as escapes. */
        fun gitPath(path: Path): String = path.toAbsolutePath().toString().replace('\\', '/')
    }

    /**
     * `<name-slug>.<short-id>.gitconfig`, e.g. `gitlab.3f2a1c9e.gitconfig`
     */
    fun fileFor(profile: GitProfile): Path = profilesDir.resolve("${slug(profile.name)}.${shortId(profile.id)}.gitconfig")

    private fun shortId(id: String) = id.take(8)

    private fun slug(name: String): String =
        name.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), "-").trim('-').take(40).trimEnd('-').ifEmpty { "profile" }

    /** Short id encoded in a profile file name. */
    private fun shortIdOf(file: Path): String = file.nameWithoutExtension.substringAfterLast('.').take(8)

    fun isOwnedInclude(value: String): Boolean = value.startsWith(gitPath(profilesDir) + "/")

    fun write(profile: GitProfile): Path {
        val file = fileFor(profile)
        writeIfChanged(file, header("profile \"${profile.name}\". Edit it in the IDE settings.") + profile.content.trimEnd() + "\n")
        return file
    }

    /**
     * Rewrites all profile files and deletes the files of removed profiles.
     *
     * When a profile is renamed its file name changes, but repositories of projects that are not open still
     * include the old path (they are re-pointed the next time the project is opened). git silently ignores
     * missing includes, so instead of deleting the old file it is turned into a redirect to the new one.
     */
    fun sync(profiles: List<GitProfile>) {
        val current = profiles.associate { shortId(it.id) to write(it) }
        if (!profilesDir.isDirectory()) return
        Files.list(profilesDir).use { it.toList() }
            .filter { it.extension == "gitconfig" && it !in current.values }
            .forEach { file ->
                val target = current[shortIdOf(file)]
                if (target == null) {
                    file.deleteIfExists()
                } else {
                    writeIfChanged(file, header("redirect after a profile rename.") + "[include]\n\tpath = ${gitPath(target)}\n")
                }
            }
    }

    private fun header(what: String) = "# Managed by Git Config Done Right - $what\n"

    private fun writeIfChanged(file: Path, text: String) {
        if (!file.exists() || file.readText() != text) {
            file.parent.createDirectories()
            file.writeText(text)
        }
    }
}

class ProfileIncludeUpdater(
    private val files: GitProfileFiles,
    private val git: (args: List<String>, okExitCodes: Set<Int>) -> List<String>,
) {
    fun update(include: String?) {
        val current = git(listOf("--local", "--get-all", "include.path"), setOf(0, 1))
            .filter { files.isOwnedInclude(it) }
        if (current == listOfNotNull(include)) return

        for (value in current.distinct()) {
            git(listOf("--local", "--unset-all", "include.path", "^${escapeRegex(value)}$"), setOf(0, 5))
        }
        if (include != null) {
            git(listOf("--local", "--add", "include.path", include), setOf(0))
        }
    }

    companion object {
        /** POSIX extended-regex escaping, as used by `git config` value patterns. */
        fun escapeRegex(s: String) = s.replace(Regex("""[.\[\]{}()\\*+?^$|]"""), """\\$0""")
    }
}
