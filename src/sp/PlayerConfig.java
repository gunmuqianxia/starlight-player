package sp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import sp.net.Track;

public final class PlayerConfig {
    public double volume = 1.0;
    public boolean hudVisible = true;
    public boolean autoHide = false;
    public double hudOpacity = 0.85;
    public String corner = "BOTTOM_RIGHT";
    public int accentColor = 0x79e1e8;
    public int secondaryColor = 0xb7a2ef;
    public int glassColor = 0x101925;
    public double hudScale = 1.0;
    public double hudRadius = 20;
    public boolean showSpectrum = true;
    public boolean showLyrics = true;
    public boolean toast = true;
    public boolean customPosition = false;
    public double hudX = 0.5;
    public double hudY = 0.5;
    public boolean reduceGameMusic = false;
    public List<Track> favorites = new ArrayList<>();
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    static PlayerConfig load(Path path) {
        try {
            if (Files.isRegularFile(path) && Files.size(path) < 2_000_000) {
                PlayerConfig value = GSON.fromJson(Files.readString(path), PlayerConfig.class);
                if (value != null) { value.normalize(); return value; }
            }
        } catch (Exception ignored) { }
        return new PlayerConfig();
    }

    void normalize() {
        volume = Double.isFinite(volume) ? Math.max(0, Math.min(1, volume)) : 1.0;
        hudScale = Double.isFinite(hudScale) ? Math.max(0.7, Math.min(1.6, hudScale)) : 1.0;
        hudRadius = Double.isFinite(hudRadius) ? Math.max(6, Math.min(30, hudRadius)) : 20;
        hudX = Double.isFinite(hudX) ? Math.max(0, Math.min(1, hudX)) : 0.5;
        hudY = Double.isFinite(hudY) ? Math.max(0, Math.min(1, hudY)) : 0.5;
        hudOpacity = Double.isFinite(hudOpacity) ? Math.max(0.15, Math.min(1, hudOpacity)) : 0.85;
        if (corner == null || !List.of("TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT").contains(corner)) corner = "BOTTOM_RIGHT";
        accentColor &= 0xffffff; secondaryColor &= 0xffffff; glassColor &= 0xffffff;
        if (favorites == null) favorites = new ArrayList<>();
        favorites = new ArrayList<>(favorites.stream().filter(t -> t != null && t.id() != null && t.source() != null && t.title() != null).limit(300).toList());
    }

    static void save(Path path, String json) throws Exception {
        Files.createDirectories(path.getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(temp, json, StandardCharsets.UTF_8);
        try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING); }
    }
}
