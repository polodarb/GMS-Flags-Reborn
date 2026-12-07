package ua.polodarb.gmsflags

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ua.polodarb.gmsflags.analytics.CrashReporter
import ua.polodarb.gmsflags.domain.error.AppError
import ua.polodarb.gmsflags.domain.hookstatus.RestartStaleHooksAfterBoot

class RestartAttentionHooksWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {
    private val restartStaleHooksAfterBoot: RestartStaleHooksAfterBoot by inject()
    private val crashReporter: CrashReporter by inject()

    override suspend fun doWork(): Result {
        val error = restartStaleHooksAfterBoot().exceptionOrNull() ?: return Result.success()
        if (error !is AppError.RootUnavailable && runAttemptCount < MAX_RETRIES) {
            Log.w(TAG, "Restarting stale hooks after boot failed, retrying", error)
            return Result.retry()
        }
        Log.e(TAG, "Failed to restart stale hooks after boot", error)
        crashReporter.recordException(error)
        return Result.success()
    }

    private companion object {
        const val TAG = "RestartAttentionHooks"
        const val MAX_RETRIES = 2
    }
}
