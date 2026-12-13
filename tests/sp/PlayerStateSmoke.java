package sp;

import java.nio.file.Files;
import sp.net.Track;

public final class PlayerStateSmoke {
    public static void main(String[] args) throws Exception {
        Player player = Player.get();
        Track a = new Track("local", "file:///not-played-a.mp3", "测试 A", "作者", 120000, "", false, "");
        Track same = new Track("local", a.id(), "修改显示名", "作者", 120000, "", false, "");
        Track b = new Track("local", "file:///not-played-b.mp3", "测试 B", "作者", 120000, "", false, "");
        player.enqueue(a); player.enqueue(same); player.enqueue(b);
        check(player.view().queue().size() == 2, "queue deduplicates provider + track ID");
        var snapshot = player.view();
        player.removeQueue(0);
        check(snapshot.queue().size() == 2 && player.view().queue().size() == 1, "snapshots are detached from live queue");
        boolean immutable = false;
        try { snapshot.queue().clear(); } catch (UnsupportedOperationException e) { immutable = true; }
        check(immutable, "UI cannot mutate queue snapshot");
        player.toggleFavorite(a); player.toggleFavorite(same);
        check(player.view().favorites().isEmpty(), "favorites toggle matches track identity");
        player.toggleFavorite(b);
        player.adjustVolume(3);
        check(player.config.volume == 1, "volume clamps upper bound");
        player.adjustVolume(-2);
        check(player.config.volume == 0, "volume clamps lower bound");
        player.saveConfig();
        long until = System.currentTimeMillis() + 2000;
        while (!Files.exists(player.configFile()) && System.currentTimeMillis() < until) Thread.sleep(20);
        player.shutdown();
        Thread.sleep(150);
        PlayerConfig restored = PlayerConfig.load(player.configFile());
        check(restored.favorites.size() == 1 && restored.favorites.get(0).id().equals(b.id()), "favorites saved on background executor");
        System.out.println("PLAYER STATE PASS");
    }
    static void check(boolean ok, String text) { if (!ok) throw new AssertionError(text); System.out.println("PASS " + text); }
}
