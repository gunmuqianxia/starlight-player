package sp.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_437;
import org.lwjgl.glfw.GLFW;
import sp.Lyrics;
import sp.Player;
import sp.net.Track;

public final class PlayerScreen extends class_437 {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }
    private final Player player = Player.get();
    private final class_437 previous;
    private final List<Hit> hits = new ArrayList<>();
    private class_342 search;
    private class_342 hexField;
    private int hexX = -1000, hexY = -1000;
    private final Ui.Spectrum spectrum = new Ui.Spectrum();
    private final double[] hue = new double[3], sat = new double[3], val = new double[3];
    private int colorTarget;
    private static final String[] COLOR_LABELS = {"主色", "次色", "玻璃"};
    private static final String[] COLOR_NAMES = {"主强调色", "次强调色", "玻璃底色"};
    private static final int SETTINGS_HEIGHT = 735;
    private static final int HUD_W = 242, HUD_H = 78, PREVIEW_BOX_W = 46, PREVIEW_BOX_H = 16;
    private String query = "", source = "netease", page = "search", notice = "";
    private float scale = 1;
    private int x, y, w, h, listY, listBottom, scroll, selected = -1, focus = -1;
    private int volumeX, volumeY, volumeW, opacityX, opacityY, opacityW;
    private int scaleX, scaleY, scaleW, radiusX, radiusY, radiusW;
    private int wheelCx, wheelCy, wheelR, valueX, valueY, valueW;
    private int previewX, previewY, previewW, previewH;
    private boolean volumeDrag, opacityDrag, scaleDrag, radiusDrag, wheelDrag, valueDrag, positionDrag;
    private boolean lyricsFollow = true;
    private long noticeUntil, lastFrameNanos, openedAtNanos = System.nanoTime();
    private double scrollAnim;
    private static final int ROW = 34, LYRIC_ROW = 24;

    public PlayerScreen() {
        super(class_2561.method_43470("Starlight · 音乐"));
        previous = class_310.method_1551().field_1755;
    }
    public static void openQueue() {
        PlayerScreen screen = new PlayerScreen(); screen.page = "queue";
        class_310.method_1551().method_1507(screen);
    }
    public static void openLocal() {
        PlayerScreen screen = new PlayerScreen(); screen.source = "local";
        class_310.method_1551().method_1507(screen); Player.get().scanLocal();
    }
    @Override protected void method_25426() {
        if (search != null) query = search.method_1882();
        scale = Math.min(1f, Math.min(field_22789 / 390f, field_22790 / 300f));
        int vw = Math.round(field_22789 / scale), vh = Math.round(field_22790 / scale);
        w = Math.min(680, vw - 24); h = Math.min(446, vh - 24);
        x = (vw - w) / 2; y = (vh - h) / 2;
        listY = y + 108; listBottom = y + h - 121;
        search = new class_342(field_22793, x + 17, y + 44, w - 100, 18, class_2561.method_43470("搜索歌名或歌手"));
        search.method_1880(160);
        search.method_1858(false);
        search.method_1868(Ui.TEXT);
        search.method_47404(class_2561.method_43470("搜索歌名 / 歌手…"));
        search.method_1852(query);
        search.method_25365(page.equals("search"));
        if (hexField == null) {
            hexField = new class_342(field_22793, 0, 0, 96, 18, class_2561.method_43470("HEX 颜色"));
            hexField.method_1880(7); hexField.method_1858(false); hexField.method_1868(Ui.TEXT);
            syncColorsFromConfig();
        }
        focus = -1;
    }
    @Override public boolean method_25421() { return false; }
    @Override public void method_25420(class_332 context, int mouseX, int mouseY, float delta) { }
    @Override public void method_25419() {
        player.saveConfig(); player.touch();
        if (field_22787 != null) field_22787.method_1507(previous instanceof PlayerScreen ? null : previous);
    }
    private void changePage(String value) {
        page = value; scroll = 0; selected = -1; focus = -1; notice = ""; lyricsFollow = true;
        search.method_25365(false); blurHex();
    }
    private void changeSource(String value) {
        source = value; changePage("search");
        if (value.equals("local")) player.scanLocal();
        else search.method_25365(true);
    }
    private void doSearch() {
        query = search.method_1882();
        if (source.equals("local")) player.scanLocal(); else player.search(source, query);
        scroll = 0; selected = -1;
    }
    private List<Track> tracks(Player.View view) {
        if (page.equals("queue")) return view.queue();
        if (page.equals("favorites")) return view.favorites();
        if (!page.equals("search")) return List.of();
        String filter = source.equals("local") ? search.method_1882().trim().toLowerCase(Locale.ROOT) : "";
        return view.results().stream().filter(t -> source.equals(t.source()))
                .filter(t -> filter.isEmpty() || (t.title() + " " + t.artist()).toLowerCase(Locale.ROOT).contains(filter)).toList();
    }
    private boolean same(Track a, Track b) { return a != null && b != null && a.id().equals(b.id()) && a.source().equals(b.source()); }
    private boolean favorite(Player.View v, Track t) { return v.favorites().stream().anyMatch(f -> same(f, t)); }
    private void button(class_332 d, String label, int bx, int by, int bw, int bh, boolean active, int mx, int my, Runnable action) {
        int index = hits.size();
        Hit hit = new Hit(bx, by, bw, bh, action); hits.add(hit);
        boolean hover = hit.contains(mx, my), focused = index == focus && !search.method_25370() && !hexFocused();
        Ui.round(d, bx, by, bw, bh, 5, Ui.alpha(Ui.mix(Ui.glass(), active ? Ui.accent() : Ui.secondary(), active ? 0.3 : hover || focused ? 0.24 : 0.1), active || hover || focused ? 0.82 : 0.56));
        if (focused) d.method_25294(bx + 5, by + bh - 2, bx + bw - 5, by + bh - 1, Ui.secondary());
        Ui.center(d, field_22793, label, bx, by + (bh - 8) / 2, bw, active ? Ui.accent() : Ui.TEXT);
    }
    private int animScroll() { return (int) Math.round(scrollAnim); }
    private boolean hexFocused() { return hexField != null && hexField.method_25370(); }
    private boolean inView(int top, int height) { return top + height > listY && top < listBottom; }
    private boolean fullyVisible(int top, int height) { return top >= listY && top + height <= listBottom; }
    @Override public void method_25394(class_332 d, int mouseX, int mouseY, float delta) {
        if (search == null) return;
        long nowNanos = System.nanoTime();
        double dt = lastFrameNanos == 0 ? 1.0 / 60 : Math.max(0.001, Math.min(0.1, (nowNanos - lastFrameNanos) / 1.0e9));
        lastFrameNanos = nowNanos;
        double open = Math.max(0, Math.min(1, (nowNanos - openedAtNanos) / 190.0e6));
        open = open * open * (3 - 2 * open);
        scrollAnim += (scroll - scrollAnim) * Math.min(1, dt * 16);
        if (Math.abs(scroll - scrollAnim) < 0.6) scrollAnim = scroll;
        d.method_25294(0, 0, field_22789, field_22790, ((int) Math.round(0x26 * open) << 24) | 0x050A12);
        d.method_51448().method_22903();
        d.method_51448().method_22905(scale, scale, 1);
        int mx = (int) (mouseX / scale), my = (int) (mouseY / scale);
        hits.clear();
        Ui.panel(d, x, y, w, h, 0.98 * open);
        Ui.note(d, x + 15, y + 12, 15, Ui.accent());
        Ui.text(d, field_22793, "STARLIGHT", x + 39, y + 13, 100, Ui.TEXT);
        Ui.text(d, field_22793, "随行音乐", x + 144, y + 13, w - 250, Ui.MUTED);
        button(d, "×", x + w - 32, y + 8, 23, 22, false, mx, my, this::method_25419);
        if (page.equals("search")) {
            Ui.round(d, x + 11, y + 39, w - 91, 27, 6, Ui.alpha(Ui.glass(), 0.64));
            search.method_25394(d, mx, my, delta);
            button(d, source.equals("local") ? "刷新" : player.view().searching() ? "搜索中" : "搜索", x + w - 73, y + 39, 62, 27, true, mx, my, this::doSearch);
        } else {
            String subtitle = page.equals("queue") ? "播放队列 · 按顺序自动续播" : page.equals("favorites") ? "我的收藏 · 保存在本机"
                    : page.equals("lyrics") ? "歌词 · 自动跟随播放进度" : "偏好设置 · 自动保存";
            Ui.text(d, field_22793, subtitle, x + 15, y + 48, w - 30, Ui.secondary());
        }
        int tabW = (w - 32) / 8;
        String[] tabs = {"网易", "酷狗", "Audius", "本地", "队列", "收藏", "歌词", "设置"};
        String[] sources = {"netease", "kugou", "audius", "local"};
        String[] pages = {"queue", "favorites", "lyrics", "settings"};
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i < 4 ? page.equals("search") && source.equals(sources[i]) : page.equals(pages[i - 4]);
            int finalI = i;
            button(d, tabs[i], x + 11 + i * (tabW + 3), y + 73, tabW, 23, active, mx, my,
                    () -> { if (finalI < 4) changeSource(sources[finalI]); else changePage(pages[finalI - 4]); });
        }
        Player.View view = player.view();
        List<Track> visible = tracks(view);
        Track linkTrack = selected >= 0 && selected < visible.size() ? visible.get(selected) : view.track();
        if (linkTrack != null && (linkTrack.source().equals("netease") || linkTrack.source().equals("kugou"))) {
            button(d, "官方页面", x + w - 108, y + 8, 68, 22, false, mx, my, () -> openOfficial(linkTrack));
        }
        listY = y + (page.equals("search") && !source.equals("netease") ? 122 : 108);
        if (page.equals("search") && source.equals("kugou")) Ui.text(d, field_22793, "酷狗支持搜索；播放可能需要授权，可点击官方页面", x + 15, y + 103, w - 30, Ui.secondary());
        if (page.equals("search") && source.equals("local")) Ui.text(d, field_22793, "MP3 / WAV → config/starlight_player/music", x + 15, y + 103, w - 30, Ui.MUTED);
        if (page.equals("search") && source.equals("audius")) Ui.text(d, field_22793, "Audius 自由音乐 · 无需登录", x + 15, y + 103, w - 30, Ui.secondary());
        d.method_44379(x + 10, listY, x + w - 10, listBottom);
        if (page.equals("settings")) renderSettings(d, mx, my);
        else if (page.equals("lyrics")) renderLyrics(d, view);
        else renderTracks(d, mx, my, view);
        d.method_44380();
        if (page.equals("settings")) {
            int step = Math.max(31, ((listBottom - listY) / 31 - 1) * 31);
            button(d, "^", x + w - 19, listY, 16, 18, false, mx, my, () -> scrollSettings(-step));
            button(d, "v", x + w - 19, listBottom - 18, 16, 18, false, mx, my, () -> scrollSettings(step));
        } else if (page.equals("lyrics") && !lyricsFollow) {
            button(d, "跟随", x + w - 64, listY, 48, 18, true, mx, my, () -> { lyricsFollow = true; scroll = 0; });
        }
        int statusY = listBottom + 5;
        if (!notice.isEmpty() && System.currentTimeMillis() > noticeUntil) notice = "";
        String hint = !notice.isEmpty() ? notice : view.status();
        Ui.text(d, field_22793, hint, x + 14, statusY, w - 28, view.loading() ? Ui.secondary() : Ui.MUTED);
        renderPlayer(d, mx, my, view);
        if (open < 1) d.method_25294(0, 0, field_22789, field_22790, ((int) Math.round(0x70 * (1 - open)) << 24) | 0x050A12);
        d.method_51448().method_22909();
    }
    private void renderTracks(class_332 d, int mx, int my, Player.View view) {
        List<Track> list = tracks(view);
        int area = listBottom - listY;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() * ROW - area)));
        if (list.isEmpty()) {
            String title = view.searching() && page.equals("search") ? "正在寻找你的音乐…" : page.equals("queue") ? "队列还是空的"
                    : page.equals("favorites") ? "收藏喜欢的旋律" : source.equals("local") ? "将音乐放入本地文件夹后刷新"
                    : source.equals("audius") ? "搜索 Audius 自由音乐" : "从一首喜欢的歌开始";
            Ui.center(d, field_22793, title, x + 15, listY + Math.max(7, area / 2 - 10), w - 30, Ui.TEXT);
            if (area > 48) Ui.center(d, field_22793, "输入关键词搜索 · Enter 播放 · ＋ 加入队列", x + 15, listY + area / 2 + 7, w - 30, Ui.MUTED);
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            int ry = listY + i * ROW - animScroll();
            if (ry + ROW <= listY || ry >= listBottom) continue;
            Track t = list.get(i); final int index = i;
            boolean current = same(view.track(), t), hovered = mx >= x + 11 && mx < x + w - 11 && my >= ry && my < ry + ROW && my >= listY && my < listBottom;
            Ui.round(d, x + 11, ry + 1, w - 25, ROW - 2, 5, Ui.alpha(Ui.mix(Ui.glass(), current ? Ui.accent() : Ui.secondary(), current ? 0.25 : hovered || selected == i ? 0.17 : 0.02), current ? 0.7 : 0.45));
            if (current) Ui.play(d, x + 20, ry + 11, view.playing(), Ui.accent());
            else Ui.text(d, field_22793, Integer.toString(i + 1), x + 19, ry + 12, 22, Ui.MUTED);
            int textW = w - 154;
            Ui.text(d, field_22793, t.title(), x + 44, ry + 6, textW, current ? Ui.accent() : Ui.TEXT);
            Ui.text(d, field_22793, t.artist() + (t.restricted() ? " · 可能需授权" : ""), x + 44, ry + 19, textW, Ui.MUTED);
            hits.add(new Hit(x + 12, Math.max(ry, listY), w - 116, Math.min(ry + ROW, listBottom) - Math.max(ry, listY), () -> { selected = index; playTrack(list, index); }));
            if (ry >= listY && ry + ROW <= listBottom) {
                Ui.text(d, field_22793, t.durationMs() > 0 ? Ui.time(t.durationMs()) : "--:--", x + w - 104, ry + 12, 37, Ui.MUTED);
                button(d, favorite(view, t) ? "★" : "☆", x + w - 65, ry + 5, 23, 24, favorite(view, t), mx, my, () -> player.toggleFavorite(t));
                button(d, page.equals("queue") ? "×" : "+", x + w - 39, ry + 5, 22, 24, false, mx, my, () -> { if (page.equals("queue")) player.removeQueue(index); else player.enqueue(t); });
            }
        }
        if (list.size() * ROW > area) {
            int barH = Math.max(12, area * area / (list.size() * ROW));
            int barY = listY + (area - barH) * animScroll() / Math.max(1, list.size() * ROW - area);
            Ui.round(d, x + w - 10, barY, 2, barH, 1, 0xff687892);
        }
    }
    private void renderLyrics(class_332 d, Player.View view) {
        List<Lyrics.Line> lines = player.lyrics();
        int area = listBottom - listY;
        int max = Math.max(0, lines.size() * LYRIC_ROW - area);
        int index = player.lyricIndex(view.positionMs());
        if (lyricsFollow) scroll = index < 0 ? 0 : Math.max(0, Math.min(max, index * LYRIC_ROW - area / 2 + LYRIC_ROW / 2));
        scroll = Math.max(0, Math.min(scroll, max));
        if (lines.isEmpty()) {
            Ui.center(d, field_22793, view.track() == null ? "还没有正在播放的歌曲" : "暂无歌词", x + 15, listY + Math.max(7, area / 2 - 18), w - 30, Ui.TEXT);
            if (area > 56) Ui.center(d, field_22793, "网易云歌曲自动获取；本地歌曲可放置同名 .lrc 文件", x + 15, listY + area / 2 + 2, w - 30, Ui.MUTED);
            return;
        }
        int top = listY - animScroll();
        for (int i = 0; i < lines.size(); i++) {
            int ry = top + i * LYRIC_ROW;
            if (ry + LYRIC_ROW <= listY || ry >= listBottom) continue;
            Lyrics.Line line = lines.get(i);
            boolean current = i == index;
            if (current) {
                Ui.round(d, x + 11, ry + 1, w - 25, LYRIC_ROW - 2, 5, Ui.alpha(Ui.mix(Ui.glass(), Ui.accent(), 0.3), 0.72));
                Ui.round(d, x + 13, ry + 5, 2, LYRIC_ROW - 10, 1, Ui.accent());
            }
            Ui.text(d, field_22793, Ui.time(line.ms()), x + 20, ry + 8, 36, current ? Ui.secondary() : Ui.alpha(Ui.MUTED, 0.7));
            Ui.text(d, field_22793, line.text(), x + 62, ry + 8, w - 80, current ? Ui.accent() : Ui.MUTED);
        }
        if (lines.size() * LYRIC_ROW > area) {
            int barH = Math.max(12, area * area / (lines.size() * LYRIC_ROW));
            int barY = listY + (area - barH) * animScroll() / Math.max(1, lines.size() * LYRIC_ROW - area);
            Ui.round(d, x + w - 10, barY, 2, barH, 1, Ui.alpha(Ui.secondary(), 0.55));
        }
    }
    private void playTrack(List<Track> list, int index) {
        if (index < 0 || index >= list.size()) return;
        notice = "";
        if (page.equals("queue")) player.playQueue(index); else player.play(list.get(index));
    }
    private void openOfficial(Track track) {
        String id = java.net.URLEncoder.encode(track.id(), java.nio.charset.StandardCharsets.UTF_8);
        String url = track.source().equals("netease") ? "https://music.163.com/#/song?id=" + id
                : "https://www.kugou.com/song/#hash=" + id + "&album_id=" + java.net.URLEncoder.encode(track.extra(), java.nio.charset.StandardCharsets.UTF_8);
        net.minecraft.class_156.method_668().method_673(java.net.URI.create(url));
    }
    private void renderSettings(class_332 d, int mx, int my) {
        int area = listBottom - listY;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, SETTINGS_HEIGHT - area)));
        opacityW = scaleW = radiusW = valueW = wheelR = previewW = 0;
        hexX = hexY = -1000;
        int cy = listY - animScroll();
        String[] corners = {"TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT"};
        String[] names = {"左上", "右上", "左下", "右下"};
        int corner = 3;
        for (int i = 0; i < corners.length; i++) if (corners[i].equals(player.config.corner)) corner = i;
        final int nextCorner = (corner + 1) % 4;
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "游戏内 HUD", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) button(d, player.config.hudVisible ? "显示" : "隐藏", x + w - 145, cy + 4, 124, 24, false, mx, my, () -> { player.config.hudVisible = !player.config.hudVisible; save(); });
        }
        cy += 31;
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "闲置后自动淡出", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) button(d, player.config.autoHide ? "开启" : "关闭 · 常驻", x + w - 145, cy + 4, 124, 24, false, mx, my, () -> { player.config.autoHide = !player.config.autoHide; save(); });
        }
        cy += 31;
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "默认角落位置", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) button(d, names[corner] + (player.config.customPosition ? " · 自定义" : ""), x + w - 145, cy + 4, 124, 24, false, mx, my, () -> { player.config.corner = corners[nextCorner]; save(); });
        }
        cy += 31;
        cy = opacityRow(d, cy);
        cy = scaleRow(d, cy);
        cy = radiusRow(d, cy);
        cy = toggleRow(d, mx, my, cy, "频谱", player.config.showSpectrum, () -> { player.config.showSpectrum = !player.config.showSpectrum; save(); });
        cy = toggleRow(d, mx, my, cy, "歌词状态行", player.config.showLyrics, () -> { player.config.showLyrics = !player.config.showLyrics; save(); });
        cy = toggleRow(d, mx, my, cy, "切歌提示", player.config.toast, () -> { player.config.toast = !player.config.toast; save(); });
        if (inView(cy, 31)) Ui.text(d, field_22793, "HUD 自由位置 · 拖动下方预览", x + 19, cy + 11, w - 38, Ui.MUTED);
        cy += 31;
        if (inView(cy, 110)) {
            int px = x + 24, py = cy + 8, pw = w - 48, ph = 94;
            Ui.round(d, x + 16, cy + 3, w - 32, 104, 8, Ui.alpha(Ui.glass(), 0.5));
            Ui.round(d, px, py, pw, ph, 6, Ui.alpha(0xff050a12, 0.38));
            int bx = px + (int) Math.round(player.config.hudX * (pw - PREVIEW_BOX_W));
            int by = py + (int) Math.round(player.config.hudY * (ph - PREVIEW_BOX_H));
            Ui.round(d, bx, by, PREVIEW_BOX_W, PREVIEW_BOX_H, 5, Ui.alpha(Ui.mix(Ui.glass(), Ui.accent(), 0.25), 0.9));
            Ui.round(d, bx + 4, by + 4, 7, 8, 2, Ui.accent());
            Ui.text(d, field_22793, "HUD", bx + 15, by + 4, PREVIEW_BOX_W - 18, Ui.TEXT);
            previewX = px; previewY = py; previewW = pw; previewH = ph;
        }
        cy += 110;
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, player.config.customPosition ? String.format("位置 %.0f%% / %.0f%%", player.config.hudX * 100, player.config.hudY * 100) : "当前使用角落位置", x + 19, cy + 11, w - 180, Ui.MUTED);
            if (fullyVisible(cy, 31)) button(d, "重置位置", x + w - 145, cy + 4, 124, 24, false, mx, my, () -> { player.config.customPosition = false; player.config.hudX = 0.5; player.config.hudY = 0.5; save(); });
        }
        cy += 31;
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "配色 · HSV 色轮", x + 19, cy + 11, w - 190, Ui.MUTED);
            if (fullyVisible(cy, 31)) for (int i = 0; i < 3; i++) {
                int finalI = i;
                button(d, COLOR_LABELS[i], x + w - 154 + i * 46, cy + 4, 44, 24, colorTarget == i, mx, my, () -> { blurHex(); colorTarget = finalI; refreshHex(); });
            }
        }
        cy += 31;
        if (inView(cy, 160)) renderWheel(d, cy);
        cy += 160;
        if (inView(cy, 31)) {
            if (fullyVisible(cy, 31)) {
                button(d, "星光", x + w - 168, cy + 4, 45, 24, false, mx, my, () -> preset(0x79e1e8, 0xb7a2ef, 0x101925));
                button(d, "极光", x + w - 119, cy + 4, 45, 24, false, mx, my, () -> preset(0x80f5b5, 0x69baff, 0x0b211f));
                button(d, "暮色", x + w - 70, cy + 4, 47, 24, false, mx, my, () -> preset(0xffb48d, 0xe9a2df, 0x281622));
            }
            Ui.text(d, field_22793, "配色预设", x + 19, cy + 11, w - 180, Ui.TEXT);
        }
        cy += 31;
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "快捷键", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) button(d, "打开按键设置", x + w - 145, cy + 4, 124, 24, true, mx, my, () -> PlayerKeys.openKeyBindScreen(this));
        }
        cy += 31;
        if (inView(cy, 31)) Ui.text(d, field_22793, "12 项操作均可改绑 · 支持清除与冲突检测", x + 19, cy + 11, w - 38, Ui.MUTED);
        if (contentOverflow(area)) {
            int content = Math.max(1, SETTINGS_HEIGHT);
            int bh = Math.max(12, area * area / content);
            Ui.round(d, x + w - 10, listY + (area - bh) * animScroll() / Math.max(1, content - area), 2, bh, 1, Ui.alpha(Ui.secondary(), 0.55));
        }
    }
    private boolean contentOverflow(int area) { return SETTINGS_HEIGHT > area; }
    private int opacityRow(class_332 d, int cy) {
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "HUD 不透明度", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) {
                opacityX = x + w - 145; opacityY = cy + 5; opacityW = 122;
                slider(d, opacityX, opacityY, opacityW, (player.config.hudOpacity - 0.15) / 0.85, Ui.secondary());
            }
        }
        return cy + 31;
    }
    private int scaleRow(class_332 d, int cy) {
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "HUD 缩放 · " + Math.round(player.config.hudScale * 100) + "%", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) {
                scaleX = x + w - 145; scaleY = cy + 5; scaleW = 122;
                slider(d, scaleX, scaleY, scaleW, (player.config.hudScale - 0.7) / 0.9, Ui.accent());
            }
        }
        return cy + 31;
    }
    private int radiusRow(class_332 d, int cy) {
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, "HUD 圆角 · " + (int) Math.round(player.config.hudRadius) + " px", x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) {
                radiusX = x + w - 145; radiusY = cy + 5; radiusW = 122;
                slider(d, radiusX, radiusY, radiusW, (player.config.hudRadius - 6) / 24, Ui.accent());
            }
        }
        return cy + 31;
    }
    private int toggleRow(class_332 d, int mx, int my, int cy, String label, boolean value, Runnable action) {
        if (inView(cy, 31)) {
            Ui.text(d, field_22793, label, x + 19, cy + 11, w - 180, Ui.TEXT);
            if (fullyVisible(cy, 31)) button(d, value ? "开启" : "关闭", x + w - 145, cy + 4, 124, 24, value, mx, my, action);
        }
        return cy + 31;
    }
    private void renderWheel(class_332 d, int cy) {
        int cx = x + 68, cyy = cy + 60, r = 50;
        wheelCx = cx; wheelCy = cyy; wheelR = r;
        d.method_25294(cx - r - 1, cyy - r - 1, cx + r + 1, cyy + r + 1, Ui.alpha(0xff050a12, 0.5));
        for (int dy = -r; dy < r; dy += 2) {
            for (int dx = -r; dx < r; dx += 2) {
                int d2 = dx * dx + dy * dy;
                if (d2 > r * r) continue;
                double angle = (Math.toDegrees(Math.atan2(dy, dx)) + 360) % 360;
                int color = Ui.hsv(angle, Math.sqrt(d2) / r, val[colorTarget]);
                d.method_25294(cx + dx, cyy + dy, cx + dx + 2, cyy + dy + 2, 0xff000000 | color);
            }
        }
        int markerX = cx + (int) Math.round(Math.cos(Math.toRadians(hue[colorTarget])) * r * sat[colorTarget]);
        int markerY = cyy + (int) Math.round(Math.sin(Math.toRadians(hue[colorTarget])) * r * sat[colorTarget]);
        d.method_25294(markerX - 3, markerY - 3, markerX + 4, markerY - 2, 0xffffffff);
        d.method_25294(markerX - 3, markerY + 2, markerX + 4, markerY + 3, 0xffffffff);
        d.method_25294(markerX - 3, markerY - 2, markerX - 2, markerY + 2, 0xffffffff);
        d.method_25294(markerX + 3, markerY - 2, markerX + 4, markerY + 2, 0xffffffff);
        Ui.text(d, field_22793, "亮度", x + 18, cy + 112, 44, Ui.MUTED);
        valueX = x + 18; valueY = cy + 123; valueW = 100;
        slider(d, valueX, valueY, valueW, val[colorTarget], Ui.secondary());
        int rx = x + 136;
        Ui.text(d, field_22793, String.format("色相 %.0f°  饱和 %.0f%%", hue[colorTarget], sat[colorTarget] * 100), rx, cy + 18, Math.max(60, x + w - 16 - rx), Ui.MUTED);
        Ui.text(d, field_22793, COLOR_NAMES[colorTarget] + " · HEX", rx, cy + 34, 120, Ui.TEXT);
        if (rx + 98 < x + w - 12) {
            hexX = rx; hexY = cy + 46;
            Ui.round(d, hexX - 3, hexY - 2, 102, 22, 5, Ui.alpha(Ui.glass(), 0.78));
            hexField.method_46421(hexX); hexField.method_46419(hexY + 1);
            hexField.method_25394(d, 0, 0, 0);
            if (rx + 148 < x + w - 12) button(d, "应用", rx + 102, cy + 43, 44, 24, false, 0, 0, this::applyHex);
        }
        Ui.text(d, field_22793, "拖动色轮取色，滑杆调亮度", rx, cy + 76, Math.max(60, x + w - 16 - rx), Ui.MUTED);
        Ui.round(d, rx, cy + 92, 22, 22, 6, Ui.alpha(Ui.glass(), 0.85));
        Ui.round(d, rx + 3, cy + 95, 16, 16, 4, previewColor());
    }
    private int previewColor() { return 0xff000000 | Ui.hsv(hue[colorTarget], sat[colorTarget], val[colorTarget]); }
    private void scrollSettings(int pixels) {
        blurHex(); focus = -1; search.method_25365(false);
        scroll = Math.max(0, Math.min(scroll + pixels, Math.max(0, SETTINGS_HEIGHT - (listBottom - listY))));
    }
    private void blurHex() { if (hexField != null) hexField.method_25365(false); }
    private void syncColorsFromConfig() {
        int[] colors = {player.config.accentColor, player.config.secondaryColor, player.config.glassColor};
        for (int i = 0; i < 3; i++) {
            double[] hsv = Ui.toHsv(colors[i]);
            hue[i] = hsv[0]; sat[i] = hsv[1]; val[i] = hsv[2];
        }
        refreshHex();
    }
    private void refreshHex() {
        int[] colors = {player.config.accentColor, player.config.secondaryColor, player.config.glassColor};
        if (hexField != null) hexField.method_1852(String.format("#%06X", colors[colorTarget] & 0xffffff));
    }
    private void applyLiveColor() {
        int color = Ui.hsv(hue[colorTarget], sat[colorTarget], val[colorTarget]);
        if (colorTarget == 0) player.config.accentColor = color;
        else if (colorTarget == 1) player.config.secondaryColor = color;
        else player.config.glassColor = color;
        player.touch();
    }
    private void applyHex() {
        String value = hexField.method_1882().trim();
        if (value.startsWith("#")) value = value.substring(1);
        if (!value.matches("[0-9a-fA-F]{6}")) { notice("请输入 6 位十六进制颜色，例如 #79E1E8"); return; }
        int color = Integer.parseInt(value, 16);
        if (colorTarget == 0) player.config.accentColor = color;
        else if (colorTarget == 1) player.config.secondaryColor = color;
        else player.config.glassColor = color;
        double[] hsv = Ui.toHsv(color);
        hue[colorTarget] = hsv[0]; sat[colorTarget] = hsv[1]; val[colorTarget] = hsv[2];
        refreshHex(); blurHex(); notice("颜色已应用并保存"); save();
    }
    private void preset(int primary, int secondary, int glass) {
        player.config.accentColor = primary; player.config.secondaryColor = secondary; player.config.glassColor = glass;
        syncColorsFromConfig(); notice("配色已应用并保存"); save();
    }
    private void renderPlayer(class_332 d, int mx, int my, Player.View v) {
        int py = y + h - 98;
        d.method_25294(x + 12, py - 3, x + w - 12, py - 2, 0xff2a3648);
        Track track = v.track();
        Ui.text(d, field_22793, track == null ? "音乐，让探索多一点星光" : track.title(), x + 16, py + 4, w - 114, Ui.TEXT);
        Ui.text(d, field_22793, track == null ? "网易云 / 酷狗 / Audius / 本地" : track.artist(), x + 16, py + 18, w - 114, Ui.MUTED);
        String time = Ui.time(v.positionMs()) + " / " + (v.durationMs() > 0 ? Ui.time(v.durationMs()) : "--:--");
        int timeW = field_22793.method_1727(time);
        Ui.text(d, field_22793, time, x + w - timeW - 16, py + 13, timeW, Ui.MUTED);
        int progressW = w - 32;
        Ui.round(d, x + 16, py + 34, progressW, 2, 1, 0xff334052);
        if (v.durationMs() > 0) Ui.round(d, x + 16, py + 34, (int) (progressW * Math.min(1, (double) v.positionMs() / v.durationMs())), 2, 1, Ui.accent());
        button(d, "|<", x + 15, py + 44, 29, 25, false, mx, my, player::previous);
        button(d, "", x + 48, py + 44, 34, 25, true, mx, my, player::toggle);
        Ui.play(d, x + 61, py + 52, v.playing(), Ui.accent());
        button(d, ">|", x + 86, py + 44, 29, 25, false, mx, my, player::next);
        button(d, "停止", x + 119, py + 44, 40, 25, false, mx, my, player::stop);
        volumeW = Math.min(120, w - 278); volumeX = x + w - volumeW - 52; volumeY = py + 47;
        Ui.text(d, field_22793, "音量", volumeX - 29, py + 53, 26, Ui.MUTED);
        slider(d, volumeX, volumeY, volumeW, player.config.volume, Ui.accent());
        Ui.text(d, field_22793, Math.round(player.config.volume * 100) + "%", volumeX + volumeW + 8, py + 53, 40, Ui.MUTED);
        if (player.config.showSpectrum) spectrum.render(d, x + 16, py + 76, w - 32, 14, player.spectrum(), v.playing(), 0.9);
    }
    private void slider(class_332 d, int sx, int sy, int sw, double value, int color) {
        Ui.round(d, sx, sy + 10, sw, 3, 1, 0xff334052);
        int fill = (int) (sw * Math.max(0, Math.min(1, value)));
        Ui.round(d, sx, sy + 10, fill, 3, 1, color);
        Ui.round(d, sx + Math.max(0, Math.min(sw - 5, fill - 2)), sy + 7, 5, 9, 2, color);
    }
    private void save() { player.saveConfig(); player.touch(); }
    private void notice(String value) { notice = value; noticeUntil = System.currentTimeMillis() + 3500; }
    private void volume(double mx) { player.adjustVolume(Math.max(0, Math.min(1, (mx - volumeX) / Math.max(1, volumeW)))); }
    private void opacity(double mx) { player.config.hudOpacity = 0.15 + 0.85 * Math.max(0, Math.min(1, (mx - opacityX) / Math.max(1, opacityW))); player.touch(); }
    private void hudScale(double mx) { player.config.hudScale = 0.7 + 0.9 * Math.max(0, Math.min(1, (mx - scaleX) / Math.max(1, scaleW))); player.touch(); }
    private void hudRadius(double mx) { player.config.hudRadius = 6 + 24 * Math.max(0, Math.min(1, (mx - radiusX) / Math.max(1, radiusW))); player.touch(); }
    private void wheel(double mx, double my) {
        double dx = mx - wheelCx, dy = my - wheelCy, dist = Math.sqrt(dx * dx + dy * dy);
        hue[colorTarget] = (Math.toDegrees(Math.atan2(dy, dx)) + 360) % 360;
        sat[colorTarget] = Math.min(1, dist / Math.max(1, wheelR));
        applyLiveColor();
    }
    private void brightness(double mx) { val[colorTarget] = Math.max(0, Math.min(1, (mx - valueX) / Math.max(1, valueW))); applyLiveColor(); }
    private void position(double mx, double my) {
        player.config.hudX = Math.max(0, Math.min(1, (mx - previewX) / Math.max(1, previewW - PREVIEW_BOX_W)));
        player.config.hudY = Math.max(0, Math.min(1, (my - previewY) / Math.max(1, previewH - PREVIEW_BOX_H)));
        player.config.customPosition = true; player.touch();
    }
    @Override public boolean method_25402(double mouseX, double mouseY, int button) {
        double mx = mouseX / scale, my = mouseY / scale;
        if (page.equals("settings")) {
            if (hexX > 0 && mx >= hexX - 3 && mx < hexX + 99 && my >= hexY - 2 && my < hexY + 20 && my >= listY && my < listBottom) {
                if (button == 0) { blurHex(); hexField.method_25365(true); search.method_25365(false); focus = -1; }
                return hexField.method_25402(mx, my, button);
            }
            blurHex();
            if (button == 0 && my >= listY && my < listBottom) {
                if (wheelR > 0 && Math.hypot(mx - wheelCx, my - wheelCy) <= wheelR + 2) { wheelDrag = true; wheel(mx, my); return true; }
                if (valueW > 0 && mx >= valueX && mx <= valueX + valueW && my >= valueY && my < valueY + 24) { valueDrag = true; brightness(mx); return true; }
                if (scaleW > 0 && mx >= scaleX && mx <= scaleX + scaleW && my >= scaleY && my < scaleY + 24) { scaleDrag = true; hudScale(mx); return true; }
                if (radiusW > 0 && mx >= radiusX && mx <= radiusX + radiusW && my >= radiusY && my < radiusY + 24) { radiusDrag = true; hudRadius(mx); return true; }
                if (opacityW > 0 && mx >= opacityX && mx <= opacityX + opacityW && my >= opacityY && my < opacityY + 24) { opacityDrag = true; opacity(mx); return true; }
                if (previewW > 0 && mx >= previewX && mx <= previewX + previewW && my >= previewY && my <= previewY + previewH) { positionDrag = true; position(mx, my); return true; }
            }
        } else blurHex();
        if (button == 0 && mx >= volumeX && mx <= volumeX + volumeW && my >= volumeY && my < volumeY + 24) { volumeDrag = true; volume(mx); return true; }
        if (page.equals("search") && mx >= x + 11 && mx < x + w - 80 && my >= y + 39 && my < y + 66) {
            search.method_25365(true); focus = -1;
            return search.method_25402(mx, my, button);
        }
        search.method_25365(false); focus = -1;
        if (button == 0) for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (hit.contains(mx, my)) { hit.action().run(); player.touch(); return true; }
        }
        return true;
    }
    @Override public boolean method_25403(double mx, double my, int button, double dx, double dy) {
        double vx = mx / scale, vy = my / scale;
        if (volumeDrag) { volume(vx); return true; }
        if (opacityDrag) { opacity(vx); return true; }
        if (scaleDrag) { hudScale(vx); return true; }
        if (radiusDrag) { hudRadius(vx); return true; }
        if (wheelDrag) { wheel(vx, vy); return true; }
        if (valueDrag) { brightness(vx); return true; }
        if (positionDrag) { position(vx, vy); return true; }
        if (hexFocused()) return hexField.method_25403(vx, vy, button, dx / scale, dy / scale);
        return page.equals("search") && search.method_25403(vx, vy, button, dx / scale, dy / scale);
    }
    @Override public boolean method_25406(double mx, double my, int button) {
        if (volumeDrag || opacityDrag || scaleDrag || radiusDrag || wheelDrag || valueDrag || positionDrag) {
            volumeDrag = opacityDrag = scaleDrag = radiusDrag = wheelDrag = valueDrag = positionDrag = false;
            save(); return true;
        }
        if (hexFocused()) return hexField.method_25406(mx / scale, my / scale, button);
        return page.equals("search") && search.method_25406(mx / scale, my / scale, button);
    }
    @Override public boolean method_25401(double mx, double my, double horizontal, double vertical) {
        if (page.equals("lyrics")) {
            if (my / scale >= listY && my / scale < listBottom) {
                lyricsFollow = false;
                int max = Math.max(0, player.lyrics().size() * LYRIC_ROW - (listBottom - listY));
                scroll = Math.max(0, Math.min(max, scroll - (int) Math.round(vertical * LYRIC_ROW * 2)));
                return true;
            }
        }
        if (my / scale >= listY && my / scale < listBottom) { scroll = Math.max(0, scroll - (int) Math.round(vertical * ROW)); return true; }
        return false;
    }
    @Override public boolean method_25400(char chr, int modifiers) {
        if (hexFocused()) return hexField.method_25400(chr, modifiers);
        return page.equals("search") && search.method_25370() && search.method_25400(chr, modifiers);
    }
    @Override public boolean method_25404(int key, int scanCode, int modifiers) {
        if (hexFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { applyHex(); return true; }
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_TAB) { blurHex(); return true; }
            return hexField.method_25404(key, scanCode, modifiers);
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) { method_25419(); return true; }
        if (key == GLFW.GLFW_KEY_TAB) {
            boolean reverse = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            if (search.method_25370()) { search.method_25365(false); focus = reverse ? hits.size() - 1 : 0; }
            else {
                focus += reverse ? -1 : 1;
                if (focus < 0 || focus >= hits.size()) { focus = -1; if (page.equals("search")) search.method_25365(true); else focus = reverse ? hits.size() - 1 : 0; }
            }
            return true;
        }
        if (page.equals("search") && search.method_25370()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { doSearch(); search.method_25365(false); return true; }
            if (key == GLFW.GLFW_KEY_DOWN) { search.method_25365(false); selected = 0; return true; }
            return search.method_25404(key, scanCode, modifiers);
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) && focus >= 0 && focus < hits.size()) { hits.get(focus).action().run(); return true; }
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_F) { changePage("search"); search.method_25365(true); return true; }
        if (page.equals("lyrics")) {
            int area = listBottom - listY, max = Math.max(0, player.lyrics().size() * LYRIC_ROW - area);
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) { lyricsFollow = false; scroll = Math.max(0, Math.min(max, scroll + (key == GLFW.GLFW_KEY_UP ? -LYRIC_ROW : LYRIC_ROW))); return true; }
            if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) { lyricsFollow = false; scroll = Math.max(0, Math.min(max, scroll + (key == GLFW.GLFW_KEY_PAGE_UP ? -area : area))); return true; }
            if (key == GLFW.GLFW_KEY_HOME) { lyricsFollow = false; scroll = 0; return true; }
            if (key == GLFW.GLFW_KEY_END) { lyricsFollow = false; scroll = max; return true; }
        }
        List<Track> list = tracks(player.view());
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            focus = -1;
            if (!list.isEmpty()) {
                selected = Math.max(0, Math.min(list.size() - 1, selected + (key == GLFW.GLFW_KEY_UP ? -1 : 1)));
                if (selected * ROW < scroll) scroll = selected * ROW;
                if ((selected + 1) * ROW > scroll + listBottom - listY) scroll = (selected + 1) * ROW - (listBottom - listY);
            } else scroll = Math.max(0, scroll + (key == GLFW.GLFW_KEY_UP ? -ROW : ROW));
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) { scroll = Math.max(0, scroll + (key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1) * (listBottom - listY)); return true; }
        if (key == GLFW.GLFW_KEY_HOME) { scroll = 0; selected = list.isEmpty() ? -1 : 0; return true; }
        if (key == GLFW.GLFW_KEY_END) { scroll = Math.max(0, (page.equals("settings") ? SETTINGS_HEIGHT : list.size() * ROW) - (listBottom - listY)); selected = list.size() - 1; return true; }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && selected >= 0) { playTrack(list, selected); return true; }
        if (key == GLFW.GLFW_KEY_DELETE && page.equals("queue") && selected >= 0 && selected < list.size()) { player.removeQueue(selected); selected = Math.min(selected, list.size() - 2); return true; }
        if (key == GLFW.GLFW_KEY_SPACE) { player.toggle(); return true; }
        return super.method_25404(key, scanCode, modifiers);
    }
}
