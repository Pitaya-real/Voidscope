package com.voidscope;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Freecam: camera bay tự do, nhân vật đứng yên và GIỮ NGUYÊN hướng nhìn.
 *
 * - CameraMixin đặt vị trí/góc của camera game theo Freecam sau mỗi lần Camera.update.
 * - EntityMixin chuyển chuột sang xoay camera (đúng độ nhạy chuột như bình thường), nhân vật không bị xoay.
 * - Camera game vẫn gắn với nhân vật, nên "tâm" đào/đặt/đánh vẫn theo hướng nhìn của nhân vật.
 * - Nhân vật không nhận phím di chuyển (thay Input bằng bản rỗng); WASD/Space/Shift điều khiển camera.
 */
public final class Freecam {
    private boolean active;
    private ClientWorld camWorld;
    private Input savedInput;
    private double x, y, z, px, py, pz;      // vị trí mắt camera: hiện tại / tick trước
    private float yaw, pitch;                // góc camera
    private float frozenYaw, frozenPitch;    // góc nhân vật khi bật freecam

    public boolean isActive() { return active; }
    public double lx(float t) { return px + (x - px) * t; }
    public double ly(float t) { return py + (y - py) * t; }
    public double lz(float t) { return pz + (z - pz) * t; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    public void toggle(MinecraftClient mc) {
        if (active) disable(mc); else enable(mc);
    }

    public void enable(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (active || p == null || w == null) return;
        x = px = p.getX(); y = py = p.getEyeY(); z = pz = p.getZ();
        yaw = frozenYaw = p.getYaw();
        pitch = frozenPitch = p.getPitch();
        camWorld = w;
        savedInput = p.input;
        p.input = new Input();               // nhân vật đứng yên, không nhận phím di chuyển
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
            say(mc, "§cFREECAM tắt");
        }
        savedInput = null; camWorld = null;
    }

    private boolean valid(MinecraftClient mc) {
        return mc.player != null && mc.world != null && mc.world == camWorld && mc.player.isAlive();
    }

    /** Được EntityMixin gọi khi chuột xoay: chuyển sang camera, giữ nguyên độ nhạy mặc định của game. */
    public void look(double cursorDeltaX, double cursorDeltaY) {
        yaw += (float) cursorDeltaX * 0.15f;
        pitch = MathHelper.clamp(pitch + (float) cursorDeltaY * 0.15f, -90f, 90f);
    }

    /**
     * Phòng hờ khi mixin chuột không hoạt động: nếu nhân vật bị xoay thì chuyển phần xoay sang camera
     * rồi trả nhân vật về hướng cũ. Khi mixin chạy bình thường thì hàm này không làm gì.
     */
    public void syncLook(MinecraftClient mc) {
        if (!active) return;
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        float dy = p.getYaw() - frozenYaw, dp = p.getPitch() - frozenPitch;
        if (dy == 0f && dp == 0f) return;
        yaw += dy;
        pitch = MathHelper.clamp(pitch + dp, -90f, 90f);
        p.setYaw(frozenYaw);
        p.setPitch(frozenPitch);
    }

    public void onStartTick(MinecraftClient mc) {
        if (!active) return;
        if (!valid(mc)) disable(mc);
    }

    /** Cuối tick: di chuyển camera theo phím. */
    public void onEndTick(MinecraftClient mc, VSConfig cfg) {
        if (!active) return;
        if (!valid(mc)) { disable(mc); return; }
        syncLook(mc);
        px = x; py = y; pz = z;
        if (mc.currentScreen == null) {
            GameOptions o = mc.options;
            double speed = cfg.freecamSpeed * 0.1 * (o.sprintKey.isPressed() ? 3.0 : 1.0);
            double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
            double fx = -Math.sin(yr) * Math.cos(pr), fy = -Math.sin(pr), fz = Math.cos(yr) * Math.cos(pr);
            double rx = -Math.cos(yr), rz = -Math.sin(yr);
            double mx = 0, my = 0, mz = 0;
            if (o.forwardKey.isPressed()) { mx += fx; my += fy; mz += fz; }
            if (o.backKey.isPressed()) { mx -= fx; my -= fy; mz -= fz; }
            if (o.rightKey.isPressed()) { mx += rx; mz += rz; }
            if (o.leftKey.isPressed()) { mx -= rx; mz -= rz; }
            if (o.jumpKey.isPressed()) my += 1;
            if (o.sneakKey.isPressed()) my -= 1;
            double len = Math.sqrt(mx * mx + my * my + mz * mz);
            if (len > 1e-6) { x += mx / len * speed; y += my / len * speed; z += mz / len * speed; }
        }
    }

    private static void say(MinecraftClient mc, String s) {
        if (mc.player != null) mc.player.sendMessage(Text.literal("§5[§dVoidScope§5] §r" + s), false);
    }
}
