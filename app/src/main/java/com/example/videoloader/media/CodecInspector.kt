package com.example.videoloader.media

import android.media.MediaExtractor
import android.media.MediaFormat

object CodecInspector {
    fun isWhatsAppCompatibleMp4(filePath: String): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(filePath)
            var videoOk = true
            var audioOk = true

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)?.lowercase().orEmpty()
                if (mime.startsWith("video/")) {
                    videoOk = (mime == MediaFormat.MIMETYPE_VIDEO_AVC)
                } else if (mime.startsWith("audio/")) {
                    audioOk = (mime == MediaFormat.MIMETYPE_AUDIO_AAC || mime == MediaFormat.MIMETYPE_AUDIO_MPEG)
                }
            }
            videoOk && audioOk
        } catch (_: Exception) {
            false
        } finally {
            extractor.release()
        }
    }
}