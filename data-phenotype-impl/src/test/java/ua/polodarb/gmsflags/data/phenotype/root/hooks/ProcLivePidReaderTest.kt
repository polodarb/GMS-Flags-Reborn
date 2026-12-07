package ua.polodarb.gmsflags.data.phenotype.root.hooks

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class ProcLivePidReaderTest {
    private val proc: File = Files.createTempDirectory("proc").toFile()
    private val owners = mutableMapOf<String, Int>()

    @Test
    fun `finds the main process owned by the target uid`() {
        process(pid = 10, cmdline = "com.example", uid = 10_100)
        process(pid = 11, cmdline = "com.example:remote", uid = 10_100)
        process(pid = 12, cmdline = "com.example", uid = 1_010_100)
        process(pid = 13, cmdline = "com.other", uid = 10_200)

        val result = reader().read(setOf(MainProcess("com.example", 10_100)))

        assertEquals(mapOf(MainProcess("com.example", 10_100) to 10), result)
    }

    @Test
    fun `reports nothing for a target that is not running`() {
        process(pid = 13, cmdline = "com.other", uid = 10_200)

        val result = reader().read(setOf(MainProcess("com.example", 10_100)))

        assertEquals(emptyMap<MainProcess, Int>(), result)
    }

    @Test
    fun `ignores entries that are not processes`() {
        File(proc, "self").mkdirs()
        File(proc, "self/cmdline").writeText("com.example\u0000")
        owners["self"] = 10_100

        val result = reader().read(setOf(MainProcess("com.example", 10_100)))

        assertEquals(emptyMap<MainProcess, Int>(), result)
    }

    private fun reader() = ProcLivePidReader(
        procDirectory = proc,
        ownerUid = { directory -> owners[directory.name] },
    )

    private fun process(pid: Int, cmdline: String, uid: Int) {
        val directory = File(proc, pid.toString()).apply { mkdirs() }
        File(directory, "cmdline").writeBytes((cmdline + "\u0000--flag\u0000").toByteArray())
        owners[pid.toString()] = uid
    }
}
