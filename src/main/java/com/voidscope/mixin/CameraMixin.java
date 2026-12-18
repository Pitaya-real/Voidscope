package com.voidscope.mixin;

import com.voidscope.Freecam;
import com.voidscope.VoidScopeClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sau khi game tính xong camera, nếu Freecam đang bật thì đặt lại vị trí và góc nhìn. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setPos(double x, double y, double z);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("TAIL"), require = 0)
    private void voidscope$freecam(World area, Entity focusedEntity, boolean thirdPerson, boolean inverseView,
                                   float tickProgress, CallbackInfo ci) {
        Freecam fc = VoidScopeClient.FREECAM;
        if (fc != null && fc.isActive()) {
            setPos(fc.lx(tickProgress), fc.ly(tickProgress), fc.lz(tickProgress));
            setRotation(fc.yaw(), fc.pitch());
        }
    }
}
