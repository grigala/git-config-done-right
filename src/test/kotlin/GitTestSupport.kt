package io.github.grigala

import org.junit.Assume
import java.nio.file.Path
import java.util.concurrent.TimeUnit

object TestGit {
    val available: Boolean by lazy { runCatching { run(Path.of("."), listOf("--version")).exitCode == 0 }.getOrDefault(false) }

    fun assumeAvailable() = Assume.assumeTrue("git executable not found on PATH", available)

    data class Result(val exitCode: Int, val stdout: List<String>, val stderr: String)

    fun run(dir: Path, args: List<String>): Result {
        val process = ProcessBuilder(listOf("git") + args)
            .directory(dir.toFile())
            .apply {
                environment()["GIT_CONFIG_GLOBAL"] = dir.resolve(".no-global-gitconfig").toString()
                environment()["GIT_CONFIG_NOSYSTEM"] = "1"
            }
            .start()
        val stdout = process.inputStream.bufferedReader().readLines()
        val stderr = process.errorStream.bufferedReader().readText()
        check(process.waitFor(30, TimeUnit.SECONDS)) { "git ${args.joinToString(" ")} timed out" }
        return Result(process.exitValue(), stdout, stderr)
    }

    fun init(dir: Path): Path {
        dir.toFile().mkdirs()
        check(run(dir, listOf("init", "-q")).exitCode == 0)
        return dir
    }

    /** `git config <args>` as expected by [ProfileIncludeUpdater]; records every invocation in [log]. */
    fun configRunner(repo: Path, log: MutableList<List<String>> = mutableListOf()) =
        { args: List<String>, ok: Set<Int> ->
            log += args
            val result = run(repo, listOf("config") + args)
            check(result.exitCode in ok) { "git config $args exited with ${result.exitCode}: ${result.stderr}" }
            result.stdout
        }

    /** Effective value as git itself resolves it (including includes), or null if unset. */
    fun get(repo: Path, key: String): String? =
        run(repo, listOf("config", "--get", key)).takeIf { it.exitCode == 0 }?.stdout?.single()

    fun localIncludes(repo: Path): List<String> =
        run(repo, listOf("config", "--local", "--get-all", "include.path")).stdout
}
