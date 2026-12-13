package sp;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.class_304;
import net.minecraft.class_3675;
import org.lwjgl.glfw.GLFW;

/**
 * Real Minecraft key bindings, so every hotkey is configurable in
 * Options → Controls → Key Binds and integrates with conflict detection.
 */
public final class Keybinds {
    public static final String CATEGORY = "key.categories.starlight_player";
    public static final String[] LABELS = {"打开播放器", "播放 / 暂停", "下一首", "上一首", "停止播放",
            "音量 +5%", "音量 −5%", "显示 / 隐藏 HUD", "收藏当前歌曲", "打开本地音乐", "打开播放队列", "常驻 / 自动淡出", "打开更新页面"};
    private static final String[] IDS = {"toggle", "pause", "next", "previous", "stop",
            "volume_up", "volume_down", "hud", "favorite", "local", "queue", "autohide", "update_page"};
    private static final int[] DEFAULTS = {GLFW.GLFW_KEY_F9, GLFW.GLFW_KEY_F8, GLFW.GLFW_KEY_F7,
            GLFW.GLFW_KEY_F6, GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN,
            GLFW.GLFW_KEY_F10, GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_KEY_UNKNOWN,
            GLFW.GLFW_KEY_UNKNOWN, GLFW.GLFW_KEY_UNKNOWN};
    public static final class_304[] BINDINGS = new class_304[IDS.length];
    private static boolean registered;
    private Keybinds() { }

    public static synchronized void ensureRegistered() {
        if (registered) return;
        registered = true;
        for (int i = 0; i < IDS.length; i++) {
            class_304 binding = new class_304("key.starlight_player." + IDS[i],
                    class_3675.class_307.field_1668, DEFAULTS[i], CATEGORY);
            BINDINGS[i] = KeyBindingHelper.registerKeyBinding(binding);
        }
    }
    public static String label(int action) {
        class_304 binding = action >= 0 && action < BINDINGS.length ? BINDINGS[action] : null;
        return binding == null ? "未绑定" : binding.method_16007().getString();
    }
}
