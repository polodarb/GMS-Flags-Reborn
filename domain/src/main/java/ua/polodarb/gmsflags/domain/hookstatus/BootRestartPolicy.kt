package ua.polodarb.gmsflags.domain.hookstatus

import ua.polodarb.gmsflags.domain.apps.XposedScopeStatus

object BootRestartPolicy {
    fun shouldRestart(record: HookDiagnosticRecord, scopeStatus: XposedScopeStatus): Boolean {
        if (scopeStatus != XposedScopeStatus.Included) return false
        if (record.currentOverrideCount == 0 || record.overridesPaused) return false
        if (record.compatibilityWarnings.isNotEmpty()) return false
        val livePid = record.livePid ?: return false
        val session = record.session ?: return false
        if (session.pid != livePid) return true
        return session.state == HookSessionState.Paused ||
            session.loadedOverrideCount != record.currentOverrideCount
    }
}
