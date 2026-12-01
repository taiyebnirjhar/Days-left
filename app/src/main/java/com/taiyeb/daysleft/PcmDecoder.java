package com.taiyeb.daysleft;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Decodes a stretch of an audio file (OGG, MP3, M4A...) to interleaved stereo 16-bit at a fixed sample rate. */
final class PcmDecoder {
    private PcmDecoder() {}

    /** The stretch [startSec, startSec + lenSec) of the file as stereo at outSr; shorter if the file ends first. */
    static short[] decode(String path, double startSec, double lenSec, int outSr) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(path);
            int track = -1; MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new IllegalStateException("no audio track in " + path);
            ex.selectTrack(track);
            final long startUs = (long) (startSec * 1e6);
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            int srcSr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            final long needFrames = (long) (lenSec * srcSr);
            short[] buf = new short[(int) Math.min(Integer.MAX_VALUE / 4, (needFrames + srcSr) * ch)];
            long got = 0;                      // frames collected
            boolean inDone = false, outDone = false;
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            while (!outDone && got < needFrames) {
                if (!inDone) {
                    int ii = dec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = dec.getInputBuffer(ii);
                        int n = ex.readSampleData(ib, 0);
                        if (n < 0) { dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0); ex.advance(); }
                    }
                }
                int oi = dec.dequeueOutputBuffer(bi, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    srcSr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (oi >= 0) {
                    if (bi.size > 0) {
                        ByteBuffer ob = dec.getOutputBuffer(oi);
                        ob.position(bi.offset); ob.limit(bi.offset + bi.size);
                        java.nio.ShortBuffer sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer();
                        int frames = sb.remaining() / ch;
                        long skip = 0;
                        long ptsUs = bi.presentationTimeUs;
                        if (ptsUs < startUs) skip = Math.min(frames, (long) ((startUs - ptsUs) * (double) srcSr / 1e6));
                        long take = Math.min(frames - skip, needFrames - got);
                        if (take > 0) {
                            sb.position((int) (skip * ch));
                            sb.get(buf, (int) (got * ch), (int) (take * ch));
                            got += take;
                        }
                    }
                    dec.releaseOutputBuffer(oi, false);
                    if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            return toStereo(buf, (int) got, ch, srcSr, outSr);
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) {}
            ex.release();
        }
    }

    /** Any channel count to stereo, any rate to outSr (linear interpolation: enough for nature sounds). */
    static short[] toStereo(short[] in, int frames, int ch, int srcSr, int outSr) {
        int outFrames = srcSr == outSr ? frames : (int) ((long) frames * outSr / srcSr);
        short[] out = new short[outFrames * 2];
        double step = srcSr / (double) outSr;
        for (int i = 0; i < outFrames; i++) {
            double p = i * step;
            int k = (int) p; double f = p - k;
            int k2 = Math.min(frames - 1, k + 1);
            for (int c = 0; c < 2; c++) {
                int cc = ch == 1 ? 0 : Math.min(c, ch - 1);
                double a = in[k * ch + cc], b = in[k2 * ch + cc];
                out[i * 2 + c] = (short) Math.round(a + (b - a) * f);
            }
        }
        return out;
    }
}
