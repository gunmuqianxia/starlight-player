package sp.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Normal official web/mobile endpoints only; no generated signatures, cookies, or paid access. */
public final class KugouProvider implements MusicProvider {
    private static final String REFERER = "https://www.kugou.com/";
    public String id() { return "kugou"; }
    public String label() { return "酷狗音乐"; }

    public List<Track> search(String query) throws IOException {
        String keyword = Net.query(query);
        try {
            // The web endpoint currently has valid HTTPS even where mobilecdn's certificate fails.
            JsonObject root = Net.json(URI.create("https://songsearch.kugou.com/song_search_v2?keyword="
                    + keyword + "&page=1&pagesize=30&platform=WebFilter&filter=2&iscorrection=1&privilege_filter=0"),
                    REFERER, label());
            if (Net.number(root, "status", 0) != 1 || Net.number(root, "error_code", 0) != 0) {
                throw new IOException("酷狗网页搜索暂不可用，请稍后重试或使用官方客户端。");
            }
            return tracks(Net.object(root, "data"), "lists", false);
        } catch (IOException webFailure) {
            if (Thread.currentThread().isInterrupted()) throw webFailure;
            try {
                JsonObject root = Net.json(URI.create("https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword="
                        + keyword + "&page=1&pagesize=30&showtype=1"), REFERER, label());
                if (Net.number(root, "status", 0) != 1 || Net.number(root, "errcode", 0) != 0) {
                    throw new IOException("酷狗移动搜索暂不可用，请稍后重试。");
                }
                return tracks(Net.object(root, "data"), "info", true);
            } catch (IOException mobileFailure) {
                throw new IOException("酷狗搜索暂不可用。网页：" + webFailure.getMessage()
                        + " 移动：" + mobileFailure.getMessage());
            }
        }
    }

    private List<Track> tracks(JsonObject data, String key, boolean mobile) throws IOException {
        JsonElement items = data.get(key);
        if (!(items instanceof JsonArray array)) {
            if (Net.number(data, "total", -1) == 0) return List.of();
            throw new IOException("酷狗搜索数据格式已变化，请更新播放器或使用官方客户端。");
        }
        List<Track> tracks = new ArrayList<>();
        for (JsonElement item : array) {
            if (!item.isJsonObject()) continue;
            JsonObject song = item.getAsJsonObject();
            String hash = Net.text(song, mobile ? "hash" : "FileHash");
            if (!hash.matches("(?i)[a-f0-9]{32}")) continue;
            String title = clean(Net.text(song, mobile ? "songname" : "SongName"));
            String artist = clean(Net.text(song, mobile ? "singername" : "SingerName"));
            if (title.isBlank()) {
                String filename = clean(Net.text(song, mobile ? "filename" : "FileName"));
                int separator = filename.indexOf(" - ");
                title = separator >= 0 ? filename.substring(separator + 3) : filename;
                if (artist.isBlank() && separator >= 0) artist = filename.substring(0, separator);
            }
            long seconds = Net.number(song, mobile ? "duration" : "Duration", 0);
            long duration = seconds >= 0 && seconds <= Long.MAX_VALUE / 1000 ? seconds * 1000 : 0;
            String cover = Net.text(song, mobile ? "album_sizable_cover" : "Image");
            if (cover.isBlank()) cover = Net.text(Net.object(song, "trans_param"), "union_cover");
            // Inspect baseline playback rights only; never select another hash/quality to evade rights.
            boolean restricted = Net.number(song, mobile ? "pay_type" : "PayType", 0) > 0
                    || Net.number(song, mobile ? "price" : "Price", 0) > 0
                    || Net.number(song, mobile ? "privilege" : "Privilege", 0) >= 8
                    || Net.number(song, mobile ? "privilege" : "Privilege", 0) < 0
                    || Net.number(song, mobile ? "fail_process" : "FailProcess", 0) > 0
                    || Net.number(song, mobile ? "publish" : "Publish", 1) == 0;
            tracks.add(new Track(id(), hash.toUpperCase(Locale.ROOT), title, artist, duration,
                    Net.artwork(cover), restricted, Net.text(song, mobile ? "album_id" : "AlbumID")));
            if (tracks.size() == 30) break;
        }
        return List.copyOf(tracks);
    }

    private static String clean(String value) {
        return value.replaceAll("</?em>", "").replace("&amp;", "&")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").strip();
    }

    public URI resolve(Track track) throws IOException {
        if (track == null || !id().equals(track.source()) || !track.id().matches("(?i)[a-f0-9]{32}")) {
            throw new IOException("酷狗歌曲标识无效，请重新搜索后选择歌曲。");
        }
        if (track.restricted()) {
            throw new IOException("该酷狗歌曲受会员、付费或版权限制，请在官方客户端使用已获授权的账号播放。");
        }
        String albumId = track.extra().isBlank() ? "0" : track.extra();
        if (!albumId.matches("[0-9]{1,20}")) throw new IOException("酷狗专辑标识无效，请重新搜索歌曲。");
        JsonObject root = Net.json(URI.create(REFERER + "yy/index.php?r=play/getdata&hash="
                + track.id() + "&album_id=" + albumId), REFERER, label());
        long error = Net.number(root, "err_code", Net.number(root, "error_code", 0));
        if (Net.number(root, "status", 0) != 1 || error != 0) {
            throw new IOException("酷狗官方网页未开放此歌曲的匿名播放（错误码 " + error
                    + "），请使用官方客户端；播放器无法代为登录或解锁。");
        }
        JsonObject data = Net.object(root, "data");
        if (Net.number(data, "pay_type", Net.number(data, "payType", 0)) > 0
                || Net.number(data, "privilege", 0) >= 8
                || Net.number(data, "is_free_part", 0) != 0
                || Net.number(data, "is_free_part_play", 0) != 0
                || !Net.text(data, "free_part").isBlank()
                || Net.number(data, "is_trial", 0) != 0) {
            throw new IOException("酷狗仅提供付费或试听音源，请使用官方客户端播放获授权的完整歌曲。");
        }
        String url = Net.text(data, "play_url");
        if (url.isBlank()) {
            throw new IOException("酷狗官方网页未返回公开播放地址，请使用官方客户端或稍后重试。");
        }
        return Net.audio(Net.officialUri(url, label()), REFERER, label());
    }
}
