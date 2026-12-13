package sp;

import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.sound.sampled.AudioSystem;
import sp.net.*;

/** The client UI reads immutable snapshots; HTTP, disk and decoding never run on the render thread. */
public final class Player {
    public record View(Track track, String status, boolean playing, boolean loading, long positionMs,
                       long durationMs, List<Track> results, List<Track> queue, List<Track> favorites,
                       boolean searching) { }
    private static final class Holder { static final Player INSTANCE = new Player(); }
    public static Player get() { return Holder.INSTANCE; }
    private final Path root = Path.of("config", "starlight_player").toAbsolutePath();
    private final Path settings = root.resolve("settings.json");
    public final PlayerConfig config;
    private final ExecutorService worker = Executors.newFixedThreadPool(3, daemon("Starlight-HTTP"));
    private final ExecutorService disk = Executors.newSingleThreadExecutor(daemon("Starlight-Settings"));
    private final Map<String, MusicProvider> providers;
    private final AtomicLong playRevision = new AtomicLong();
    private final AtomicLong searchRevision = new AtomicLong();
    private volatile AudioEngine.Session audio;
    private volatile Track current;
    private volatile String status = "F9 搜索音乐 · 网易云 / 酷狗 / 本地";
    private volatile boolean loading;
    private volatile boolean searching;
    private volatile boolean closed;
    private volatile List<Track> results = List.of();
    private volatile List<Lyrics.Line> lyrics = List.of();
    private final List<Track> queue = new ArrayList<>();
    private int queueIndex = -1;
    private volatile long lastAction = System.currentTimeMillis();

