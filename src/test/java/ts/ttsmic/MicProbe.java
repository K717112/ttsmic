package ts.ttsmic;

import java.util.ArrayList;
import java.util.List;

/** Simulates Simple Voice Chat's capture loop against the software microphone. No Minecraft. */
public final class MicProbe {
    public static void main(String[] args) throws Exception {
        AudioQueue q = new AudioQueue();
        List<short[]> frames = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            short[] f = new short[Pcm.FRAME];
            java.util.Arrays.fill(f, (short) 6000);
            frames.add(f);
        }
        q.pushAll(frames, "probe");

        TtsBridge.init(true, 1000, 500, q);

        var mic = TtsMicrophone.wrap(null);
        int ok = 0;
        long t0 = System.nanoTime();
        int read = 0;
        while (read < 10 && (System.nanoTime() - t0) < 2_000_000_000L) {
            if (mic.available() < Pcm.FRAME) {
                Thread.sleep(2);
                continue;
            }
            short[] out = mic.read();
            if (out.length != Pcm.FRAME) {
                System.out.println("FAIL frame length " + out.length);
                break;
            }
            if (out[100] == 6000) {
                ok++;
            }
            read++;
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        System.out.println("frames delivered=" + read + " correct=" + ok + " elapsed=" + elapsedMs + "ms (expect ~200ms)");
        boolean gateOn = TtsBridge.shouldForceTransmit();
        System.out.println("gate while queued=" + gateOn + " (expect false: queue drained)");
        // refill and check the gate + user-voice deferral
        q.pushAll(frames, "probe2");
        boolean gateAfterPush = TtsBridge.shouldForceTransmit();
        TtsBridge.noteUserVoice();
        boolean gateAfterUserVoice = TtsBridge.shouldForceTransmit();
        System.out.println("gate after refill=" + gateAfterPush + " (expect true), after user voice=" + gateAfterUserVoice + " (expect false)");

        boolean pass = read == 10 && ok == 10 && elapsedMs >= 150 && elapsedMs <= 400
                && !gateOn && gateAfterPush && !gateAfterUserVoice;
        System.out.println(pass ? "MIC PROBE OK" : "MIC PROBE FAILED");
        System.exit(pass ? 0 : 1);
    }
}
