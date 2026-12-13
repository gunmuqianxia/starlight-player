package sp.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Audius public API: no key, no login, artists publish under their own terms. */
public class AudiusProvider implements MusicProvider {
    private static final String API = "https://discoveryprovider.audius.co/v1";
    private static final String APP = "StarlightPlayer";
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();

    @Override public String id() { return "audius"; }
    @Override public String label() { return "Audius 自由音乐"; }

    @Override public List<Track> search(String query) throws IOException {
        String url = API + "/tracks/search?query=" + Net.encode(query) + "&app_name=" + APP + "&limit=25";
        JsonObject root = json(URI.create(url));
        JsonArray data = root.has("data") && root.get("data").isJsonArray() ? root.getAsJsonArray("data") : new JsonArray();
        List<Track> tracks = new ArrayList<>();
        for (JsonElement element : data) {
            if (!element.isJsonObject()) continue;
            JsonObject track = element.getAsJsonObject();
            String id = Net.text(track, "id");
            String title = Net.text(track, "title");
            if (id.isBlank() || title.isBlank()) continue;
            JsonObject user = Net.object(track, "user");
            String artist = Net.text(user, "name");
            long durationMs = Net.number(track, "duration", 0) * 1000L;
            String artwork = "";
            JsonObject art = Net.object(track, "artwork");
            if (!art.isJsonObject() || art.size() == 0) art = Net.object(track, "cover_art");
            if (art.has("480x480")) artwork = Net.text(art, "480x480");
            else if (art.has("150x150")) artwork = Net.text(art, "150x150");
            boolean streamable = !track.has("is_streamable") || track.get("is_streamable").getAsBoolean();
            tracks.add(new Track("audius", id, title, artist, durationMs, artwork, !streamable, ""));
        }
        return tracks;
    }

    @Override public URI resolve(Track track) throws IOException {
        if (track.restricted()) throw new IOException("该 Audius 曲目未开放串流，请换一首");
        return URI.create(API + "/tracks/" + Net.encode(track.id()) + "/stream?app_name=" + APP);
    }

    private static JsonObject json(URI uri) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", "StarlightPlayer/0.4")
                .header("Accept", "application/json")
                .GET().build();
        try {
            HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 429) throw new IOException("Audius 请求过于频繁，请稍后再试");
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IOException("Audius 服务暂不可用（HTTP " + response.statusCode() + "）");
            if (response.body().length > 2 * 1024 * 1024) throw new IOException("Audius 响应过大");
            return JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求已取消");
        } catch (java.net.http.HttpTimeoutException e) {
            throw new IOException("Audius 连接超时，请检查网络");
        }
    }
}
