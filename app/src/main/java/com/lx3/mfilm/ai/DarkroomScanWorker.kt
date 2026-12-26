package com.lx3.mfilm.ai

import android.content.Context
import android.graphics.BitmapFactory
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lx3.mfilm.nativebridge.YuNetFaceDetector
import com.lx3.mfilm.nativebridge.YuNetModelStore
import com.lx3.mfilm.settings.PhotoCatalogStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android-only Jetpack WorkManager worker for OS-managed resilient background photo analysis.
 * Persists computed OpenCV + YuNet metrics into the unified SQLDelight `photo_metric` table
 * (fixing the P0 bug where scanned metrics were previously discarded on completion).
 */
class DarkroomScanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val paths = inputData.getStringArray(KEY_PATHS).orEmpty()
        if (paths.isEmpty()) return@withContext Result.success(workDataOf(KEY_DONE to 0, KEY_TOTAL to 0))
        val yunetPath = YuNetModelStore.ensureModelPath(applicationContext)
        val catalogStore = PhotoCatalogStore(applicationContext)
        val collected = ArrayList<PhotoMetrics>(paths.size)

        var scanned = 0
        var faces = 0
        var blurry = 0
        for ((idx, path) in paths.withIndex()) {
            if (isStopped) {
                catalogStore.saveMetrics(collected)
                return@withContext Result.failure()
            }
            val f = File(path)
            if (f.isFile) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    var sample = 1
                    while (maxOf(opts.outWidth, opts.outHeight) / sample > 640) sample *= 2
                    val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                    if (bmp != null) {
                        try {
                            val dets = yunetPath?.let { YuNetFaceDetector.detect(it, bmp, maxDim = 640) }.orEmpty()
                            val m = PhotoAnalyzer.analyzeBitmap(
                                f.absolutePath.lowercase(), f.name, f.lastModified(), bmp,
                                face = dets.firstOrNull()?.toFallbackFaceRegion(bmp.width, bmp.height),
                                detectedFaceCount = dets.size
                            )
                            if (m.metricsValid) {
                                collected += m
                                scanned++
                                if (m.faceCount > 0) faces++
                                if (m.isBlurry) blurry++
                            }
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
            setProgress(workDataOf(KEY_DONE to (idx + 1), KEY_TOTAL to paths.size))
        }
        // Persist all real metrics into SQLite so UI/AI/batch-planner reuse them directly.
        catalogStore.saveMetrics(collected)
        Result.success(workDataOf(KEY_SUMMARY to "后台已完成 $scanned/${paths.size} 张体检并落库 · 人像 $faces 张 · 虚焦 $blurry 张"))
    }

    companion object {
        const val UNIQUE_WORK_NAME = "ccd_film_background_scan"
        const val KEY_PATHS = "paths"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_SUMMARY = "summary"

        fun enqueue(context: Context, paths: List<String>) {
            val clean = paths.filter { it.isNotBlank() }.take(80)
            if (clean.isEmpty()) return
            val req = androidx.work.OneTimeWorkRequestBuilder<DarkroomScanWorker>()
                .setInputData(workDataOf(KEY_PATHS to clean.toTypedArray()))
                .build()
            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                androidx.work.ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
