package ua.polodarb.gmsflags.data.phenotype.root.hooks

import android.system.Os
import java.io.File

internal data class MainProcess(
    val processName: String,
    val uid: Int,
)

internal fun interface LivePidReader {
    fun read(processes: Set<MainProcess>): Map<MainProcess, Int>
}

internal class ProcLivePidReader(
    private val procDirectory: File = File("/proc"),
    private val ownerUid: (File) -> Int? = { directory ->
        runCatching { Os.stat(directory.path).st_uid }.getOrNull()
    },
) : LivePidReader {
    override fun read(processes: Set<MainProcess>): Map<MainProcess, Int> {
        if (processes.isEmpty()) return emptyMap()
        val wanted = processes.groupBy(MainProcess::processName)
        val found = mutableMapOf<MainProcess, Int>()
        procDirectory.listFiles().orEmpty().forEach { directory ->
            val pid = directory.name.toIntOrNull() ?: return@forEach
            val candidates = wanted[readProcessName(directory) ?: return@forEach] ?: return@forEach
            val uid = ownerUid(directory) ?: return@forEach
            candidates.firstOrNull { it.uid == uid }?.let { process ->
                found.merge(process, pid, ::maxOf)
            }
        }
        return found
    }

    private fun readProcessName(directory: File): String? = runCatching {
        File(directory, "cmdline").readBytes()
            .takeWhile { it != 0.toByte() }
            .toByteArray()
            .decodeToString()
    }.getOrNull()?.takeIf(String::isNotEmpty)
}
