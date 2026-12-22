package app.pulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class SafeFileTest {

    @get:Rule val dir = TemporaryFolder()

    // File.renameTo doesn't overwrite on Windows, as it does on Android.
    private val move = { from: File, to: File ->
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        true
    }

    @Test fun savesOverTheOldFile() {
        val f = File(dir.root, "a.json")
        f.writeTextAtomically("one", move)
        f.writeTextAtomically("two", move)
        assertEquals("two", f.readText())
    }

    @Test fun aFailedSaveLeavesTheOldFileWhole() {
        val f = File(dir.root, "a.json").apply { writeText("old") }
        runCatching { f.writeTextAtomically("new") { _, _ -> false } }.let { assertEquals(true, it.isFailure) }
        assertEquals("old", f.readText())
    }

    @Test fun anUnreadableFileIsMovedAsideAndNotOverwritten() {
        val f = File(dir.root, "a.json")
        for (broken in listOf("trunc", "trunc-again")) {
            f.writeText(broken)
            assertNull(f.readOrSetAside<String> { error("bad json") })
            assertEquals(false, f.exists())
        }
        assertEquals("trunc", File(dir.root, "a.json.bad").readText())
        assertEquals("trunc-again", File(dir.root, "a.json.bad1").readText())
    }

    @Test fun aMissingFileIsJustEmpty() = assertNull(File(dir.root, "none").readOrSetAside { it })
}
