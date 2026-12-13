package sp;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** LRC lyrics: NetEase public lyric endpoint for online tracks, sidecar .lrc for local files. */
public final class Lyrics {
    public record Line(long ms, String text) { }
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private Lyrics() { }

    public static List<Line> parse(String lrc) {
        List<Line> lines = new ArrayList<>();
        if (lrc == null || lrc.isBlank()) return lines;
        for (String raw : lrc.split("\\r?\\n")) {
            int close = raw.lastIndexOf(']');
            if (!raw.startsWith("[") || close < 0) continue;
            String text = raw.substring(close + 1).trim();
            if (text.isEmpty()) continue;
            String[] stamps = raw.substring(1, close).split("\\]\\[");
            for (String stamp : stamps) {
                String[] parts = stamp.split(":");
                if (parts.length < 2) continue;
                try {
                    int minutes = Integer.parseInt(parts[0].trim());
                    double seconds = Double.parseDouble(parts[1].trim());
                    lines.add(new Line((long) ((minutes * 60 + seconds) * 1000), text));
                } catch (NumberFormatException ignored) { }
            }
        }
        lines.sort(Comparator.comparingLong(Line::ms));
        return lines;
    }

    public static List<Line> forTrack(sp.net.Track track) {
        try {
            if (track == null) return List.of();
            if (track.source().equals("local")) return local(URI.create(track.id()));
            if (track.source().equals("netease")) return netease(track.id());
        } catch (Exception ignored) { }
        return List.of();
    }

    private static List<Line> local(URI uri) throws IOException {
        if (!"file".equalsIgnoreCase(uri.getScheme())) return List.of();
        Path audio = Path.of(uri);
        String name = audio.getFileName().toString();
        int dot = name.lastIndexOf('.');
        Path sidecar = audio.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + ".lrc");
        if (!Files.isRegularFile(sidecar) || Files.size(sidecar) > 512 * 1024) return List.of();
        return parse(Files.readString(sidecar, StandardCharsets.UTF_8));
    }

    private static List<Line> netease(String id) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://music.163.com/api/song/lyric?id=" + id + "&lv=1&kv=1&tv=-1"))
                .timeout(Duration.ofSeconds(8))
                .header("User-Agent", "Mozilla/5.0")
                .header("Referer", "https://music.163.com/")
                .GET().build();
        try {
            HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body().length > 512 * 1024) return List.of();
            JsonObject root = JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (!root.has("lrc") || !root.get("lrc").isJsonObject()) return List.of();
            JsonObject lrc = root.getAsJsonObject("lrc");
            if (!lrc.has("lyric") || !lrc.get("lyric").isJsonPrimitive()) return List.of();
            return parse(lrc.get("lyric").getAsString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (Exception e) {
            return List.of();
        }
    }
}
