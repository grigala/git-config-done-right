package io.github.grigala

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo

/** Guards against platform APIs we must not use directly; see plugin-verifier-ignored-problems.txt. */
class PluginBytecodeTest {
    /** Runs [block] with the root of the plugin's compiled classes: a directory, or the (instrumented) plugin JAR. */
    private fun <T> withPluginClasses(block: (Path) -> T): T {
        val uri = GitProfile::class.java.getResource("GitProfile.class")!!.toURI()
        return if (uri.scheme == "jar") {
            FileSystems.newFileSystem(uri, emptyMap<String, Any>()).use { block(it.getPath("/")) }
        } else {
            block(Path.of(uri).parent.parent.parent.parent) // strip io/github/grigala/GitProfile.class
        }
    }

    @Test
    fun `plugin classes do not reference com_intellij_dvcs_repo`() {
        val (scanned, offenders) = withPluginClasses { root ->
            val classes = Files.walk(root).use { files -> files.filter { it.extension == "class" }.toList() }
            classes.size to classes
                .filter { String(it.readBytes(), Charsets.ISO_8859_1).contains("com/intellij/dvcs/repo/") }
                .map { it.relativeTo(root).toString() }
        }
        assertTrue("expected to scan the plugin classes, found only $scanned", scanned > 10)
        assertEquals(
            "com.intellij.dvcs.repo is not resolvable for this plugin on IntelliJ 2026.3+; use git4idea.repo APIs instead",
            emptyList<String>(), offenders,
        )
    }
}
