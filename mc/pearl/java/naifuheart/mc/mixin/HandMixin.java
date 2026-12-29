package naifuheart.mc.mixin;

import naifuheart.NaifuHeart;
import naifuheart.mc.ThisGame;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void naifuheart$replace(CallbackInfo info) {
        if (NaifuHeart.hand(ThisGame.INSTANCE)) info.cancel();
    }
}
