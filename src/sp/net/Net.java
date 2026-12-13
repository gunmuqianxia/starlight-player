package sp.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.net.ssl.SSLException;

/** Bounded, credential-free HTTPS requests to the providers' own domains only. */
public final class Net {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final int JSON_LIMIT = 2 * 1024 * 1024;
    private static final String USER_AGENT = "Mozilla/5.0 StarlightPlayer/1.0";
    private Net() {}

    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    static String query(String query) throws IOException {
        if (query == null || query.isBlank()) throw new IOException("请输入歌曲名或歌手名。");
        query = query.strip();
        if (query.length() > 200) throw new IOException("搜索词过长，请缩短至 200 个字符以内。");
        return encode(query);
    }

    static JsonObject json(URI uri, String referer, String label) throws IOException {
        byte[] bytes = fetch(uri, referer, label, JSON_LIMIT, false).body();
        try {
            JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (parsed.isJsonObject()) return parsed.getAsJsonObject();
        } catch (RuntimeException ignored) { /* Never include remote bodies or URLs in errors. */ }
        throw new IOException(label + "接口未返回有效数据，请稍后重试或使用官方客户端。");
    }

    /** Verify actual MP3 bytes, following only official redirects and upgrading them to HTTPS. */
    static URI audio(URI uri, String referer, String label) throws IOException {
        HttpResponse<byte[]> response = fetch(uri, referer, label, 128 * 1024, true);
        byte[] bytes = response.body();
        boolean id3 = bytes.length >= 3 && bytes[0] == 'I' && bytes[1] == 'D' && bytes[2] == '3';
        boolean frame = bytes.length >= 2 && (bytes[0] & 255) == 255 && (bytes[1] & 224) == 224;
        String type = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
        if ((!id3 && !frame) || type.contains("html") || type.contains("json")) {
            throw new IOException(label + "未提供可用的公开 MP3 音源，可能需要登录、会员或版权授权；请使用官方客户端。");
        }
        return response.uri();
    }

