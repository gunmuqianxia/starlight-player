package sp.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/** Public NetEase web search and the official public outer URL, without authentication. */
public class NetEaseProvider implements MusicProvider {
    private static final String REFERER = "https://music.163.com/";
    public String id() { return "netease"; }
    public String label() { return "网易云音乐"; }

    public List<Track> search(String query) throws IOException {
        URI uri = URI.create(REFERER + "api/search/get/web?s=" + Net.query(query)
                + "&type=1&offset=0&total=true&limit=30");
        JsonObject root = Net.json(uri, REFERER, label());
        if (Net.number(root, "code", -1) != 200) {
            throw new IOException("网易云搜索暂不可用，请稍后重试或使用官方客户端。");
        }
        JsonObject result = Net.object(root, "result");
        JsonElement songs = result.get("songs");
        if (songs == null || songs.isJsonNull()) {
            if (Net.number(result, "songCount", -1) == 0) return List.of();
            throw new IOException("网易云搜索数据格式已变化，请更新播放器或使用官方客户端。");
        }
        if (!songs.isJsonArray()) throw new IOException("网易云搜索数据格式异常，请稍后重试。");
        List<Track> tracks = new ArrayList<>();
        for (JsonElement item : songs.getAsJsonArray()) {
            if (!item.isJsonObject()) continue;
            JsonObject song = item.getAsJsonObject();
            String songId = Net.text(song, "id");
            if (!songId.matches("[0-9]{1,20}")) continue;
            StringJoiner artists = new StringJoiner(" / ");
            JsonElement artistList = song.has("artists") ? song.get("artists") : song.get("ar");
            if (artistList instanceof JsonArray array) {
                for (JsonElement artist : array) {
                    if (artist.isJsonObject()) {
                        String name = Net.text(artist.getAsJsonObject(), "name");
                        if (!name.isBlank()) artists.add(name);
                    }
                }
            }
            JsonObject album = Net.object(song, song.has("album") ? "album" : "al");
            JsonObject privilege = Net.object(song, "privilege");
            long fee = Net.number(song, "fee", Net.number(privilege, "fee", 0));
            // fee=8 is paid downloading with public streaming; fee=1/4 requires paid access.
            boolean restricted = (fee != 0 && fee != 8)
                    || Net.number(song, "status", 0) < 0
                    || Net.number(album, "status", 0) < 0
                    || Net.number(privilege, "st", 0) < 0
                    || Net.number(privilege, "pl", 1) <= 0;
            tracks.add(new Track(id(), songId, Net.text(song, "name"), artists.toString(),
                    Net.number(song, "duration", Net.number(song, "dt", 0)),
                    Net.artwork(Net.text(album, "picUrl")), restricted, Net.text(album, "id")));
            if (tracks.size() == 30) break;
        }
        return List.copyOf(tracks);
    }

    public URI resolve(Track track) throws IOException {
        if (track == null || !id().equals(track.source()) || !track.id().matches("[0-9]{1,20}")) {
            throw new IOException("网易云歌曲标识无效，请重新搜索后选择歌曲。");
        }
        if (track.restricted()) {
            throw new IOException("该网易云歌曲受会员、付费或版权限制，请在官方客户端使用已获授权的账号播放。");
        }
        return Net.audio(URI.create(REFERER + "song/media/outer/url?id=" + track.id() + ".mp3"), REFERER, label());
    }
}
