package ts.ttsmic;

import de.maxhenkel.voicechat.voice.client.MicrophoneException;
import de.maxhenkel.voicechat.voice.client.microphone.Microphone;

/**
 * Software microphone: mixes the real capture device (if any) with synthesized English speech,
 * paced at exactly 20ms per frame so Simple Voice Chat's encoder sees real-time audio.
 */
public final class TtsMicrophone implements Microphone {
    private static final long PERIOD_NS = 20_000_000L;
    private static volatile TtsMicrophone instance;

    private final Microphone real;
    private long lastReadNs = System.nanoTime();
    private volatile boolean open = true;
    private volatile boolean started = true;

    private TtsMicrophone(Microphone real) {
        this.real = real;
    }

    public static Microphone wrap(Microphone real) {
        TtsMicrophone cur = instance;
        if (cur == null || cur.real != real) {
            cur = new TtsMicrophone(real);
            instance = cur;
        }
        return cur;
    }

    public static TtsMicrophone current() {
        return instance;
    }

    public boolean hasRealMic() {
        return real != null;
    }

    @Override
    public void open() throws MicrophoneException {
        open = true;
    }

    @Override
    public void start() {
        started = true;
        if (real != null) {
            try {
                if (!real.isStarted()) {
                    real.start();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void stop() {
        // keep the pacing loop alive; the real device is left alone
    }

    @Override
    public void close() {
        open = false;
        started = false;
        if (real != null) {
            try {
                real.close();
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public boolean isStarted() {
        return started;
    }

    @Override
    public int available() {
        long now = System.nanoTime();
        if (now - lastReadNs < PERIOD_NS) {
            return 0;
        }
        return Pcm.FRAME;
    }

    @Override
    public short[] read() {
        lastReadNs = System.nanoTime();
        short[] out = new short[Pcm.FRAME];

        if (real != null) {
            try {
                if (!real.isStarted() && real.isOpen()) {
                    real.start();
                }
                if (real.isStarted() && real.available() >= Pcm.FRAME) {
                    short[] r = real.read();
                    if (r != null) {
                        System.arraycopy(r, 0, out, 0, Math.min(r.length, out.length));
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        int rms = Pcm.rms(out);
        int threshold = TtsBridge.userSpeakingRms();
        if (threshold > 0 && rms > threshold) {
            TtsBridge.noteUserVoice();
            return out; // player is talking: postpone the robot
        }

        AudioQueue q = TtsBridge.queue();
        if (q != null) {
            short[] tts = new short[Pcm.FRAME];
            if (q.drain(tts)) {
                for (int i = 0; i < out.length; i++) {
                    int v = out[i] + tts[i];
                    out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
                }
            }
        }
        return out;
    }
}
