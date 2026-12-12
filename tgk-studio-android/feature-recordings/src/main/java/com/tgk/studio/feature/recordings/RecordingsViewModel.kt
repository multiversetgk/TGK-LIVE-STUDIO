package com.tgk.studio.feature.recordings

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.recording.RecordingPaths
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RecordingItem(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val durationMs: Long?,
)

data class RecordingsUiState(
    val items: List<RecordingItem> = emptyList(),
    val totalBytes: Long = 0,
    val freeBytes: Long = 0,
    val loading: Boolean = true,
)

@HiltViewModel
class RecordingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(RecordingsUiState())
    val state: StateFlow<RecordingsUiState> = _state.asStateFlow()

    fun recordingsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, RecordingPaths.SUBDIR)
    }

    fun refresh() {
        viewModelScope.launch {
            val ui = withContext(Dispatchers.IO) {
                val dir = recordingsDir()
                val files = dir.listFiles { f -> f.isFile && f.extension.equals(RecordingPaths.FILE_EXTENSION, true) && f.length() > 0 }
                    ?.sortedByDescending { it.lastModified() }
                    .orEmpty()
                val items = files.map { f ->
                    RecordingItem(f, f.name, f.length(), f.lastModified(), readDuration(f))
                }
                RecordingsUiState(
                    items = items,
                    totalBytes = items.sumOf { it.sizeBytes },
                    freeBytes = (if (dir.exists()) dir else context.filesDir).usableSpace,
                    loading = false,
                )
            }
            _state.value = ui
        }
    }

    fun delete(item: RecordingItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { item.file.delete() }
            refresh()
        }
    }

    private fun readDuration(f: File): Long? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Throwable) {
            null
        } finally {
            try { r.release() } catch (_: Throwable) {}
        }
    }
}
