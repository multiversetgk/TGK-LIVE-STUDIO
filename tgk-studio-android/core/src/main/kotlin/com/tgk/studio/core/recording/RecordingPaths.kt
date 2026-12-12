package com.tgk.studio.core.recording

/**
 * Shared naming for local MP4 recordings so the writer (integrations-rtmp) and the
 * Recordings screen (feature-recordings) agree on where files live without depending on each other.
 * Files live in `<app external files>/Movies/TGK Recordings/` (no storage permission needed).
 */
object RecordingPaths {
    const val SUBDIR = "TGK Recordings"
    const val FILE_PREFIX = "TGK_"
    const val FILE_EXTENSION = "mp4"
    const val ADAPTER_KEY = "local_mp4"
    const val LOCAL_URL = "file://tgk-recordings"
    const val META_PLATFORM = "local_mp4"
    const val META_OUTPUT_DIR = "outputDir"
    const val META_WIDTH = "width"
    const val META_HEIGHT = "height"
}
