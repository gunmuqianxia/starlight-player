package sp.ui;

import net.minecraft.class_310;
import net.minecraft.class_442;
import sp.Keybinds;
import sp.Player;
import sp.Updater;
import sp.PlayerConfig;

/** Dispatches the vanilla key bindings registered by {@link Keybinds}. */
public final class PlayerKeys {
    private PlayerKeys() { }

    static void action(int action) {
        Player p = Player.get();
        switch (action) {
            case 0 -> class_310.method_1551().method_1507(new PlayerScreen());
            case 1 -> p.toggle();
            case 2 -> p.next();
            case 3 -> p.previous();
            case 4 -> p.stop();
            case 5 -> { p.adjustVolume(p.config.volume + 0.05); p.saveConfig(); }
            case 6 -> { p.adjustVolume(p.config.volume - 0.05); p.saveConfig(); }
            case 7 -> { p.config.hudVisible = !p.config.hudVisible; p.saveConfig(); }
            case 8 -> { if (p.view().track() != null) p.toggleFavorite(p.view().track()); }
            case 9 -> PlayerScreen.openLocal();
            case 10 -> PlayerScreen.openQueue();
            case 11 -> { p.config.autoHide = !p.config.autoHide; p.saveConfig(); }
            case 12 -> Updater.open(Updater.latest() != null ? Updater.latest().url() : Updater.REPO + "/releases");
            default -> { }
        }
        p.touch();
    }

    public static void tick() {
        if (Updater.takeNotice()) {
            class_310 mc = class_310.method_1551();
            if (mc.field_1705 != null && mc.field_1724 != null) {
                mc.field_1705.method_1758(net.minecraft.class_2561.method_43470(
                        "星海播放器 " + Updater.latest().version() + " 可用 · 按键设置里绑定「打开更新页面」"), true);
            }
        }
        for (int i = 0; i < Keybinds.BINDINGS.length; i++) {
            if (Keybinds.BINDINGS[i].method_1436()) action(i);
        }
    }

    /** Kept for the HUD hint; reads the live vanilla binding instead of plugin-local state. */
    public static String keyName(int action) {
        return Keybinds.label(action);
    }

    /** Opening the key-bind screen from our own settings page. */
    public static void openKeyBindScreen(net.minecraft.class_437 parent) {
        class_310 mc = class_310.method_1551();
        mc.method_1507(new net.minecraft.class_6599(parent, mc.field_1690));
    }

    /** Reserved for UI focus handling: whether a screen is blocking gameplay input. */
    static boolean gameplayFocused() {
        class_310 mc = class_310.method_1551();
        return mc.field_1755 == null || mc.field_1755 instanceof class_442;
    }
}
