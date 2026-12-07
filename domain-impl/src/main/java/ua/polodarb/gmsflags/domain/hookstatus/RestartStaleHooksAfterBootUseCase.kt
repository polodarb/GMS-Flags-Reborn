package ua.polodarb.gmsflags.domain.hookstatus

import ua.polodarb.gmsflags.data.repository.apps.repository.SupportedApplicationsRepository
import ua.polodarb.gmsflags.data.repository.hookstatus.repository.HookStatusRepository
import ua.polodarb.gmsflags.data.repository.settings.repository.BootRestartSettingsRepository

internal class RestartStaleHooksAfterBootUseCase(
    private val settingsRepository: BootRestartSettingsRepository,
    private val applicationsRepository: SupportedApplicationsRepository,
    private val hookStatusRepository: HookStatusRepository,
) : RestartStaleHooksAfterBoot {
    override suspend fun invoke(): Result<Unit> = runCatching {
        if (!settingsRepository.enabled.value) return@runCatching
        val applications = applicationsRepository.getApplications().getOrThrow()
        val records = hookStatusRepository.readDiagnostics(
            applications.map { it.androidPackageName }
        ).getOrThrow().associateBy(HookDiagnosticRecord::androidPackageName)

        val failures = applications
            .filter { application ->
                if (application.isUnsupported || application.pairipIncompatible) return@filter false
                val record = records[application.androidPackageName] ?: return@filter false
                BootRestartPolicy.shouldRestart(record, application.xposedScopeStatus)
            }
            .mapNotNull { application ->
                hookStatusRepository.restart(application.androidPackageName).exceptionOrNull()
            }
        failures.firstOrNull()?.let { throw it }
    }
}