    private Player() {
        config = PlayerConfig.load(settings);
        providers = Map.of("netease", new NetEaseProvider(), "kugou", new KugouProvider(), "audius", new AudiusProvider());
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "Starlight-Shutdown"));
        disk.execute(() -> {
            try { Files.createDirectories(root.resolve("music")); }
            catch (IOException e) { status = "无法创建本地音乐文件夹"; }
        });
    }
    private static ThreadFactory daemon(String name) {
        return runnable -> { Thread t = new Thread(runnable, name); t.setDaemon(true); return t; };
    }
    public Path configFile() { return settings; }
    public Path localDirectory() { return root.resolve("music"); }
    public void touch() { lastAction = System.currentTimeMillis(); }
    public long lastActionAt() { return lastAction; }
    public List<Lyrics.Line> lyrics() { return lyrics; }
    /** Current lyric line for the live playback position, or "" when none. */
    public String lyricNow() {
        AudioEngine.Session a = audio;
        long ms = a == null ? 0 : a.positionMs();
        List<Lyrics.Line> lines = lyrics;
        int low = 0, high = lines.size() - 1, found = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (lines.get(mid).ms() <= ms + 120) { found = mid; low = mid + 1; } else high = mid - 1;
        }
        return found < 0 ? "" : lines.get(found).text();
    }
    public int lyricIndex(long positionMs) {
        List<Lyrics.Line> lines = lyrics;
        int low = 0, high = lines.size() - 1, found = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (lines.get(mid).ms() <= positionMs + 120) { found = mid; low = mid + 1; } else high = mid - 1;
        }
        return found;
    }
    public float[] spectrum() {
        AudioEngine.Session active = audio;
        return active == null || loading ? new float[24] : active.spectrum();
    }
    public synchronized View view() {
        AudioEngine.Session a = audio;
        long position = a == null ? 0 : a.positionMs();
        long duration = current == null ? 0 : current.durationMs();
        return new View(current, status, a != null && !a.paused() && !a.cancelled() && !loading,
                loading, position, duration, results, List.copyOf(queue),
                List.copyOf(config.favorites), searching);
    }

    public void search(String provider, String query) {
        String text = query == null ? "" : query.trim();
        if (provider.equals("local")) { scanLocal(); return; }
        if (text.isBlank()) { status = "请输入歌名或歌手"; touch(); return; }
        MusicProvider source = providers.get(provider);
        if (source == null) { status = "不支持的音乐来源"; return; }
        long revision = searchRevision.incrementAndGet();
        searching = true;
        status = "正在搜索 " + source.label() + "…";
        touch();
        worker.execute(() -> {
            try {
                List<Track> found = List.copyOf(source.search(text));
                if (revision == searchRevision.get()) {
                    results = found;
                    status = found.isEmpty() ? "没有找到歌曲，试试更短的关键词" : "找到 " + found.size() + " 首 · 点击播放，＋加入队列";
                }
            } catch (Exception e) {
                if (revision == searchRevision.get()) { results = List.of(); status = message(e); }
            } finally {
                if (revision == searchRevision.get()) { searching = false; touch(); }
            }
        });
    }

    public void scanLocal() {
        long revision = searchRevision.incrementAndGet();
        searching = true;
        status = "正在扫描本地音乐…";
        worker.execute(() -> {
            try {
                Path dir = localDirectory();
                Files.createDirectories(dir);
                List<Track> found = new ArrayList<>();
                try (var paths = Files.list(dir)) {
                    for (Path file : paths.filter(Files::isRegularFile).sorted().limit(500).toList()) {
                        String name = file.getFileName().toString();
                        String lower = name.toLowerCase(Locale.ROOT);
                        if (!(lower.endsWith(".mp3") || lower.endsWith(".wav"))) continue;
                        long duration = 0;
                        if (lower.endsWith(".wav")) {
                            try (var stream = AudioSystem.getAudioInputStream(file.toFile())) {
                                if (stream.getFrameLength() > 0 && stream.getFormat().getFrameRate() > 0)
                                    duration = (long) (stream.getFrameLength() * 1000 / stream.getFormat().getFrameRate());
                            } catch (Exception ignored) { }
                        }
                        found.add(new Track("local", file.toUri().toString(), name.substring(0, name.lastIndexOf('.')),
                                "本地音乐", duration, "", false, ""));
                    }
                }
                if (revision == searchRevision.get()) {
                    results = List.copyOf(found);
                    status = found.isEmpty() ? "将 MP3 / WAV 放入 config/starlight_player/music，再点刷新" : "本地音乐 " + found.size() + " 首";
                }
            } catch (Exception e) { if (revision == searchRevision.get()) status = message(e); }
            finally { if (revision == searchRevision.get()) { searching = false; touch(); } }
        });
    }

    public synchronized void play(Track track) {
        if (closed || track == null) return;
        int index = find(queue, track);
        if (index < 0) {
            if (queue.size() >= 300) { status = "队列已满，请先移除一些歌曲"; return; }
            queue.add(track); index = queue.size() - 1;
        }
        queueIndex = index;
        start(track);
    }
    private synchronized void start(Track track) {
        long revision = playRevision.incrementAndGet();
        AudioEngine.Session old = audio;
        if (old != null) { old.cancel(); worker.execute(old::close); }
        AudioEngine.Session next = new AudioEngine.Session(config.volume);
        audio = next;
        current = track;
        lyrics = List.of();
        loading = true;
        status = "正在连接 · " + track.title();
        touch();
        Thread thread = new Thread(() -> {
            boolean ended = false;
            try {
                lyrics = Lyrics.forTrack(track);
                java.net.URI uri;
                if (track.source().equals("local")) uri = java.net.URI.create(track.id());
                else {
                    MusicProvider provider = providers.get(track.source());
                    if (provider == null) throw new IOException("不支持的音乐来源");
                    uri = provider.resolve(track);
                }
                if (revision != playRevision.get() || next.cancelled()) return;
                if (!"file".equalsIgnoreCase(uri.getScheme())) {
                    java.nio.file.Path dir = root.resolve("cache");
                    for (java.nio.file.Path stale : java.nio.file.Files.newDirectoryStream(dir)) {
                        try { java.nio.file.Files.deleteIfExists(stale); } catch (Exception ignored) { }
                    }
                    status = "缓冲中 · " + track.title();
                    touch();
                    java.nio.file.Path cached = AudioEngine.buffer(uri, dir, percent -> {
                        if (revision == playRevision.get()) { status = "缓冲 " + percent + "% · " + track.title(); touch(); }
                    });
                    if (revision != playRevision.get() || next.cancelled()) { java.nio.file.Files.deleteIfExists(cached); return; }
                    uri = cached.toUri();
                }
                next.play(uri, () -> {
                    if (revision == playRevision.get() && !next.cancelled()) {
                        loading = false; status = "正在播放 · " + track.artist(); touch();
                    }
                });
                ended = !next.cancelled();
            } catch (Exception e) {
                if (revision == playRevision.get() && !next.cancelled()) {
                    loading = false; status = message(e); touch();
                }
            } finally {
                next.close();
                synchronized (Player.this) {
                    if (revision == playRevision.get()) {
                        audio = null; loading = false;
                        if (ended) {
                            if (queueIndex + 1 < queue.size()) { queueIndex++; start(queue.get(queueIndex)); }
                            else { status = "队列播放完毕"; touch(); }
                        }
                    }
                }
            }
        }, "Starlight-Audio");
        thread.setDaemon(true);
        thread.start();
    }
    public synchronized void enqueue(Track track) {
        if (track == null) return;
        if (queue.size() >= 300) status = "队列已满（300 首）";
        else if (find(queue, track) < 0) { queue.add(track); status = "已加入队列 · " + track.title(); }
        else status = "这首歌已在队列中";
        touch();
    }
    public synchronized void playQueue(int index) {
        if (index >= 0 && index < queue.size()) { queueIndex = index; start(queue.get(index)); }
    }
    public synchronized void removeQueue(int index) {
        if (index < 0 || index >= queue.size()) return;
        boolean active = index == queueIndex;
        queue.remove(index);
        if (index < queueIndex) queueIndex--;
        else if (active) { stop(); queueIndex = -1; }
        touch();
    }
    public synchronized void toggleFavorite(Track track) {
        if (track == null) return;
        int index = find(config.favorites, track);
        if (index >= 0) { config.favorites.remove(index); status = "已取消收藏"; }
        else if (config.favorites.size() < 300) { config.favorites.add(track); status = "已收藏 · " + track.title(); }
        else status = "收藏夹已满（300 首）";
        saveConfig(); touch();
    }
    public synchronized void toggle() {
        AudioEngine.Session a = audio;
        if (a != null && !loading) { a.toggle(); status = a.paused() ? "已暂停" : "继续播放"; }
        else if (a == null && current != null) start(current);
        else if (a == null && !queue.isEmpty()) { queueIndex = 0; start(queue.get(0)); }
        else if (a == null) status = "按 F9 搜索并选择一首音乐";
        touch();
    }
    public synchronized void next() {
        if (queueIndex + 1 < queue.size()) { queueIndex++; start(queue.get(queueIndex)); }
        else { status = "已到队列末尾，＋可添加下一首"; touch(); }
    }
    public synchronized void previous() {
        if (queueIndex > 0) { queueIndex--; start(queue.get(queueIndex)); }
        else if (current != null) start(current);
        else { status = "队列中还没有歌曲"; touch(); }
    }
    public synchronized void stop() {
        playRevision.incrementAndGet();
        AudioEngine.Session old = audio; audio = null;
        if (old != null) { old.cancel(); worker.execute(old::close); }
        loading = false; status = "已停止播放"; touch();
    }
    public synchronized void adjustVolume(double value) {
        config.volume = Math.max(0, Math.min(1, value));
        AudioEngine.Session a = audio; if (a != null) a.volume(config.volume);
        touch();
    }
    public synchronized void saveConfig() {
        if (closed) return;
        config.normalize();
        String json = PlayerConfig.GSON.toJson(config);
        disk.execute(() -> {
            try { PlayerConfig.save(settings, json); }
            catch (Exception e) { status = "设置保存失败，请检查 config 目录权限"; }
        });
    }
    public void shutdown() {
        AudioEngine.Session active;
        synchronized (this) {
            if (closed) return;
            closed = true;
            playRevision.incrementAndGet();
            active = audio; audio = null;
            if (active != null) active.cancel();
            worker.shutdownNow();
            disk.shutdown();
        }
        try {
            if (!disk.awaitTermination(3, TimeUnit.SECONDS)) disk.shutdownNow();
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (active != null) active.close();
    }
    private static int find(List<Track> tracks, Track needle) {
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            if (t.source().equals(needle.source()) && t.id().equals(needle.id())) return i;
        }
        return -1;
    }
    private static String message(Exception e) {
        if (e instanceof java.net.SocketTimeoutException || e instanceof java.net.http.HttpTimeoutException)
            return "连接超时，请检查网络或切换音乐来源";
        if (e instanceof javax.sound.sampled.LineUnavailableException)
            return "无法打开音频设备，请检查系统输出设备";
        String msg = e.getMessage();
        if (msg == null || msg.isBlank()) return "操作失败，请稍后重试或切换来源";
        // Never expose signed stream URLs or authentication data in the UI.
        if (msg.contains("http://") || msg.contains("https://")) return "音乐服务连接失败，请稍后重试";
        return msg.length() > 130 ? msg.substring(0, 130) : msg;
    }
}
