package dev.capcap.mobile.core.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.capcap.mobile.AppGraph
import dev.capcap.mobile.CapcutApp
import dev.capcap.mobile.R
import dev.capcap.mobile.core.model.PipelinePlan
import dev.capcap.mobile.core.model.Step
import dev.capcap.mobile.core.model.StepStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val KEY_PROJECT = "project"
private const val KEY_TARGET = "target"
private const val KEY_STEP = "step"
private const val KEY_PERCENT = "percent"
private const val CHANNEL = "pipeline"

data class RunState(
    val active: Boolean = false,
    val waiting: Boolean = false,
    val step: Step? = null,
    val percent: Int? = null
)

class PipelineController(context: Context) {
    private val manager = WorkManager.getInstance(context)

    fun start(projectId: Long, target: Step) {
        val request = OneTimeWorkRequestBuilder<PipelineWorker>()
            .setInputData(workDataOf(KEY_PROJECT to projectId, KEY_TARGET to target.ordinal))
            .build()
        manager.enqueueUniqueWork(name(projectId), ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(projectId: Long) {
        manager.cancelUniqueWork(name(projectId))
    }

    fun observe(projectId: Long): Flow<RunState> =
        manager.getWorkInfosForUniqueWorkFlow(name(projectId)).map { infos ->
            val info = infos.firstOrNull { !it.state.isFinished } ?: return@map RunState()
            val step = info.progress.getInt(KEY_STEP, -1)
            val percent = info.progress.getInt(KEY_PERCENT, -1)
            RunState(
                active = true,
                waiting = info.state != WorkInfo.State.RUNNING,
                step = Step.entries.getOrNull(step),
                percent = percent.takeIf { it >= 0 }
            )
        }

    private fun name(projectId: Long) = "pipeline-$projectId"
}

class PipelineWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val projectId = inputData.getLong(KEY_PROJECT, 0)
    private var lastReport: Pair<Step, Int?>? = null

    override suspend fun doWork(): Result {
        val graph = (applicationContext as CapcutApp).graph
        val target = Step.entries.getOrElse(inputData.getInt(KEY_TARGET, -1)) { Step.EXPORT }
        try {
            setForeground(getForegroundInfo())
        } catch (e: IllegalStateException) {
            Log.w("PipelineWorker", "Running without a foreground notification", e)
        }
        return try {
            runSteps(graph, target)
        } finally {
            // Also removes the progress notification posted when foreground start was refused.
            applicationContext.getSystemService(NotificationManager::class.java).cancel(notificationId())
        }
    }

    // Encoding and speech synthesis are heavy, so projects take turns.
    private suspend fun runSteps(graph: AppGraph, target: Step): Result =
        gate.withLock {
            val project = graph.projects.get(projectId) ?: return@withLock Result.failure()
            graph.projects.update(projectId) { it.copy(states = it.states.settleInterrupted(), error = "") }
            val steps = PipelinePlan.stepsToRun(project.states.settleInterrupted(), project.options, target)
            for (step in steps) {
                report(step, null)
                graph.projects.update(projectId) { it.copy(states = it.states.with(step, StepStatus.RUNNING)) }
                try {
                    graph.steps.run(step, projectId) { report(step, it) }
                    graph.projects.update(projectId) { it.copy(states = it.states.with(step, StepStatus.DONE)) }
                } catch (e: CancellationException) {
                    withContext(NonCancellable) {
                        graph.projects.update(projectId) { it.copy(states = it.states.settleInterrupted()) }
                    }
                    throw e
                } catch (e: Exception) {
                    Log.w("PipelineWorker", "Step ${step.name} failed", e)
                    val message = (e.message ?: e.javaClass.simpleName).take(600)
                    graph.projects.update(projectId) {
                        it.copy(states = it.states.with(step, StepStatus.FAILED), error = "${step.title}: $message")
                    }
                    return@withLock Result.failure()
                }
            }
            Result.success()
        }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = notification("Đang chuẩn bị", null)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId(), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId(), notification)
        }
    }

    @Synchronized
    private fun report(step: Step, percent: Int?) {
        if (lastReport == step to percent) return
        lastReport = step to percent
        setProgressAsync(workDataOf(KEY_STEP to step.ordinal, KEY_PERCENT to (percent ?: -1)))
        val allowed = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            applicationContext, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (allowed && !isStopped) {
            applicationContext.getSystemService(NotificationManager::class.java)
                .notify(notificationId(), notification(step.title, percent))
        }
    }

    private fun notification(title: String, percent: Int?): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Xử lý video", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_work)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent ?: 0, percent == null)
            .addAction(0, "Huỷ", WorkManager.getInstance(applicationContext).createCancelPendingIntent(id))
            .build()
    }

    private fun notificationId() = 1000 + (projectId % 100_000).toInt()

    private companion object {
        val gate = Mutex()
    }
}
