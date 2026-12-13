package sp;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import javax.sound.sampled.*;
import sp.net.Track;

/** Exercises real decoding/output-control flow against a silent in-memory line, not system speakers. */
public final class CoreSmoke {
    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("starlight-core-smoke-");
        PlayerConfig cfg = new PlayerConfig();
        cfg.volume = 0.37;
        cfg.favorites.add(new Track("local", "file:///demo.mp3", "测试曲目", "测试歌手", 4000, "", false, ""));
        Path file = temp.resolve("settings.json");
        PlayerConfig.save(file, PlayerConfig.GSON.toJson(cfg));
        PlayerConfig restored = PlayerConfig.load(file);
        check(Math.abs(restored.volume - 0.37) < 0.001, "volume survives config roundtrip");
        check(restored.favorites.get(0).title().equals("测试曲目"), "Unicode favorites survive config roundtrip");
        Files.writeString(file, "{broken");
        check(PlayerConfig.load(file).volume == 0.65, "bad config falls back safely");

        AudioFormat format = new AudioFormat(44100, 16, 2, true, false);
        byte[] pcm = new byte[44100 * 4 / 5];
        for (int i = 0; i < pcm.length; i += 2) { pcm[i] = 0x10; pcm[i + 1] = 0x27; } // signed 10000
        Path wave = temp.resolve("fixture.wav");
        try (var input = new AudioInputStream(new ByteArrayInputStream(pcm), format, pcm.length / 4)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, wave.toFile());
        }
        FakeOutput output = new FakeOutput();
        AudioEngine.Session session = new AudioEngine.Session(0.5, output::open);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        session.toggle(); // paused before decoder starts
        Thread thread = new Thread(() -> {
            try { session.play(wave.toUri(), () -> { }); }
            catch (Throwable e) { failure.set(e); }
        });
        thread.start();
        long end = System.currentTimeMillis() + 3000;
        while (!output.opened.get() && System.currentTimeMillis() < end) Thread.sleep(10);
        Thread.sleep(60);
        check(output.bytes.get() == 0, "paused audio writes no samples");
        session.toggle();
        thread.join(5000);
        check(!thread.isAlive(), "WAV decoder finishes");
        check(failure.get() == null, "WAV decode succeeds: " + failure.get());
        check(output.bytes.get() == pcm.length, "all PCM bytes written");
        check(output.firstSample.get() == 5000, "software gain scales PCM samples");
        check(session.positionMs() >= 195, "progress comes from actual output frames");
        FakeOutput cancelOutput = new FakeOutput();
        AudioEngine.Session cancelled = new AudioEngine.Session(1, cancelOutput::open);
        cancelled.cancel();
        cancelled.play(wave.toUri(), () -> { throw new AssertionError("cancelled session became ready"); });
        check(!cancelOutput.opened.get(), "cancelled playback never opens device");
        System.out.println("CORE SMOKE PASS: config, Unicode, damaged config, WAV decode, pause, gain, progress, cancel");
    }
    static void check(boolean ok, String text) { if (!ok) throw new AssertionError(text); System.out.println("PASS " + text); }
    static final class FakeOutput implements InvocationHandler {
        AudioFormat format;
        boolean running;
        final AtomicBoolean opened = new AtomicBoolean();
        final AtomicInteger bytes = new AtomicInteger();
        final AtomicInteger firstSample = new AtomicInteger(Integer.MIN_VALUE);
        SourceDataLine open(AudioFormat f) { format = f; return (SourceDataLine) Proxy.newProxyInstance(CoreSmoke.class.getClassLoader(), new Class<?>[]{SourceDataLine.class}, this); }
        public Object invoke(Object proxy, Method method, Object[] args) {
            switch (method.getName()) {
                case "open": opened.set(true); return null;
                case "start": running = true; return null;
                case "stop": running = false; return null;
                case "close": running = false; return null;
                case "isRunning": case "isActive": return running;
                case "isOpen": return opened.get();
                case "getFormat": return format;
                case "getLongFramePosition": return (long) bytes.get() / format.getFrameSize();
                case "getFramePosition": return bytes.get() / format.getFrameSize();
                case "write":
                    byte[] data = (byte[]) args[0]; int offset = (int) args[1], length = (int) args[2];
                    firstSample.compareAndSet(Integer.MIN_VALUE, (short) ((data[offset] & 255) | (data[offset + 1] << 8)));
                    bytes.addAndGet(length); return length;
                case "drain": case "flush": return null;
                case "getControls": return new Control[0];
                case "isControlSupported": return false;
                case "getBufferSize": case "available": return 8192;
                case "getLevel": return 0f;
                case "getMicrosecondPosition": return 0L;
                default: return null;
            }
        }
    }
}
