package sp.mixin;

import net.minecraft.class_329;
import net.minecraft.class_332;
import net.minecraft.class_9779;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sp.ui.PlayerHud;

@Mixin(value = class_329.class, priority = 2000)
public abstract class InGameHudMixin {
    @Inject(method = "method_1753(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V", at = @At("TAIL"))
    private void starlight$render(class_332 context, class_9779 counter, CallbackInfo ci) {
        PlayerHud.render(context);
    }
}
