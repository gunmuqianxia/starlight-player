package sp;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Update check against GitHub Releases. A running JVM cannot swap its own mod JAR, so this only
 * detects and points at the release; replacing the jar needs a game restart.
 */
public final class Updater {
    public static final String REPO = "https://github.com/gunmuqianxia/starlight-player";
    public record Info(String version, String url) { }
    private static volatile Info latest;
    private static volatile boolean noticed;
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();

    public static String currentVersion() {
        try {
            return FabricLoader.getInstance().getModContainer("starlight_player")
                    .map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("0.4.0");
        } catch (Throwable ignored) { return "0.4.0"; }
    }
    public static Info latest() { return latest; }
    public static boolean takeNotice() {
        if (latest == null || noticed) return false;
        noticed = true;
        return true;
    }
    public static void checkAsync() {
        Thread thread = new Thread(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/gunmuqianxia/starlight-player/releases/latest"))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "StarlightPlayer/" + currentVersion())
                        .header("Accept", "application/vnd.github+json").GET().build();
                HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200 || response.body().length > 512 * 1024) return;
                JsonObject root = JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
                if (!root.has("tag_name")) return;
                String tag = root.get("tag_name").getAsString().replaceFirst("^v", "");
                String url = root.has("html_url") ? root.get("html_url").getAsString() : REPO + "/releases";
                if (newer(tag, currentVersion())) latest = new Info(tag, url);
            } catch (Exception ignored) { }
        }, "Starlight-Update");
        thread.setDaemon(true);
        thread.start();
    }
    static boolean newer(String candidate, String current) {
        int[] a = numbers(candidate), b = numbers(current);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }
    private static int[] numbers(String value) {
        String[] parts = value.split("[^0-9]+");
        int count = 0;
        for (String part : parts) if (!part.isEmpty()) count++;
        int[] out = new int[count];
        int index = 0;
        for (String part : parts) if (!part.isEmpty()) out[index++] = Integer.parseInt(part);
        return out;
    }
    public static void open(String url) {
        try { net.minecraft.class_156.method_668().method_673(URI.create(url)); } catch (Exception ignored) { }
    }
}
