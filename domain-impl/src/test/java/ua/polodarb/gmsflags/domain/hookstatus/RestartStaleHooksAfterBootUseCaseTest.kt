package ua.polodarb.gmsflags.domain.hookstatus

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.polodarb.gmsflags.data.repository.apps.repository.SupportedApplicationsRepository
import ua.polodarb.gmsflags.data.repository.hookstatus.repository.HookStatusRepository
import ua.polodarb.gmsflags.data.repository.settings.repository.BootRestartSettingsRepository
import ua.polodarb.gmsflags.domain.apps.SupportedApplication
import ua.polodarb.gmsflags.domain.apps.XposedScopeStatus
import ua.polodarb.gmsflags.domain.error.AppError

class RestartStaleHooksAfterBootUseCaseTest {
    @Test
    fun `restarts only the targets the policy selects`() = runBlocking {
        val hooks = FakeHookStatusRepository(
            listOf(staleRecord(STALE), freshRecord(FRESH))
        )

        val result = useCase(applications = listOf(app(STALE), app(FRESH)), hooks = hooks)()

        assertTrue(result.isSuccess)
        assertEquals(listOf(STALE), hooks.restarted)
    }

    @Test
    fun `does nothing when the setting is off`() = runBlocking {
        val hooks = FakeHookStatusRepository(listOf(staleRecord(STALE)))

        useCase(enabled = false, applications = listOf(app(STALE)), hooks = hooks)()

        assertEquals(emptyList<String>(), hooks.restarted)
    }

    @Test
    fun `skips unsupported and pairip targets`() = runBlocking {
        val hooks = FakeHookStatusRepository(listOf(staleRecord(STALE), staleRecord(FRESH)))

        useCase(
            applications = listOf(
                app(STALE).copy(disabledFromVersion = 1),
                app(FRESH).copy(pairipIncompatible = true),
            ),
            hooks = hooks,
        )()

        assertEquals(emptyList<String>(), hooks.restarted)
    }

    @Test
    fun `keeps restarting the rest and reports the failure when one restart fails`() = runBlocking {
        val hooks = FakeHookStatusRepository(
            records = listOf(staleRecord(STALE), staleRecord(FRESH)),
            failing = setOf(STALE),
        )

        val result = useCase(applications = listOf(app(STALE), app(FRESH)), hooks = hooks)()

        assertTrue(result.isFailure)
        assertEquals(listOf(STALE, FRESH), hooks.restarted)
    }

    @Test
    fun `reports a diagnostics failure without restarting anything`() = runBlocking {
        val hooks = FakeHookStatusRepository(emptyList(), readFailure = AppError.RootServiceUnavailable())

        val result = useCase(applications = listOf(app(STALE)), hooks = hooks)()

        assertTrue(result.exceptionOrNull() is AppError.RootServiceUnavailable)
        assertEquals(emptyList<String>(), hooks.restarted)
    }

    private fun useCase(
        enabled: Boolean = true,
        applications: List<SupportedApplication>,
        hooks: FakeHookStatusRepository,
    ) = RestartStaleHooksAfterBootUseCase(
        settingsRepository = FakeSettingsRepository(enabled),
        applicationsRepository = FakeApplicationsRepository(applications),
        hookStatusRepository = hooks,
    )

    private fun app(packageName: String) = SupportedApplication(
        androidPackageName = packageName,
        flagPackages = emptyList(),
        name = packageName,
        versionName = null,
        versionCode = 1,
        lastUpdateTime = 0,
        xposedScopeStatus = XposedScopeStatus.Included,
    )

    private fun staleRecord(packageName: String) = record(packageName, loaded = 0)

    private fun freshRecord(packageName: String) = record(packageName, loaded = 2)

    private fun record(packageName: String, loaded: Int) = HookDiagnosticRecord(
        androidPackageName = packageName,
        currentOverrideCount = 2,
        livePid = 100,
        session = HookSession(
            processName = packageName,
            versionCode = 1,
            startedAt = 1,
            updatedAt = 1,
            loadedOverrideCount = loaded,
            state = HookSessionState.Installed,
            pid = 100,
        ),
    )

    private class FakeSettingsRepository(enabled: Boolean) : BootRestartSettingsRepository {
        override val enabled = MutableStateFlow(enabled)
        override fun setEnabled(enabled: Boolean) {
            this.enabled.value = enabled
        }
    }

    private class FakeApplicationsRepository(
        private val applications: List<SupportedApplication>,
    ) : SupportedApplicationsRepository {
        override suspend fun getApplications() = Result.success(applications)
    }

    private class FakeHookStatusRepository(
        private val records: List<HookDiagnosticRecord>,
        private val failing: Set<String> = emptySet(),
        private val readFailure: Throwable? = null,
    ) : HookStatusRepository {
        val restarted = mutableListOf<String>()

        override suspend fun readDiagnostics(androidPackageNames: List<String>) =
            readFailure?.let { Result.failure(it) } ?: Result.success(records)

        override suspend fun restart(androidPackageName: String): Result<Unit> {
            restarted += androidPackageName
            return if (androidPackageName in failing) {
                Result.failure(AppError.SystemDataUnavailable())
            } else {
                Result.success(Unit)
            }
        }
    }

    private companion object {
        const val STALE = "com.example.stale"
        const val FRESH = "com.example.fresh"
    }
}
