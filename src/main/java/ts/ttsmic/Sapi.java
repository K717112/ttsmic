package ts.ttsmic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Windows SAPI (System.Speech) text-to-speech via PowerShell, offline.
 * Writes a WAV into a local cache keyed by (voice, rate, text).
 */
public final class Sapi {
    private static final String PS_SCRIPT = String.join("\n",
            "param([string]$TextFile, [string]$OutFile, [string]$VoiceName = '', [int]$Rate = 0)",
            "Add-Type -AssemblyName System.Speech",
            "$text = [System.IO.File]::ReadAllText($TextFile, [System.Text.Encoding]::UTF8)",
            "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer",
            "try {",
            "  if ($VoiceName -ne '') { $s.SelectVoice($VoiceName) }",
            "  else {",
            "    $v = $s.GetInstalledVoices() | Where-Object { $_.Enabled -and $_.VoiceInfo.Culture.Name -like 'en*' } | Select-Object -First 1",
            "    if ($v) { $s.SelectVoice($v.VoiceInfo.Name) }",
            "  }",
            "} catch { }",
            "$s.Rate = $Rate",
            "$s.Volume = 100",
            "$s.SetOutputToWaveFile($OutFile)",
            "$s.Speak($text)",
            "$s.Dispose()",
            "");

    private final Path workDir;
    private final Path cacheDir;
    private volatile Path scriptPath;
    private volatile String voiceFilter;
    private volatile int rate;

    public Sapi(Path workDir, Path cacheDir, String voiceFilter, int rate) {
        this.workDir = workDir;
        this.cacheDir = cacheDir;
        this.voiceFilter = voiceFilter == null ? "" : voiceFilter.trim();
        this.rate = Math.max(-10, Math.min(10, rate));
    }

    public void configure(String voiceFilter, int rate) {
        this.voiceFilter = voiceFilter == null ? "" : voiceFilter.trim();
        this.rate = Math.max(-10, Math.min(10, rate));
    }

    private Path script() throws IOException {
        if (scriptPath != null && Files.exists(scriptPath)) {
            return scriptPath;
        }
        Files.createDirectories(workDir);
        Path p = workDir.resolve("ttsmic-sapi.ps1");
        Files.writeString(p, PS_SCRIPT, StandardCharsets.UTF_8);
        return p;
    }

    public Path synthesize(String text) throws Exception {
        Files.createDirectories(cacheDir);
        String key = sha1(voiceFilter + "|" + rate + "|" + text);
        Path out = cacheDir.resolve(key + ".wav");
        if (Files.exists(out) && Files.size(out) > 1024L) {
            return out;
        }

        Path txt = Files.createTempFile(workDir, "line", ".txt");
        Files.writeString(txt, text, StandardCharsets.UTF_8);
        Path tmpWav = cacheDir.resolve(key + ".part.wav");
        Files.deleteIfExists(tmpWav);

        List<String> cmd = new ArrayList<>();
        cmd.add(exe());
        cmd.add("-NoProfile");
        cmd.add("-NonInteractive");
        cmd.add("-ExecutionPolicy");
        cmd.add("Bypass");
        cmd.add("-File");
        cmd.add(script().toString());
        cmd.add("-TextFile");
        cmd.add(txt.toString());
        cmd.add("-OutFile");
        cmd.add(tmpWav.toString());
        cmd.add("-VoiceName");
        cmd.add(voiceFilter);
        cmd.add("-Rate");
        cmd.add(Integer.toString(rate));

        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String log = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = p.waitFor(60, TimeUnit.SECONDS);
        if (!finished) {
            p.destroyForcibly();
            throw new IOException("SAPI timeout");
        }
        Files.deleteIfExists(txt);
        if (p.exitValue() != 0 || !Files.exists(tmpWav) || Files.size(tmpWav) <= 1024L) {
            throw new IOException("SAPI failed (exit=" + p.exitValue() + "): " + log.trim());
        }
        Files.move(tmpWav, out, StandardCopyOption.REPLACE_EXISTING);
        return out;
    }

    private static String exe() {
        String ps = System.getenv("SystemRoot");
        if (ps != null) {
            Path p = Path.of(ps, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
            if (Files.exists(p)) {
                return p.toString();
            }
        }
        return "powershell";
    }

    private static String sha1(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            sb.append(String.format("%02x", d[i]));
        }
        return sb.toString();
    }
}
