package com.lx3.mfilm.ai

import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.DarkroomDatabaseProvider
import com.lx3.mfilm.settings.DarkroomJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class DarkroomJobStatus { QUEUED, RUNNING, COMPLETED, CANCELLED, FAILED }

@Serializable
data class DarkroomJobRecord(
    val id: String = "job_" + UUID.randomUUID().toString().take(8),
    val sessionId: String = "",
    val title: String,
    val status: DarkroomJobStatus = DarkroomJobStatus.QUEUED,
    val done: Int = 0,
    val total: Int = 0,
    val currentLabel: String = "",
    val summary: String = "",
    val error: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val progress: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    val isActive: Boolean get() = status == DarkroomJobStatus.QUEUED || status == DarkroomJobStatus.RUNNING
}

/**
 * SQLDelight-backed background darkroom task queue shared by Android & Desktop.
 */
class DarkroomJobQueue(context: Context) {
    private val db = DarkroomDatabaseProvider.get(context)
    private val q = db.darkroomQueries
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val runningJobs = ConcurrentHashMap<String, Job>()

    private val _jobs = MutableStateFlow(loadPersisted())
    val jobs: StateFlow<List<DarkroomJobRecord>> = _jobs.asStateFlow()

    private fun loadPersisted(): List<DarkroomJobRecord> {
        val loaded = q.selectAllJobs().executeAsList().mapNotNull { row ->
            runCatching { DarkroomJson.decodeFromString<DarkroomJobRecord>(row.payload_json) }.getOrNull()
        }
        return loaded.map { rec ->
            if (rec.isActive) {
                val fixed = rec.copy(status = DarkroomJobStatus.CANCELLED, currentLabel = "上次退出已暂停")
                q.upsertJob(fixed.id, fixed.sessionId, fixed.status.name, DarkroomJson.encodeToString(fixed), fixed.updatedAtMs)
                fixed
            } else rec
        }
    }

    @Synchronized
    private fun upsertRecord(rec: DarkroomJobRecord) {
        db.transaction {
            q.upsertJob(rec.id, rec.sessionId, rec.status.name, DarkroomJson.encodeToString(rec), rec.updatedAtMs)
            q.deleteOldJobsKeepingLast(20L)
        }
        _jobs.value = q.selectAllJobs().executeAsList().mapNotNull { row ->
            runCatching { DarkroomJson.decodeFromString<DarkroomJobRecord>(row.payload_json) }.getOrNull()
        }
    }

    @Synchronized
    private fun update(id: String, transform: (DarkroomJobRecord) -> DarkroomJobRecord) {
        val cur = _jobs.value.firstOrNull { it.id == id } ?: return
        upsertRecord(transform(cur).copy(updatedAtMs = System.currentTimeMillis()))
    }

    fun enqueue(
        sessionId: String,
        title: String,
        total: Int,
        task: suspend (updateProgress: (done: Int, total: Int, label: String) -> Unit) -> String
    ): String {
        val rec = DarkroomJobRecord(
            sessionId = sessionId,
            title = title.take(32),
            status = DarkroomJobStatus.RUNNING,
            done = 0,
            total = total.coerceAtLeast(0),
            currentLabel = "准备中…"
        )
        upsertRecord(rec)
        val job = scope.launch {
            try {
                val summary = task { done, tot, label ->
                    update(rec.id) { it.copy(done = done, total = tot, currentLabel = label, status = DarkroomJobStatus.RUNNING) }
                }
                update(rec.id) {
                    it.copy(
                        status = DarkroomJobStatus.COMPLETED,
                        done = maxOf(it.done, it.total),
                        currentLabel = "已完成",
                        summary = summary
                    )
                }
            } catch (_: CancellationException) {
                update(rec.id) { it.copy(status = DarkroomJobStatus.CANCELLED, currentLabel = "已取消") }
            } catch (t: Throwable) {
                update(rec.id) {
                    it.copy(
                        status = DarkroomJobStatus.FAILED,
                        currentLabel = "出错",
                        error = t.message ?: "后台任务失败"
                    )
                }
            } finally {
                runningJobs.remove(rec.id)
            }
        }
        runningJobs[rec.id] = job
        return rec.id
    }

    fun cancel(jobId: String) {
        runningJobs.remove(jobId)?.cancel()
        update(jobId) { if (it.isActive) it.copy(status = DarkroomJobStatus.CANCELLED, currentLabel = "已取消") else it }
    }

    @Synchronized
    fun dismissCompleted() {
        q.deleteCompletedJobs()
        _jobs.value = _jobs.value.filter { it.isActive }
    }
}
