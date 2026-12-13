package sp;

import net.fabricmc.api.ClientModInitializer;

/** Registers the vanilla key bindings during mod init, before GameOptions exists. */
public final class StarlightClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Keybinds.ensureRegistered();
        Updater.checkAsync();
    }
}
