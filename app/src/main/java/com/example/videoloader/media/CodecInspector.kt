package com.example.videoloader.media

import android.media.MediaExtractor
import android.media.MediaFormat

enum class Mp4Compatibility {
    COMPATIBLE,
    REMUX_AUDIO_ONLY,
    FULL_REENCODE
}

object CodecInspector {
    fun inspectForWhatsApp(filePath: String): Mp4Compatibility {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(filePath)
            var hasVideo = false
            var videoOk = true
            var audioOk = true

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase().orEmpty()
                if (mime.startsWith("video/")) {
                    hasVideo = true
                    videoOk = videoOk && (mime == MediaFormat.MIMETYPE_VIDEO_AVC)
                } else if (mime.startsWith("audio/")) {
                    audioOk = audioOk && (mime == MediaFormat.MIMETYPE_AUDIO_AAC)
                }
            }

            when {
                !hasVideo -> Mp4Compatibility.FULL_REENCODE
                videoOk && audioOk -> Mp4Compatibility.COMPATIBLE
                videoOk && !audioOk -> Mp4Compatibility.REMUX_AUDIO_ONLY
                else -> Mp4Compatibility.FULL_REENCODE
            }
        } catch (_: Exception) {
            Mp4Compatibility.FULL_REENCODE
        } finally {
            extractor.release()
        }
    }
}