    static URI officialUri(String value, String label) throws IOException {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            String scheme = uri.getScheme();
            if (host == null || uri.getUserInfo() != null || uri.getFragment() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)
                    || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    || !officialHost(host)) {
                throw new IllegalArgumentException();
            }
            if ("http".equalsIgnoreCase(scheme)) {
                uri = URI.create("https" + value.substring(value.indexOf(':')));
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new IOException(label + "返回了不受支持的音源地址，请使用官方客户端。");
        }
    }

    private static boolean officialHost(String host) {
        host = host.toLowerCase(Locale.ROOT);
        for (String domain : List.of("music.163.com", "music.126.net", "kugou.com", "kugou.net", "kgimg.com")) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return false;
    }

    private static HttpResponse<byte[]> fetch(URI initial, String referer, String label,
                                              int limit, boolean audio) throws IOException {
        URI uri = officialUri(initial.toString(), label);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        for (int redirects = 0; redirects <= 5; redirects++) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new IOException(label + "请求超时，请检查网络后重试。");
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofNanos(Math.min(remaining, TimeUnit.SECONDS.toNanos(12))))
                    .header("User-Agent", USER_AGENT).header("Referer", referer)
                    .header("Accept-Encoding", "identity")
                    .header("Accept", audio ? "audio/mpeg,*/*;q=0.1" : "application/json,text/plain;q=0.9")
                    .GET();
            if (audio) builder.header("Range", "bytes=0-1023");
            CompletableFuture<HttpResponse<byte[]>> pending = CLIENT.sendAsync(builder.build(), info -> {
                // Ignore redirect/error pages without buffering their bodies.
                if ((info.statusCode() >= 300 && info.statusCode() <= 399) || info.statusCode() >= 400) {
                    return new LimitedSubscriber(0, true);
                }
                return new LimitedSubscriber(audio ? Math.min(limit, 1024) : limit, audio);
            });
            HttpResponse<byte[]> response;
            try {
                response = pending.get(Math.min(remaining, TimeUnit.SECONDS.toNanos(13)), TimeUnit.NANOSECONDS);
            } catch (InterruptedException ex) {
                pending.cancel(true);
                Thread.currentThread().interrupt();
                throw new IOException(label + "请求已取消。");
            } catch (TimeoutException ex) {
                pending.cancel(true);
                throw new IOException(label + "请求超时，请检查网络后重试。");
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause();
                for (Throwable current = cause; current != null; current = current.getCause()) {
                    if (current instanceof SSLException) {
                        throw new IOException(label + " HTTPS 证书校验失败，请检查系统时间或网络；请勿关闭证书校验。");
                    }
                    if (current instanceof ResponseTooLarge) {
                        throw new IOException(label + "响应过大，已停止读取；请缩短搜索词或稍后重试。");
                    }
                    if (current instanceof java.net.http.HttpTimeoutException) {
                        throw new IOException(label + "请求超时，请检查网络后重试。");
                    }
                }
                throw new IOException(label + "连接失败，请检查网络、代理设置或稍后重试。");
            }
            int status = response.statusCode();
            if (List.of(301, 302, 303, 307, 308).contains(status)) {
                String target = response.headers().firstValue("Location").orElse("");
                if (target.isEmpty()) throw new IOException(label + "重定向异常，请稍后重试。");
                try {
                    uri = officialUri(uri.resolve(target).toString(), label);
                } catch (IllegalArgumentException ex) {
                    throw new IOException(label + "重定向地址无效，请稍后重试。");
                }
                continue;
            }
            if (status == 401 || status == 403 || status == 451) {
                throw new IOException(label + "拒绝访问（HTTP " + status + "），可能需要登录或版权授权；请使用官方客户端。");
            }
            if (status == 429) throw new IOException(label + "请求过于频繁，请稍后再试。");
            if (status < 200 || status >= 300) {
                throw new IOException(label + "服务暂不可用（HTTP " + status + "），请稍后重试。");
            }
            return response;
        }
        throw new IOException(label + "重定向次数过多，请稍后重试。");
    }

    private static final class ResponseTooLarge extends IOException {}

    private static final class LimitedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        private final int limit;
        private final boolean prefixOnly;
        private Flow.Subscription subscription;
        private int received;
        private boolean done;
        LimitedSubscriber(int limit, boolean prefixOnly) { this.limit = limit; this.prefixOnly = prefixOnly; }
        public CompletionStage<byte[]> getBody() { return result; }
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            if (limit == 0 && prefixOnly) {
                done = true;
                result.complete(new byte[0]);
                subscription.cancel();
            } else {
                subscription.request(1);
            }
        }
        public void onNext(List<ByteBuffer> buffers) {
            if (done) return;
            for (ByteBuffer buffer : buffers) {
                if (!prefixOnly && buffer.remaining() > limit - received) {
                    done = true;
                    result.completeExceptionally(new ResponseTooLarge());
                    subscription.cancel();
                    return;
                }
                int count = Math.min(buffer.remaining(), limit - received);
                byte[] chunk = new byte[count];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
                received += count;
                if (prefixOnly && received == limit) {
                    // Cancel an ignored Range response as soon as the prefix is available.
                    done = true;
                    result.complete(bytes.toByteArray());
                    subscription.cancel();
                    return;
                }
            }
            subscription.request(1);
        }
        public void onError(Throwable error) { if (!done) { done = true; result.completeExceptionally(error); } }
        public void onComplete() { if (!done) { done = true; result.complete(bytes.toByteArray()); } }
    }

    static String text(JsonObject object, String key) {
        JsonElement value = object == null ? null : object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
    static long number(JsonObject object, String key, long fallback) {
        try { return Long.parseLong(text(object, key)); } catch (NumberFormatException ex) { return fallback; }
    }
    static JsonObject object(JsonObject parent, String key) {
        JsonElement value = parent == null ? null : parent.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }
    static String artwork(String value) {
        if (value == null || value.isBlank()) return "";
        try { return officialUri(value.replace("{size}", "240"), "封面").toString(); }
        catch (IOException ex) { return ""; }
    }
}
