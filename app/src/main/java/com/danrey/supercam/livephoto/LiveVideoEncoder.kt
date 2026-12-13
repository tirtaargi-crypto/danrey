package com.danrey.supercam.livephoto

import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/** Meng-encode klip I420 menjadi MP4 H.264 (MediaCodec + MediaMuxer). Rotasi lewat orientation hint. */
object LiveVideoEncoder {

    private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC

    fun encode(clip: LiveClip, out: File): Boolean {
        val w = clip.width
        val h = clip.height
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val format = MediaFormat.createVideoFormat(MIME, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, clip.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec = MediaCodec.createEncoderByType(MIME)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(clip.rotation)

            val info = MediaCodec.BufferInfo()
            var track = -1
            var idx = 0
            var inputDone = false
            var done = false
            val frameSize = w * h * 3 / 2
            while (!done) {
                if (!inputDone) {
                    val ib = codec.dequeueInputBuffer(10_000)
                    if (ib >= 0) {
                        if (idx < clip.frames.size) {
                            val img = codec.getInputImage(ib) ?: return false
                            fill(img, clip.frames[idx], w, h)
                            codec.queueInputBuffer(ib, 0, frameSize, idx * 1_000_000L / clip.fps, 0)
                            idx++
                        } else {
                            codec.queueInputBuffer(
                                ib, 0, 0, idx * 1_000_000L / clip.fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        }
                    }
                }
                val ob = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start(); muxerStarted = true
                    }
                    ob >= 0 -> {
                        val buf = codec.getOutputBuffer(ob)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (buf != null && info.size > 0 && muxerStarted) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(ob, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                    }
                }
            }
            return muxerStarted
        } catch (e: Exception) {
            return false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun fill(img: Image, src: ByteArray, w: Int, h: Int) {
        copyPlane(img.planes[0], src, 0, w, h)
        copyPlane(img.planes[1], src, w * h, w / 2, h / 2)
        copyPlane(img.planes[2], src, w * h + (w / 2) * (h / 2), w / 2, h / 2)
    }

    private fun copyPlane(plane: Image.Plane, src: ByteArray, off: Int, pw: Int, ph: Int) {
        val buf = plane.buffer
        val rs = plane.rowStride
        val ps = plane.pixelStride
        if (ps == 1) {
            for (r in 0 until ph) {
                buf.position(r * rs)
                buf.put(src, off + r * pw, pw)
            }
        } else {
            for (r in 0 until ph) for (c in 0 until pw) buf.put(r * rs + c * ps, src[off + r * pw + c])
        }
    }
}
