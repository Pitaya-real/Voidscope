package com.voidscope;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Freecam: camera bay tự do, còn nhân vật đứng yên và GIỮ NGUYÊN hướng nhìn.
 *
 * Cách hoạt động (không dùng mixin):
 *  - Tạo một thực thể giả (không thêm vào thế giới) làm "camera" và đặt nó làm camera của game khi VẼ.
 *  - Trong lúc game xử lý tick, camera được trả về nhân vật thật, nên mọi thao tác chuột
 *    (đào, đặt, đánh, tương tác) vẫn theo hướng nhìn của nhân vật, không theo tâm của freecam.
 *  - Chuột xoay camera, không xoay nhân vật. WASD / Space / Shift điều khiển camera.
 */
public final class Freecam {
    private boolean active;
    private ArmorStandEntity cam;
    private ClientWorld camWorld;
    private Input savedInput;
    private double ex, ey, ez;               // vị trí mắt của camera
    private float camYaw, camPitch;          // hướng của camera
    private float frozenYaw, frozenPitch;    // hướng bị "đóng băng" của nhân vật

    public boolean isActive() { return active; }

    public void toggle(MinecraftClient mc) {
        if (active) disable(mc); else enable(mc);
    }

    public void enable(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (active || p == null || w == null) return;
        cam = new ArmorStandEntity(w, p.getX(), p.getY(), p.getZ());
        ex = p.getX(); ey = p.getEyeY(); ez = p.getZ();
        camYaw = frozenYaw = p.getYaw();
        camPitch = frozenPitch = p.getPitch();
        cam.refreshPositionAndAngles(ex, ey - cam.getEyeHeight(cam.getPose()), ez, camYaw, camPitch);
        camWorld = w;
        savedInput = p.input;
        p.input = new Input();               // nhân vật đứng yên, không nhận phím di chuyển
        mc.setCameraEntity(cam);
        active = true;
        say(mc, "§aFREECAM bật §7- nhân vật giữ nguyên hướng nhìn, bấm lại để tắt.");
    }

    public void disable(MinecraftClient mc) {
        if (!active) return;
        active = false;
        ClientPlayerEntity p = mc.player;
        if (p != null) {
            if (savedInput != null) p.input = savedInput;
            p.setYaw(frozenYaw);
            p.setPitch(frozenPitch);
            mc.setCameraEntity(p);
            say(mc, "§cFREECAM tắt");
        }
        cam = null; savedInput = null; camWorld = null;
    }

    private boolean valid(MinecraftClient mc) {
        return mc.player != null && mc.world != null && mc.world == camWorld && mc.player.isAlive();
    }

    /** Chuyển phần chuột đã xoay nhân vật sang camera, rồi trả nhân vật về hướng cũ. */
    public void syncLook(MinecraftClient mc) {
        if (!active || cam == null) return;
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        camYaw = cam.getYaw() + (p.getYaw() - frozenYaw);
        camPitch = MathHelper.clamp(cam.getPitch() + (p.getPitch() - frozenPitch), -90f, 90f);
        p.setYaw(frozenYaw);
        p.setPitch(frozenPitch);
        applyLook();
    }

    private void applyLook() {
        cam.lastYaw = camYaw; cam.lastPitch = camPitch;
        cam.setYaw(camYaw); cam.setPitch(camPitch);
    }

    private void place() {
        double y = ey - cam.getEyeHeight(cam.getPose());
        cam.lastX = cam.getX(); cam.lastY = cam.getY(); cam.lastZ = cam.getZ();
        cam.setPosition(ex, y, ez);
    }

    /** Đầu tick: trả camera về nhân vật để game tính "tâm ngắm" theo nhân vật. */
    public void onStartTick(MinecraftClient mc) {
        if (!active) return;
        if (!valid(mc)) { disable(mc); return; }
        syncLook(mc);
        mc.setCameraEntity(mc.player);
    }

    /** Cuối tick: di chuyển camera theo phím rồi đặt camera freecam để vẽ. */
    public void onEndTick(MinecraftClient mc, VSConfig cfg) {
        if (!active) return;
        if (!valid(mc)) { disable(mc); return; }
        if (mc.currentScreen == null) {
            GameOptions o = mc.options;
            double speed = cfg.freecamSpeed * 0.1 * (o.sprintKey.isPressed() ? 3.0 : 1.0);
            double yaw = Math.toRadians(camYaw), pitch = Math.toRadians(camPitch);
            double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
            double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
            double mx = 0, my = 0, mz = 0;
            if (o.forwardKey.isPressed()) { mx += fx; my += fy; mz += fz; }
            if (o.backKey.isPressed()) { mx -= fx; my -= fy; mz -= fz; }
            if (o.rightKey.isPressed()) { mx += rx; mz += rz; }
            if (o.leftKey.isPressed()) { mx -= rx; mz -= rz; }
            if (o.jumpKey.isPressed()) my += 1;
            if (o.sneakKey.isPressed()) my -= 1;
            double len = Math.sqrt(mx * mx + my * my + mz * mz);
            if (len > 1e-6) { ex += mx / len * speed; ey += my / len * speed; ez += mz / len * speed; }
        }
        place();
        applyLook();
        mc.setCameraEntity(cam);
    }

    private static void say(MinecraftClient mc, String s) {
        if (mc.player != null) mc.player.sendMessage(Text.literal("§5[§dVoidScope§5] §r" + s), false);
    }
}
