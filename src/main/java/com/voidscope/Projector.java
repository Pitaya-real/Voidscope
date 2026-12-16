package com.voidscope;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

/**
 * Chiếu toạ độ thế giới lên toạ độ màn hình (đơn vị GUI), tự tính bằng hình học
 * thay vì dùng pipeline vẽ 3D, nên chạy ổn định giữa các bản Minecraft.
 */
public final class Projector {
    public double cx, cy, cz;       // vị trí mắt
    public int W, H;
    public boolean ready;
    private double fx, fy, fz, rx, rz, ux, uy, uz, tanHalf, aspect;
    private final double[] tmp = new double[3];

    public void setup(MinecraftClient mc, float delta, int fovAdjust) {
        ready = false;
        if (mc.player == null) return;
        Camera cam = mc.gameRenderer.getCamera();
        if (cam == null || !cam.isReady()) return;
        Freecam fc = VoidScopeClient.FREECAM;
        if (fc != null && fc.isActive()) {
            cx = fc.lx(delta); cy = fc.ly(delta); cz = fc.lz(delta);
        } else {
            Entity ce = mc.getCameraEntity();
            if (ce == null) ce = mc.player;
            Vec3d pos = ce.getLerpedPos(delta);
            cx = pos.x;
            cy = pos.y + ce.getEyeHeight(ce.getPose());
            cz = pos.z;
        }
        double yaw = Math.toRadians(cam.getYaw()), pitch = Math.toRadians(cam.getPitch());
        double cp = Math.cos(pitch);
        fx = -Math.sin(yaw) * cp; fy = -Math.sin(pitch); fz = Math.cos(yaw) * cp;
        rx = -Math.cos(yaw); rz = -Math.sin(yaw);
        // up = right x forward  (right.y = 0)
        ux = -rz * fy; uy = rz * fx - rx * fz; uz = rx * fy;
        W = mc.getWindow().getScaledWidth();
        H = mc.getWindow().getScaledHeight();
        double fov = Math.max(10, Math.min(170, mc.options.getFov().getValue() + fovAdjust));
        tanHalf = Math.tan(Math.toRadians(fov) / 2.0);
        aspect = (double) W / (double) H;
        ready = W > 0 && H > 0;
    }

    /** o = {phải, lên, phía trước} trong hệ toạ độ camera. */
    public void toCamera(double x, double y, double z, double[] o) {
        double dx = x - cx, dy = y - cy, dz = z - cz;
        o[0] = dx * rx + dz * rz;
        o[1] = dx * ux + dy * uy + dz * uz;
        o[2] = dx * fx + dy * fy + dz * fz;
    }

    /** o = {x màn hình, y màn hình, độ sâu}. false nếu điểm ở sau lưng. */
    public boolean project(double x, double y, double z, double[] o) {
        toCamera(x, y, z, tmp);
        if (tmp[2] < 0.05) return false;
        double ndcX = tmp[0] / (tmp[2] * tanHalf * aspect);
        double ndcY = tmp[1] / (tmp[2] * tanHalf);
        o[0] = (ndcX * 0.5 + 0.5) * W;
        o[1] = (0.5 - ndcY * 0.5) * H;
        o[2] = tmp[2];
        return true;
    }

    /** Hình chữ nhật bao quanh 8 đỉnh của hộp. null nếu có đỉnh ở sau lưng camera. */
    public int[] projectBox(double x1, double y1, double z1, double x2, double y2, double z2) {
        double minX = 1e9, minY = 1e9, maxX = -1e9, maxY = -1e9;
        double[] o = new double[3];
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) == 0 ? x1 : x2, y = (i & 2) == 0 ? y1 : y2, z = (i & 4) == 0 ? z1 : z2;
            if (!project(x, y, z, o)) return null;
            minX = Math.min(minX, o[0]); maxX = Math.max(maxX, o[0]);
            minY = Math.min(minY, o[1]); maxY = Math.max(maxY, o[1]);
        }
        return new int[]{(int) Math.floor(minX), (int) Math.floor(minY), (int) Math.ceil(maxX), (int) Math.ceil(maxY)};
    }

    public boolean onScreen(int[] r) {
        return r != null && r[2] > 0 && r[0] < W && r[3] > 0 && r[1] < H;
    }
}
