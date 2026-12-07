package ua.polodarb.gmsflags.data.repository.settings.repository

import kotlinx.coroutines.flow.StateFlow

interface BootRestartSettingsRepository {
    val enabled: StateFlow<Boolean>
    fun setEnabled(enabled: Boolean)
}
