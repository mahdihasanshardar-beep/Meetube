package com.example.data

import android.content.Context
import android.os.Environment
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.MediaDao
import com.example.model.DownloadProgress
import com.example.model.DownloadStatus
import com.example.model.MediaEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class MediaDownloadManager(
    private val context: Context,
    private val mediaDao: MediaDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _progressMap = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val progressMap: StateFlow<Map<String, DownloadProgress>> = _progressMap.asStateFlow()

    fun startDownload(entry: MediaEntry) {
        if (activeJobs.containsKey(entry.id)) return
        if (entry.streamUrl.startsWith("content://") || entry.streamUrl.startsWith("file://")) {
            return
        }
        if (entry.youtubeVideoId != null) {
            _progressMap.update {
                it + (entry.id to DownloadProgress(
                    mediaId = entry.id,
                    status = DownloadStatus.FAILED,
                    errorMessage = "YouTube streams play online. Paste a direct MP4/MP3 URL to download offline."
                ))
            }
            return
        }
        if (entry.isHls || entry.streamUrl.contains(".m3u8", ignoreCase = true)) {
            _progressMap.update {
                it + (entry.id to DownloadProgress(
                    mediaId = entry.id,
                    status = DownloadStatus.FAILED,
                    errorMessage = "HLS live streams cannot be saved as single MP4 files."
                ))
            }
            return
        }

        val job = scope.launch {
            val downloadsDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                "MuTubeDownloads"
            ).apply { mkdirs() }

            val extension = when {
                entry.streamUrl.contains(".mp3", ignoreCase = true) -> "mp3"
                entry.streamUrl.contains(".m4a", ignoreCase = true) -> "m4a"
                entry.streamUrl.contains(".webm", ignoreCase = true) -> "webm"
                else -> "mp4"
            }
            val safeId = entry.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val tempFile = File(downloadsDir, "$safeId.$extension.part")
            val targetFile = File(downloadsDir, "$safeId.$extension")

            _progressMap.update {
                it + (entry.id to DownloadProgress(
                    mediaId = entry.id,
                    status = DownloadStatus.DOWNLOADING,
                    progress = 0f
                ))
            }

            try {
                val request = Request.Builder().url(entry.streamUrl).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response")
                    val totalBytes = body.contentLength()
                    var downloaded = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var lastEmitTime = 0L
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= 150L || (totalBytes > 0 && downloaded >= totalBytes)) {
                                    lastEmitTime = now
                                    val fraction = if (totalBytes > 0) {
                                        (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        0.35f
                                    }
                                    _progressMap.update {
                                        it + (entry.id to DownloadProgress(
                                            mediaId = entry.id,
                                            status = DownloadStatus.DOWNLOADING,
                                            progress = fraction,
                                            bytesDownloaded = downloaded,
                                            totalBytes = totalBytes
                                        ))
                                    }
                                }
                            }
                        }
                    }

                    if (!isActive) {
                        tempFile.delete()
                        return@launch
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }

                    val finalSize = targetFile.length()
                    mediaDao.upsertDownload(
                        DownloadedMediaEntity(
                            mediaId = entry.id,
                            title = entry.title,
                            channelName = entry.channelName,
                            category = entry.category,
                            mediaType = entry.mediaType.name,
                            streamUrl = entry.streamUrl,
                            thumbnailUrl = entry.thumbnailUrl,
                            localFilePath = targetFile.absolutePath,
                            durationLabel = entry.durationLabel,
                            durationSeconds = entry.durationSeconds,
                            fileSizeBytes = finalSize
                        )
                    )

                    _progressMap.update {
                        it + (entry.id to DownloadProgress(
                            mediaId = entry.id,
                            status = DownloadStatus.COMPLETED,
                            progress = 1f,
                            bytesDownloaded = finalSize,
                            totalBytes = finalSize
                        ))
                    }
                }
            } catch (e: Exception) {
                tempFile.delete()
                _progressMap.update {
                    it + (entry.id to DownloadProgress(
                        mediaId = entry.id,
                        status = DownloadStatus.FAILED,
                        errorMessage = e.localizedMessage ?: "Download failed"
                    ))
                }
            } finally {
                activeJobs.remove(entry.id)
            }
        }
        activeJobs[entry.id] = job
    }

    fun cancelDownload(mediaId: String) {
        activeJobs.remove(mediaId)?.cancel()
        _progressMap.update { it - mediaId }
    }

    suspend fun removeDownloadedMedia(entity: DownloadedMediaEntity) {
        activeJobs.remove(entity.mediaId)?.cancel()
        File(entity.localFilePath).delete()
        mediaDao.deleteDownload(entity.mediaId)
        _progressMap.update { it - entity.mediaId }
    }
}
