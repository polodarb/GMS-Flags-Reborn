package ua.polodarb.gmsflags.domain.settings

import kotlinx.coroutines.flow.StateFlow
import ua.polodarb.gmsflags.data.repository.settings.repository.AnalyticsConsentRepository
import ua.polodarb.gmsflags.data.repository.settings.repository.BootRestartSettingsRepository

class ObserveAnalyticsConsentUseCase(
    private val repository: AnalyticsConsentRepository,
) : ObserveAnalyticsConsent {
    override fun invoke(): StateFlow<Boolean> = repository.enabled
}

class SetAnalyticsConsentUseCase(
    private val repository: AnalyticsConsentRepository,
) : SetAnalyticsConsent {
    override fun invoke(enabled: Boolean) = repository.setEnabled(enabled)
}

class ObserveRestartAfterBootUseCase(
    private val repository: BootRestartSettingsRepository,
) : ObserveRestartAfterBoot {
    override fun invoke(): StateFlow<Boolean> = repository.enabled
}

class SetRestartAfterBootUseCase(
    private val repository: BootRestartSettingsRepository,
) : SetRestartAfterBoot {
    override fun invoke(enabled: Boolean) = repository.setEnabled(enabled)
}
