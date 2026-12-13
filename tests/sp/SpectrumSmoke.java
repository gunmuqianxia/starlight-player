package sp;

import java.nio.file.*;
import java.util.Arrays;

public final class SpectrumSmoke {
    public static void main(String[] args) throws Exception {
        SpectrumAnalyzer quiet = new SpectrumAnalyzer();
        quiet.accept(new byte[2048 * 4], 2048 * 4, new SpectrumAnalyzer.AudioFormatInfo(2, 44100));
        check(max(quiet.snapshot(true)) == 0, "silence produces no fabricated bars");
        SpectrumAnalyzer low = tone(220), high = tone(6000);
        float[] lowBands = low.snapshot(true), highBands = high.snapshot(true);
        check(max(lowBands) > 0.7 && max(highBands) > 0.7, "real PCM tones produce peaks");
        check(peak(highBands) > peak(lowBands) + 7, "higher frequency shifts peak to higher logarithmic band");
        SpectrumAnalyzer opposite = new SpectrumAnalyzer();
        byte[] antiphase = new byte[2048 * 4];
        for (int i = 0; i < 2048; i++) {
            short value = (short) (Math.sin(2 * Math.PI * 1000 * i / 44100) * 25000);
            short inverse = (short) -value;
            antiphase[i * 4] = (byte) value; antiphase[i * 4 + 1] = (byte) (value >> 8);
            antiphase[i * 4 + 2] = (byte) inverse; antiphase[i * 4 + 3] = (byte) (inverse >> 8);
        }
        opposite.accept(antiphase, antiphase.length, new SpectrumAnalyzer.AudioFormatInfo(2, 44100));
        check(max(opposite.snapshot(true)) > .7, "opposite-phase stereo retains real spectrum");
        check(max(high.snapshot(false)) == 0, "paused/stopped snapshot is silent");
        float[] snapshot = low.snapshot(true); Arrays.fill(snapshot, 0);
        check(max(low.snapshot(true)) > 0.7, "UI spectrum snapshot cannot corrupt analyzer");
        Thread.sleep(750);
        check(max(low.snapshot(true)) == 0, "stalled stream decays instead of freezing spectrum");
        PlayerConfig defaults = new PlayerConfig();
        check(!defaults.autoHide && defaults.corner.equals("BOTTOM_RIGHT"), "HUD defaults persistent bottom right");
        defaults.toggleKey = -1; defaults.nextKey = defaults.pauseKey;
        defaults.accentColor = 0xff123456; defaults.normalize();
        check(defaults.toggleKey == -1 && defaults.nextKey == -1, "disabled bindings persist and duplicates clear");
        check(defaults.accentColor == 0x123456, "custom colors preserve RGB and strip unwanted alpha");
        Path path = Files.createTempFile("starlight-migrate-", ".json");
        Files.writeString(path, "{\"autoHide\":true,\"volume\":0.25}");
        PlayerConfig migrated = PlayerConfig.load(path);
        check(!migrated.autoHide && migrated.volume == .25, "v0.1 settings migrate to persistent HUD preserving volume");
        System.out.println("SPECTRUM/CONFIG PASS");
    }
    static SpectrumAnalyzer tone(double frequency) {
        SpectrumAnalyzer analyzer = new SpectrumAnalyzer();
        byte[] bytes = new byte[2048 * 4];
        for (int i = 0; i < 2048; i++) {
            short value = (short) (Math.sin(2 * Math.PI * frequency * i / 44100) * 25000);
            for (int c = 0; c < 2; c++) { int offset = i * 4 + c * 2; bytes[offset] = (byte) value; bytes[offset + 1] = (byte) (value >> 8); }
        }
        analyzer.accept(bytes, bytes.length, new SpectrumAnalyzer.AudioFormatInfo(2, 44100));
        return analyzer;
    }
    static float max(float[] values) { float max = 0; for (float v : values) max = Math.max(max, v); return max; }
    static int peak(float[] values) { int index = 0; for (int i = 1; i < values.length; i++) if (values[i] > values[index]) index = i; return index; }
    static void check(boolean ok, String text) { if (!ok) throw new AssertionError(text); System.out.println("PASS " + text); }
}
