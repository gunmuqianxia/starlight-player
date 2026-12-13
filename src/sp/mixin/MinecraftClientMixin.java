package sp.mixin;

import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sp.ui.PlayerKeys;

@Mixin(class_310.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "method_1574()V", at = @At("TAIL"))
    private void starlight$tick(CallbackInfo ci) { PlayerKeys.tick(); }
}
