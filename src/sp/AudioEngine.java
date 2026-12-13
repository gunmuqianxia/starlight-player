package sp;

import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sound.sampled.*;
import javazoom.jl.decoder.*;

/** Streaming decoder. One session owns its connection, decoder and audio line. */
public final class AudioEngine {
    @FunctionalInterface
    interface LineFactory { SourceDataLine open(AudioFormat format) throws LineUnavailableException; }

    public static final class Session {
        private final LineFactory lineFactory;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile boolean paused;
        private volatile double volume;
        private volatile Closeable input;
        private volatile SourceDataLine line;
        private volatile long positionMs;
        private final SpectrumAnalyzer spectrum = new SpectrumAnalyzer();
        public float[] spectrum() { return spectrum.snapshot(!paused && !cancelled()); }
        public Session(double volume) { this(volume, AudioSystem::getSourceDataLine); }
        Session(double volume, LineFactory lineFactory) { this.volume = volume; this.lineFactory = lineFactory; }
        public long positionMs() { return positionMs; }
        public boolean paused() { return paused; }
        public boolean cancelled() { return cancelled.get(); }
        public void volume(double value) { volume = Math.max(0, Math.min(1, value)); }
        public synchronized void toggle() {
            paused = !paused;
            SourceDataLine active = line;
            if (active != null && active.isOpen()) {
                if (paused) active.stop(); else active.start();
            }
        }
        public void cancel() { cancelled.set(true); }
        public void close() {
            cancelled.set(true);
            SourceDataLine l = line;
            if (l != null) { try { l.stop(); l.flush(); l.close(); } catch (Exception ignored) { } }
            Closeable in = input;
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }

        public void play(URI uri, Runnable ready) throws Exception {
            if (cancelled()) return;
            try (InputStream opened = open(uri)) {
                input = opened;
                if (cancelled()) return;
                BufferedInputStream buffer = new BufferedInputStream(new LimitedInputStream(opened), 65536);
                buffer.mark(16);
                byte[] magic = buffer.readNBytes(12);
                buffer.reset();
                if (magic.length >= 12 && new String(magic, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")) {
                    wav(buffer, ready);
                } else {
                    mp3(buffer, ready);
                }
            } finally {
                SourceDataLine l = line;
                if (l != null) { try { l.stop(); l.close(); } catch (Exception ignored) { } }
                line = null;
                input = null;
            }
        }

        private InputStream open(URI uri) throws Exception {
            if ("file".equalsIgnoreCase(uri.getScheme())) return java.nio.file.Files.newInputStream(java.nio.file.Path.of(uri));
            URI current = uri;
            for (int attempt = 0; attempt < 6; attempt++) {
                if (cancelled()) throw new IOException("已取消播放");
                if (!"https".equalsIgnoreCase(current.getScheme())) throw new IOException("播放链接必须使用 HTTPS");
                HttpURLConnection connection = (HttpURLConnection) current.toURL().openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(15000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 StarlightPlayer/0.1");
                if (current.getHost().endsWith("163.com") || current.getHost().endsWith("126.net")) connection.setRequestProperty("Referer", "https://music.163.com/");
                int code = connection.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = connection.getHeaderField("Location");
                    connection.disconnect();
                    if (location == null) throw new IOException("音乐服务未提供播放地址");
                    current = current.resolve(location);
                    if ("http".equals(current.getScheme())) current = new URI("https", current.getUserInfo(), current.getHost(), -1, current.getPath(), current.getQuery(), null);
                    continue;
                }
                if (code != 200) { connection.disconnect(); throw new IOException("曲目暂不可播放（HTTP " + code + "）"); }
                String contentType = String.valueOf(connection.getContentType()).toLowerCase(Locale.ROOT);
                if (contentType.contains("html") || contentType.contains("json")) {
                    connection.disconnect(); throw new IOException("平台未提供音频；曲目可能需要登录或暂不可用");
                }
                InputStream stream = connection.getInputStream();
                return new FilterInputStream(stream) {
                    @Override public void close() throws IOException { try { super.close(); } finally { connection.disconnect(); } }
                };
            }
            throw new IOException("播放地址重定向次数过多");
        }

        private void mp3(InputStream stream, Runnable ready) throws Exception {
            Bitstream bits = new Bitstream(stream);
            Decoder decoder = new Decoder();
            boolean started = false;
            try {
                Header header;
                while (!cancelled() && (header = bits.readFrame()) != null) {
                    SampleBuffer samples = (SampleBuffer) decoder.decodeFrame(header, bits);
                    if (!started) {
                        openLine(new AudioFormat(samples.getSampleFrequency(), 16, samples.getChannelCount(), true, false));
                        started = true;
                        ready.run();
                    }
                    short[] data = samples.getBuffer();
                    byte[] pcm = new byte[samples.getBufferLength() * 2];
                    for (int i = 0; i < samples.getBufferLength(); i++) {
                        pcm[i * 2] = (byte) data[i];
                        pcm[i * 2 + 1] = (byte) (data[i] >> 8);
                    }
                    write(pcm, pcm.length);
                    bits.closeFrame();
                }
                if (!started && !cancelled()) throw new IOException("音频不是可解码的 MP3 文件");
                drain();
            } finally { bits.close(); }
        }

        private void wav(InputStream stream, Runnable ready) throws Exception {
            try (AudioInputStream original = AudioSystem.getAudioInputStream(stream)) {
                AudioFormat f = original.getFormat();
                AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16, f.getChannels(), f.getChannels() * 2, f.getSampleRate(), false);
                try (AudioInputStream converted = AudioSystem.getAudioInputStream(pcm, original)) {
                    openLine(pcm);
                    ready.run();
                    byte[] bytes = new byte[8192];
                    int count;
                    while (!cancelled() && (count = converted.read(bytes)) != -1) write(bytes, count);
                    drain();
                }
            }
        }

