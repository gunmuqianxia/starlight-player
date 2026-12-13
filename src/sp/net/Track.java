package sp.net;

/** Immutable provider metadata; extra contains the provider's album ID when needed. */
public record Track(String source, String id, String title, String artist,
                    long durationMs, String artworkUrl, boolean restricted, String extra) {
    public Track {
        source = source == null ? "" : source;
        id = id == null ? "" : id;
        title = title == null || title.isBlank() ? "未知歌曲" : title;
        artist = artist == null || artist.isBlank() ? "未知歌手" : artist;
        durationMs = Math.max(0, durationMs);
        artworkUrl = artworkUrl == null ? "" : artworkUrl;
        extra = extra == null ? "" : extra;
    }
}
