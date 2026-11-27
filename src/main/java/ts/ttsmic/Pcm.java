package ts.ttsmic;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** WAV -> 48kHz mono 16-bit PCM, normalization, envelope, framing. Pure JDK. */
public final class Pcm {
    public static final int SAMPLE_RATE = 48000;
    public static final int FRAME = 960; // 20ms @ 48kHz

    private Pcm() {
    }

    public static short[] readWavTo48kMono(File wav) throws Exception {
        short[] mono;
        int srcRate;
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(wav)) {
            AudioFormat f = ais.getFormat();
            srcRate = (int) Math.round(f.getSampleRate());
            int channels = f.getChannels();
            int frameSize = f.getFrameSize();
            byte[] bytes = ais.readAllBytes();
            int bytesPerSample = frameSize / Math.max(1, channels);
            int total = bytes.length / Math.max(1, bytesPerSample * channels);
            mono = new short[total];
            for (int i = 0; i < total; i++) {
                long acc = 0;
                for (int c = 0; c < channels; c++) {
                    int off = i * frameSize + c * bytesPerSample;
                    acc += readSample(bytes, off, bytesPerSample, f.isBigEndian());
                }
                mono[i] = (short) (acc / channels);
            }
        }
        if (srcRate != SAMPLE_RATE) {
            mono = resample(mono, srcRate, SAMPLE_RATE);
        }
        return mono;
    }

    private static int readSample(byte[] b, int off, int size, boolean bigEndian) {
        if (off + size > b.length) {
            return 0;
        }
        if (size == 1) {
            return ((b[off] & 0xFF) - 128) << 8;
        }
        if (size == 2) {
            int lo = bigEndian ? b[off + 1] & 0xFF : b[off] & 0xFF;
            int hi = bigEndian ? b[off] & 0xFF : b[off + 1] & 0xFF;
            return (short) ((hi << 8) | lo);
        }
        if (size == 3) {
            int v = bigEndian
                    ? ((b[off] & 0xFF) << 16) | ((b[off + 1] & 0xFF) << 8) | (b[off + 2] & 0xFF)
                    : ((b[off + 2] & 0xFF) << 16) | ((b[off + 1] & 0xFF) << 8) | (b[off] & 0xFF);
            return v >> 8;
        }
        if (size == 4) {
            int v = bigEndian
                    ? ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16) | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF)
                    : ((b[off + 3] & 0xFF) << 24) | ((b[off + 2] & 0xFF) << 16) | ((b[off + 1] & 0xFF) << 8) | (b[off] & 0xFF);
            return v >> 16;
        }
        return 0;
    }

    /** Linear interpolation; fine for speech upsampling. */
    public static short[] resample(short[] in, int srcRate, int dstRate) {
        if (in.length == 0) {
            return in;
        }
        double ratio = (double) dstRate / (double) srcRate;
        int outLen = (int) Math.floor(in.length * ratio);
        short[] out = new short[outLen];
        for (int i = 0; i < outLen; i++) {
            double pos = i / ratio;
            int i0 = (int) Math.floor(pos);
            int i1 = Math.min(i0 + 1, in.length - 1);
            double frac = pos - i0;
            double v = in[Math.min(i0, in.length - 1)] * (1.0 - frac) + in[i1] * frac;
            out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
        }
        return out;
    }

    public static void normalize(short[] pcm, double targetPeak) {
        int peak = 0;
        for (short s : pcm) {
            peak = Math.max(peak, Math.abs(s));
        }
        if (peak < 32) {
            return;
        }
        double gain = (targetPeak * 32767.0) / peak;
        if (gain > 8.0) {
            gain = 8.0;
        }
        for (int i = 0; i < pcm.length; i++) {
            long v = Math.round(pcm[i] * gain);
            pcm[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
        }
    }

    public static short[] withEnvelope(short[] pcm, int leadMs, int tailMs) {
        int lead = SAMPLE_RATE * leadMs / 1000;
        int tail = SAMPLE_RATE * tailMs / 1000;
        short[] out = new short[lead + pcm.length + tail];
        System.arraycopy(pcm, 0, out, lead, pcm.length);
        return out;
    }

    public static List<short[]> toFrames(short[] pcm) {
        List<short[]> frames = new ArrayList<>(pcm.length / FRAME + 1);
        int off = 0;
        while (off < pcm.length) {
            short[] f = new short[FRAME];
            int n = Math.min(FRAME, pcm.length - off);
            System.arraycopy(pcm, off, f, 0, n);
            frames.add(f);
            off += FRAME;
        }
        return frames;
    }

    public static int rms(short[] buf) {
        long acc = 0;
        for (short s : buf) {
            acc += (long) s * s;
        }
        return (int) Math.sqrt((double) acc / Math.max(1, buf.length));
    }
}