        private void drain() throws InterruptedException {
            if (cancelled() || line == null) return;
            while (paused && !cancelled()) Thread.sleep(20);
            if (cancelled()) return;
            line.drain();
            // A pause during drain must not advance the queue at EOF.
            while (paused && !cancelled()) Thread.sleep(20);
        }

        private void openLine(AudioFormat format) throws LineUnavailableException {
            if (cancelled()) return;
            SourceDataLine l = lineFactory.open(format);
            l.open(format, Math.max(8192, (int) format.getSampleRate() * format.getFrameSize() / 8));
            line = l;
            if (cancelled()) { l.close(); return; }
            l.start();
        }

        private void write(byte[] bytes, int length) throws InterruptedException {
            SourceDataLine l = line;
            if (l == null || cancelled()) return;
            while (paused && !cancelled()) { l.stop(); Thread.sleep(25); }
            if (cancelled()) return;
            if (!l.isRunning()) l.start();
            AudioFormat format = l.getFormat();
            spectrum.accept(bytes, length, new SpectrumAnalyzer.AudioFormatInfo(format.getChannels(), format.getSampleRate()));
            double gain = volume;
            for (int i = 0; i + 1 < length; i += 2) {
                short sample = (short) ((bytes[i] & 255) | (bytes[i + 1] << 8));
                int value = (int) (sample * gain);
                bytes[i] = (byte) value;
                bytes[i + 1] = (byte) (value >> 8);
            }
            int offset = 0;
            while (offset < length && !cancelled()) {
                int n = l.write(bytes, offset, Math.min(2048, length - offset));
                if (n <= 0) break;
                offset += n;
                positionMs = (long) (l.getLongFramePosition() * 1000.0 / l.getFormat().getFrameRate());
            }
        }
    }

    /** Downloads a whole network track to disk first: playback then never dies on a mid-stream CDN cut. */
    public static java.nio.file.Path buffer(URI uri, java.nio.file.Path dir, java.util.function.IntConsumer progress) throws Exception {
        java.nio.file.Files.createDirectories(dir);
        java.nio.file.Path part = java.nio.file.Files.createTempFile(dir, "track-", ".part");
        URI current = uri;
        HttpURLConnection connection = null;
        try (java.io.OutputStream out = java.nio.file.Files.newOutputStream(part)) {
            for (int hop = 0; hop < 6; hop++) {
                if (!"https".equalsIgnoreCase(current.getScheme())) throw new IOException("播放链接必须使用 HTTPS");
                connection = (HttpURLConnection) current.toURL().openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(20000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 StarlightPlayer/0.4");
                String host = current.getHost() == null ? "" : current.getHost();
                if (host.endsWith("163.com") || host.endsWith("126.net")) connection.setRequestProperty("Referer", "https://music.163.com/");
                int code = connection.getResponseCode();
                if (code >= 300 && code < 400) {
                    String location = connection.getHeaderField("Location");
                    connection.disconnect();
                    if (location == null) throw new IOException("音乐服务未提供播放地址");
                    current = current.resolve(location);
                    if ("http".equals(current.getScheme())) current = new URI("https", current.getUserInfo(), current.getHost(), -1, current.getPath(), current.getQuery(), null);
                    continue;
                }
                if (code != 200) { connection.disconnect(); throw new IOException("曲目暂不可播放（HTTP " + code + "）"); }
                String type = String.valueOf(connection.getContentType()).toLowerCase(java.util.Locale.ROOT);
                if (type.contains("html") || type.contains("json")) { connection.disconnect(); throw new IOException("平台未提供音频；曲目可能需要登录或暂不可用"); }
                long total = connection.getContentLengthLong();
                byte[] chunk = new byte[32768];
                long read = 0;
                int lastPercent = -1;
                try (java.io.InputStream in = connection.getInputStream()) {
                    int n;
                    while ((n = in.read(chunk)) != -1) {
                        out.write(chunk, 0, n);
                        read += n;
                        if (read > 180L * 1024 * 1024) throw new IOException("音频超过 180 MB 大小限制");
                        if (total > 0) {
                            int percent = (int) (read * 100 / total);
                            if (percent >= lastPercent + 4) { lastPercent = percent; progress.accept(percent); }
                        }
                    }
                } finally { connection.disconnect(); }
                if (read < 4096) throw new IOException("音频数据为空，请换一首或切换来源");
                java.nio.file.Path target = java.nio.file.Files.createTempFile(dir, "track-", ".mp3");
                java.nio.file.Files.move(part, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return target;
            }
            throw new IOException("播放地址重定向次数过多");
        } catch (Exception e) {
            try { java.nio.file.Files.deleteIfExists(part); } catch (Exception ignored) { }
            throw e;
        }
    }

    private static final class LimitedInputStream extends FilterInputStream {
        long remaining = 180L * 1024 * 1024;
        LimitedInputStream(InputStream in) { super(in); }
        @Override public int read() throws IOException {
            if (remaining <= 0) throw new IOException("音频超过 180 MB 大小限制");
            int value = in.read(); if (value != -1) remaining--; return value;
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) throw new IOException("音频超过 180 MB 大小限制");
            int count = in.read(b, off, (int) Math.min(remaining, len));
            if (count > 0) remaining -= count;
            return count;
        }
    }
}
