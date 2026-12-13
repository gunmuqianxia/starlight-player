package sp;
import java.net.URI;
import java.nio.file.*;
public final class BufferSmoke {
    public static void main(String[] a) throws Exception {
        URI uri = URI.create("https://music.163.com/song/media/outer/url?id=1375502522.mp3");
        Path dir = Files.createTempDirectory("starlight-buffer-");
        long t0 = System.currentTimeMillis();
        Path file = AudioEngine.buffer(uri, dir, p -> { });
        long size = Files.size(file);
        System.out.println("cached=" + file.getFileName() + " size=" + size + " ms=" + (System.currentTimeMillis() - t0));
        if (size < 4_000_000) throw new AssertionError("truncated download: " + size);
        System.out.println("BUFFER PASS");
    }
}
