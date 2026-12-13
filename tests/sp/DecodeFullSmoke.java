package sp;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.concurrent.atomic.*;
import javax.sound.sampled.*;
public final class DecodeFullSmoke {
    public static void main(String[] a) throws Exception {
        Path file = Path.of(a[0]);
        AtomicLong bytes = new AtomicLong();
        AtomicInteger rate = new AtomicInteger();
        AtomicInteger ch = new AtomicInteger();
        AudioFormat[] fmt = new AudioFormat[1];
        SourceDataLine line = (SourceDataLine) Proxy.newProxyInstance(DecodeFullSmoke.class.getClassLoader(),
            new Class<?>[]{SourceDataLine.class}, (p, m, args) -> {
                switch (m.getName()) {
                    case "open": fmt[0] = (AudioFormat) args[0]; rate.set((int) fmt[0].getSampleRate()); ch.set(fmt[0].getChannels()); return null;
                    case "start": case "stop": case "close": case "drain": case "flush": return null;
                    case "isRunning": case "isActive": case "isOpen": return true;
                    case "getFormat": return fmt[0];
                    case "getLongFramePosition": case "getFramePosition": return bytes.get() / Math.max(1, fmt[0].getFrameSize());
                    case "write": bytes.addAndGet((int) args[2]); return args[2];
                    case "getControls": return new Control[0];
                    case "getBufferSize": case "available": return 8192;
                    case "getMicrosecondPosition": return 0L;
                    default: return null;
                }
            });
        AudioEngine.Session s = new AudioEngine.Session(1.0, f -> line);
        long t0 = System.currentTimeMillis();
        s.play(file.toUri(), () -> { });
        long ms = bytes.get() / (long) (rate.get() * ch.get() * 2) * 1000;
        System.out.println("bytes=" + bytes.get() + " rate=" + rate.get() + " ch=" + ch.get()
            + " decodedMs=" + ms + " wallMs=" + (System.currentTimeMillis() - t0));
    }
}
