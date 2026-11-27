package ts.ttsmic;

import java.nio.file.Files;
import java.nio.file.Path;

/** Offline validation of the synthesis + resample + framing path. No Minecraft, no loader. */
public final class Probe {
    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("ttsmic-probe");
        Sapi sapi = new Sapi(base, base.resolve("cache"), "", 0);
        String[] lines = {
                "Hey, I am still here, just sorting my chests.",
                "The iron farm is basically done now, I think it looks fine."
        };
        int ok = 0;
        for (String line : lines) {
            long t0 = System.currentTimeMillis();
            Path wav = sapi.synthesize(line);
            long t1 = System.currentTimeMillis();
            short[] pcm = Pcm.readWavTo48kMono(wav.toFile());
            Pcm.normalize(pcm, 0.55);
            short[] env = Pcm.withEnvelope(pcm, 120, 260);
            var frames = Pcm.toFrames(env);
            int peak = 0;
            for (short s : pcm) {
                peak = Math.max(peak, Math.abs(s));
            }
            System.out.printf("line=%s%n  synth=%dms wav=%dB samples48k=%d dur=%dms peak=%d rms=%d frames=%d%n",
                    line, t1 - t0, Files.size(wav), pcm.length,
                    pcm.length * 1000L / Pcm.SAMPLE_RATE, peak, Pcm.rms(pcm), frames.size());
            int expected = (env.length + Pcm.FRAME - 1) / Pcm.FRAME;
            if (frames.size() == expected && peak > 3000 && peak <= 32767) {
                ok++;
            }
            long t2 = System.currentTimeMillis();
            Path again = sapi.synthesize(line);
            System.out.println("  cache hit=" + again.equals(wav) + " in " + (System.currentTimeMillis() - t2) + "ms");
        }
        // pacing sanity: 50 frames == 1000ms
        System.out.println("pacing: 50 frames = " + (50 * 1000L / (Pcm.SAMPLE_RATE / Pcm.FRAME)) + "ms");
        System.out.println(ok == lines.length ? "PROBE OK" : "PROBE FAILED");
        System.exit(ok == lines.length ? 0 : 1);
    }
}
