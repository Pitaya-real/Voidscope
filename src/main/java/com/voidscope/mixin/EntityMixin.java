package com.voidscope.mixin;

import com.voidscope.Freecam;
import com.voidscope.VoidScopeClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Khi Freecam bật, chuột xoay camera thay vì xoay nhân vật. */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "changeLookDirection", at = @At("HEAD"), cancellable = true, require = 0)
    private void voidscope$look(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        Freecam fc = VoidScopeClient.FREECAM;
        if (fc != null && fc.isActive() && (Object) this == MinecraftClient.getInstance().player) {
            fc.look(cursorDeltaX, cursorDeltaY);
            ci.cancel();
        }
    }
}
