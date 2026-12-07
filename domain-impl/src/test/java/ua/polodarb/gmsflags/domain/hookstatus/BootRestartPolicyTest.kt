package ua.polodarb.gmsflags.domain.hookstatus

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.polodarb.gmsflags.domain.apps.XposedScopeStatus

class BootRestartPolicyTest {
    @Test
    fun `restarts a running target whose live session loaded a stale override count`() {
        assertTrue(shouldRestart(record(session = session(pid = LIVE_PID, loaded = 0))))
    }

    @Test
    fun `restarts a running target the hook has not reached since it started`() {
        assertTrue(shouldRestart(record(session = session(pid = PREVIOUS_PID, loaded = 3))))
    }

    @Test
    fun `restarts a running target whose live session started while overrides were paused`() {
        assertTrue(
            shouldRestart(
                record(session = session(pid = LIVE_PID, loaded = 3, state = HookSessionState.Paused))
            )
        )
    }

    @Test
    fun `leaves a running target whose live session is up to date`() {
        assertFalse(shouldRestart(record(session = session(pid = LIVE_PID, loaded = 3))))
    }

    @Test
    fun `leaves a target that is not running`() {
        assertFalse(
            shouldRestart(record(livePid = null, session = session(pid = PREVIOUS_PID, loaded = 0)))
        )
    }

    @Test
    fun `leaves a target the hook has never reached`() {
        assertFalse(shouldRestart(record(session = null)))
    }

    @Test
    fun `leaves a target without overrides`() {
        assertFalse(
            shouldRestart(record(overrides = 0, session = session(pid = LIVE_PID, loaded = 3)))
        )
    }

    @Test
    fun `leaves a target whose overrides are paused`() {
        assertFalse(
            shouldRestart(record(paused = true, session = session(pid = LIVE_PID, loaded = 0)))
        )
    }

    @Test
    fun `leaves a target with a compatibility warning`() {
        assertFalse(
            shouldRestart(
                record(
                    session = session(pid = LIVE_PID, loaded = 0),
                    warnings = setOf(HookCompatibilityWarning.PairipCore),
                )
            )
        )
    }

    @Test
    fun `leaves a target outside the module scope`() {
        val record = record(session = session(pid = LIVE_PID, loaded = 0))
        assertFalse(BootRestartPolicy.shouldRestart(record, XposedScopeStatus.Excluded))
        assertFalse(BootRestartPolicy.shouldRestart(record, XposedScopeStatus.Unknown))
    }

    private fun shouldRestart(record: HookDiagnosticRecord) =
        BootRestartPolicy.shouldRestart(record, XposedScopeStatus.Included)

    private fun record(
        overrides: Int = 3,
        livePid: Int? = LIVE_PID,
        paused: Boolean = false,
        session: HookSession?,
        warnings: Set<HookCompatibilityWarning> = emptySet(),
    ) = HookDiagnosticRecord(
        androidPackageName = PACKAGE,
        currentOverrideCount = overrides,
        session = session,
        compatibilityWarnings = warnings,
        livePid = livePid,
        overridesPaused = paused,
    )

    private fun session(
        pid: Int,
        loaded: Int,
        state: HookSessionState = HookSessionState.Installed,
    ) = HookSession(
        processName = PACKAGE,
        versionCode = 1,
        startedAt = 1,
        updatedAt = 1,
        loadedOverrideCount = loaded,
        state = state,
        pid = pid,
    )

    private companion object {
        const val PACKAGE = "com.example.target"
        const val LIVE_PID = 4242
        const val PREVIOUS_PID = 1717
    }
}
