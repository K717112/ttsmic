package ts.ttsmic;

import java.util.ArrayDeque;
import java.util.Collection;

/** FIFO of 20ms 48kHz mono frames produced by the TTS worker, drained by TtsMicrophone. */
public final class AudioQueue {
    private final ArrayDeque<short[]> frames = new ArrayDeque<>();
    private volatile String currentText = "";

    public synchronized void pushAll(Collection<short[]> blocks, String text) {
        frames.addAll(blocks);
        currentText = text == null ? "" : text;
    }

    /** @return true when TTS data was copied into out (otherwise out is untouched). */
    public synchronized boolean drain(short[] out) {
        if (frames.isEmpty()) {
            return false;
        }
        short[] f = frames.poll();
        int n = Math.min(out.length, f.length);
        System.arraycopy(f, 0, out, 0, n);
        return true;
    }

    public synchronized boolean hasData() {
        return !frames.isEmpty();
    }

    public synchronized int pendingFrames() {
        return frames.size();
    }

    public synchronized void clear() {
        frames.clear();
    }

    public String currentText() {
        return currentText;
    }
}
