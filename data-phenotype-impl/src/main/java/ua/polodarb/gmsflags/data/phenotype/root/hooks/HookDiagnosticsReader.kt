package ua.polodarb.gmsflags.data.phenotype.root.hooks

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import io.requery.android.database.sqlite.SQLiteDatabase
import java.io.File
import ua.polodarb.gmsflags.data.phenotype.root.diagnostic.PairipCoreDetector
import ua.polodarb.gmsflags.data.phenotype.root.parcel.HookDiagnosticSnapshotParcel
import ua.polodarb.gmsflags.data.phenotype.root.parcel.HookStrategyDiagnosticParcel
import ua.polodarb.xposed.info.HookDiagnosticContract
import ua.polodarb.xposed.info.XposedConstants

internal fun runtimeDirectoryCandidates(dataDirectory: String): List<File> = listOf(
    File(dataDirectory, XposedConstants.XPOSED_DIR),
    File(dataDirectory.replace("/user/", "/user_de/"), XposedConstants.XPOSED_DIR),
).distinctBy(File::getAbsolutePath)

internal class HookDiagnosticsReader(
    private val packageManager: PackageManager,
    private val pairipCoreDetector: PairipCoreDetector = PairipCoreDetector(),
    private val livePidReader: LivePidReader = ProcLivePidReader(),
) {
    fun read(androidPackageNames: List<String>): List<HookDiagnosticSnapshotParcel> {
        val applications = androidPackageNames.distinct().mapNotNull { androidPackageName ->
            runCatching { packageManager.getApplicationInfo(androidPackageName, 0) }.getOrNull()
        }
        val mainProcesses = applications.associateWith { MainProcess(it.packageName, it.uid) }
        val livePids = livePidReader.read(mainProcesses.values.toSet())
        return applications.map { applicationInfo ->
            readTarget(applicationInfo, livePids[mainProcesses.getValue(applicationInfo)])
        }
    }

    private fun readTarget(
        applicationInfo: ApplicationInfo,
        livePid: Int?,
    ): HookDiagnosticSnapshotParcel {
        val androidPackageName = applicationInfo.packageName
        val dataDirectory = applicationInfo.dataDir
        val compatibilityWarnings = buildList {
            if (pairipCoreDetector.isPresent(applicationInfo)) {
                add(HookDiagnosticContract.COMPATIBILITY_WARNING_PAIRIP_CORE)
            }
        }
        val runtimeDirectories = runtimeDirectoryCandidates(dataDirectory)
        val configuredDirectory = runtimeDirectories.first()
        val overrideCount = readOverrideCount(
            File(configuredDirectory, XposedConstants.RUNTIME_OVERRIDES_DB_FILE_NAME)
        )
        val overridesPaused = File(
            configuredDirectory,
            XposedConstants.OVERRIDES_PAUSED_FILE_NAME,
        ).isFile
        val diagnosticsFiles = runtimeDirectories.map { directory ->
            File(directory, XposedConstants.HOOK_DIAGNOSTICS_DB_FILE_NAME)
        }
        val sessionAndFile = diagnosticsFiles
            .mapNotNull { file ->
                readLatestSession(file, androidPackageName, livePid)?.let { it to file }
            }
            .maxWithOrNull(
                compareBy(
                    { (row, _) -> row.processName == androidPackageName },
                    { (row, _) -> livePid != null && row.pid == livePid },
                    { (row, _) -> row.startedAt },
                )
            )

        return if (sessionAndFile == null) {
            HookDiagnosticSnapshotParcel(
                androidPackageName = androidPackageName,
                currentOverrideCount = overrideCount,
                hasSession = false,
                processName = "",
                sessionPid = 0,
                livePid = livePid ?: 0,
                overridesPaused = overridesPaused,
                versionCode = 0,
                startedAt = 0,
                updatedAt = 0,
                loadedOverrideCount = 0,
                state = "",
                error = null,
                strategies = emptyList(),
                compatibilityWarnings = compatibilityWarnings,
            )
        } else {
            val (session, diagnosticsFile) = sessionAndFile
            session.copy(
                androidPackageName = androidPackageName,
                currentOverrideCount = overrideCount,
                strategies = readStrategies(diagnosticsFile, session.sessionId),
            ).toParcel(
                compatibilityWarnings = compatibilityWarnings,
                livePid = livePid,
                overridesPaused = overridesPaused,
            )
        }
    }

    private fun readOverrideCount(file: File): Int = readDatabase(file) { database ->
        database.rawQuery(
            "SELECT COUNT(*) FROM ${XposedConstants.RUNTIME_OVERRIDES_TABLE}",
            null,
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
    } ?: 0

    private fun readLatestSession(
        file: File,
        mainProcessName: String,
        livePid: Int?,
    ): SessionRow? = readDatabase(file) { database ->
        database.rawQuery(
            """
            SELECT session_id, process_name, version_code, started_at, updated_at,
                   override_count, state, error, pid
            FROM ${XposedConstants.HOOK_DIAGNOSTICS_SESSION_TABLE}
            ORDER BY CASE WHEN process_name = ? THEN 0 ELSE 1 END,
                     CASE WHEN pid = ? THEN 0 ELSE 1 END,
                     started_at DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(mainProcessName, (livePid ?: NO_PID).toString()),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            SessionRow(
                sessionId = cursor.getString(0),
                processName = cursor.getString(1),
                versionCode = cursor.getLong(2),
                startedAt = cursor.getLong(3),
                updatedAt = cursor.getLong(4),
                loadedOverrideCount = cursor.getInt(5),
                state = cursor.getString(6),
                error = cursor.getString(7),
                pid = cursor.getInt(8),
            )
        }
    }

    private fun readStrategies(file: File, sessionId: String): List<HookStrategyDiagnosticParcel> =
        readDatabase(file) { database ->
            database.rawQuery(
                """
                SELECT strategy, state, applied_count, consumed_count, message
                FROM ${XposedConstants.HOOK_DIAGNOSTICS_STRATEGY_TABLE}
                WHERE session_id = ?
                ORDER BY strategy ASC
                """.trimIndent(),
                arrayOf(sessionId),
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            HookStrategyDiagnosticParcel(
                                name = cursor.getString(0),
                                state = cursor.getString(1),
                                appliedCount = cursor.getInt(2),
                                consumedCount = cursor.getInt(3),
                                message = cursor.getString(4),
                            )
                        )
                    }
                }
            }
        }.orEmpty()

    private fun <T> readDatabase(file: File, block: (SQLiteDatabase) -> T): T? {
        if (!file.isFile) return null
        return runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use(block)
        }.getOrNull()
    }

    private companion object {
        const val NO_PID = -1
    }

    private data class SessionRow(
        val sessionId: String,
        val androidPackageName: String = "",
        val currentOverrideCount: Int = 0,
        val processName: String,
        val pid: Int,
        val versionCode: Long,
        val startedAt: Long,
        val updatedAt: Long,
        val loadedOverrideCount: Int,
        val state: String,
        val error: String?,
        val strategies: List<HookStrategyDiagnosticParcel> = emptyList(),
    ) {
        fun toParcel(
            compatibilityWarnings: List<String>,
            livePid: Int?,
            overridesPaused: Boolean,
        ) = HookDiagnosticSnapshotParcel(
            androidPackageName = androidPackageName,
            currentOverrideCount = currentOverrideCount,
            hasSession = true,
            processName = processName,
            sessionPid = pid,
            livePid = livePid ?: 0,
            overridesPaused = overridesPaused,
            versionCode = versionCode,
            startedAt = startedAt,
            updatedAt = updatedAt,
            loadedOverrideCount = loadedOverrideCount,
            state = state,
            error = error,
            strategies = strategies,
            compatibilityWarnings = compatibilityWarnings,
        )
    }
}
