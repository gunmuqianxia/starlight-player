package sp.ui;

import net.minecraft.class_310;
import net.minecraft.class_332;
import sp.Player;
import sp.net.Track;

/** Compact glass mini-player: custom position/scale, live spectrum, lyrics and a change toast. */
public final class PlayerHud {
    private static double opacity;
    private static long lastFrame;
    private static int lastTrackHash;
    private static long trackChangedAt;
    private static String lastLyric = "";
    private static long lyricChangedAt;
    private static final Ui.Spectrum spectrum = new Ui.Spectrum();
    private PlayerHud() { }
    public static void render(class_332 d) {
        class_310 mc = class_310.method_1551();
        if (mc.field_1687 == null || mc.field_1755 != null || mc.field_1690.field_1842) return;
        Player p = Player.get();
        if (!p.config.hudVisible) return;
        Player.View v = p.view();
        long now = System.currentTimeMillis();
        double target = p.config.autoHide ? Math.max(0, Math.min(1, (6500 - (now - p.lastActionAt())) / 1000.0)) : 1;
        double dt = lastFrame == 0 ? 0.05 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        opacity += (target - opacity) * Math.min(1, dt * 9);
        double a = opacity * p.config.hudOpacity;
        if (a < 0.025) return;
        int sw = d.method_51421(), sh = d.method_51443();
        int w = Math.min(242, sw - 20), h = 78;
        if (w < 120 || sh < 130) return;
        double hudScale = Math.max(0.7, Math.min(1.6, p.config.hudScale));
        hudScale = Math.min(hudScale, Math.min((sw - 8) / (double) w, (sh - 8) / (double) h));
        int scaledW = (int) Math.round(w * hudScale), scaledH = (int) Math.round(h * hudScale);
        int x, y;
        if (p.config.customPosition) {
            x = (int) Math.round(p.config.hudX * (sw - scaledW));
            y = (int) Math.round(p.config.hudY * (sh - scaledH));
        } else {
            boolean right = p.config.corner.endsWith("RIGHT"), bottom = p.config.corner.startsWith("BOTTOM");
            x = right ? sw - scaledW - 10 : 10;
            y = bottom ? sh - scaledH - 42 : 10;
        }
        x = Math.max(4, Math.min(x, sw - scaledW - 4));
        y = Math.max(4, Math.min(y, sh - scaledH - 4));
        Track track = v.track();
        int hash = track == null ? 0 : (track.id() + "|" + track.title()).hashCode();
        if (hash != lastTrackHash) {
            lastTrackHash = hash;
            trackChangedAt = now;
            if (track != null) p.touch();
        }
        float[] bins = p.spectrum();
        double energy = 0;
        for (float bin : bins) energy += bin;
        energy = Math.min(1, energy / Math.max(1, bins.length) * 2.2);
        // Slide up a few pixels while the panel fades in after a track change.
        double appear = Math.min(1, (now - trackChangedAt) / 220.0);
        appear = appear * appear * (3 - 2 * appear);
        int slide = (int) Math.round((1 - appear) * 4);
        d.method_51448().method_22903();
        d.method_51448().method_46416(x, y + slide, 0);
        d.method_51448().method_22905((float) hudScale, (float) hudScale, 1);
        // All HUD drawing uses local coordinates anchored at the panel's top-left.
        Ui.panel(d, 0, 0, w, h, a * appear, p.config.hudRadius);
        Ui.round(d, 9, 11, 33, 34, 10, Ui.alpha(Ui.mix(Ui.glass(), Ui.accent(), 0.22), a * 0.55));
        Ui.round(d, 9, 11, 33, 34, 10, Ui.alpha(Ui.accent(), a * (0.10 + 0.18 * energy)));
        Ui.note(d, 17, 17, 17, Ui.alpha(Ui.accent(), a));
        int tx = 51, tw = w - 62;
        String title = track == null ? "STARLIGHT" : track.title();
        int titleW = mc.field_1772.method_1727(title);
        int offset = 0;
        if (titleW > tw) {
            int span = titleW + 34;
            int shift = (int) ((now / 22) % (span * 2));
            offset = shift <= span ? shift : span * 2 - shift;
        }
        d.method_44379(tx, 9, tx + tw, 22);
        Ui.text(d, mc.field_1772, title, tx - offset, 11, tw + offset, Ui.alpha(Ui.TEXT, a));
        d.method_44380();
        Ui.text(d, mc.field_1772, track == null ? "随行音乐 · " + PlayerKeys.keyName(0) : track.artist(), tx, 25, tw, Ui.alpha(Ui.MUTED, a));
        String lyric = p.config.showLyrics ? p.lyricNow() : "";
        if (!lyric.equals(lastLyric)) { lastLyric = lyric; lyricChangedAt = now; }
        double lyricFade = lyric.isEmpty() ? 1 : Math.min(1, (now - lyricChangedAt) / 240.0);
        String state = !lyric.isEmpty() ? lyric : v.loading() ? "连接中…" : v.playing() ? Ui.time(v.positionMs()) + " / " + (v.durationMs() > 0 ? Ui.time(v.durationMs()) : "--:--") : track == null ? "搜索音乐，继续探索" : v.status();
        Ui.text(d, mc.field_1772, state, tx, 39, tw, Ui.alpha(!lyric.isEmpty() ? Ui.mix(Ui.secondary(), Ui.TEXT, 0.45) : v.loading() ? Ui.secondary() : Ui.MUTED, a * lyricFade));
        if (p.config.showSpectrum) spectrum.render(d, 11, 51, w - 22, 15, bins, v.playing(), a);
        int barY = 71;
        Ui.round(d, 10, barY, w - 20, 2, 1, Ui.alpha(0xff334052, a));
        if (v.durationMs() > 0) {
            int progress = (int) ((w - 20) * Math.max(0, Math.min(1, (double) v.positionMs() / v.durationMs())));
            Ui.round(d, 10, barY, progress, 2, 1, Ui.alpha(Ui.mix(Ui.accent(), 0xffffffff, 0.15 + 0.25 * energy), a));
            Ui.round(d, 9 + progress, barY - 2, 4, 6, 2, Ui.alpha(0xffffffff, a * 0.75));
        }
        if (p.config.toast && track != null && now - trackChangedAt < 3000) {
            long age = now - trackChangedAt;
            double fade = age < 220 ? age / 220.0 : age > 2500 ? Math.max(0, (3000 - age) / 500.0) : 1;
            String text = "正在播放 · " + track.title();
            int pillW = Math.min(w, mc.field_1772.method_1727(text) + 24), pillH = 19;
            int pillX = (w - pillW) / 2;
            boolean above = y >= 24 * hudScale;
            int pillY = above ? -23 : h + 5;
            pillY += (int) Math.round((1 - Math.min(1, age / 220.0)) * (above ? 5 : -5));
            Ui.round(d, pillX, pillY, pillW, pillH, 7, Ui.alpha(0xff050a12, a * 0.82 * fade));
            Ui.round(d, pillX, pillY, pillW, pillH, 7, Ui.alpha(Ui.accent(), a * 0.32 * fade));
            Ui.center(d, mc.field_1772, text, pillX, pillY + 6, pillW, Ui.alpha(Ui.TEXT, a * fade));
        }
        d.method_51448().method_22909();
    }
}
