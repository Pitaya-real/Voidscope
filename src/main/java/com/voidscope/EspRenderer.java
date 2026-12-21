package com.voidscope;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Comparator;
import java.util.List;

/**
 * Vẽ ESP lên HUD (2D). Mỗi mục tiêu được chiếu từ toạ độ thế giới ra màn hình,
 * nên không cần pipeline vẽ 3D và nhìn xuyên tường được.
 */
public final class EspRenderer {
    private final Projector proj = new Projector();
    private int playersSeen, blocksDrawn;

    private static final class Cand {
        final ChunkScanner.Found f; final double d2;
        Cand(ChunkScanner.Found f, double d2) { this.f = f; this.d2 = d2; }
    }

    public void render(DrawContext ctx, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        VSConfig cfg = VoidScopeClient.CONFIG;
        if (cfg == null || !cfg.enabled || mc.player == null || mc.world == null || mc.options.hudHidden) return;
        Screen s = mc.currentScreen;
        boolean screenOk = s == null || s instanceof VoidScopeScreen;
        boolean first = mc.options.getPerspective().isFirstPerson();

        playersSeen = 0; blocksDrawn = 0;
        if (screenOk && first) {
            proj.setup(mc, delta, cfg.fovAdjust);
            if (proj.ready) {
                TextRenderer tr = mc.textRenderer;
                if (cfg.oreEsp) drawOres(ctx, cfg);
                if (cfg.storageEsp || cfg.customEsp) drawStorage(ctx, tr, cfg);
                if (cfg.susEnabled && cfg.susMarkers) drawMarkers(ctx, tr, cfg);
                if (cfg.playerEsp) drawPlayers(ctx, mc, tr, cfg, delta);
            }
        }
        if (cfg.hud && s == null) drawPanel(ctx, mc, cfg);
    }

    // ---------------- người chơi ----------------

    private void drawPlayers(DrawContext ctx, MinecraftClient mc, TextRenderer tr, VSConfig cfg, float delta) {
        double[] cam = new double[3];
        for (AbstractClientPlayerEntity pl : mc.world.getPlayers()) {
            boolean self = pl == mc.player;
            if (self && !(VoidScopeClient.FREECAM.isActive() && cfg.freecamSelf)) continue;
            Vec3d pos = pl.getLerpedPos(delta);
            double dx = pos.x - proj.cx, dy = pos.y - proj.cy, dz = pos.z - proj.cz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > cfg.playerRange) continue;
            if (!self) playersSeen++;

            String name = self ? "Bạn (thân thể)" : pl.getName().getString();
            boolean friend = !self && cfg.isFriend(name);
            int col = self ? cfg.color(0) : cfg.color(friend ? cfg.friendColor : cfg.playerColor);
            double hw = pl.getWidth() / 2.0, ht = pl.getHeight();
            int[] r = proj.projectBox(pos.x - hw, pos.y, pos.z - hw, pos.x + hw, pos.y + ht, pos.z + hw);

            if (!proj.onScreen(r)) {
                if (cfg.playerArrows) {
                    proj.toCamera(pos.x, pos.y + ht / 2, pos.z, cam);
                    edgeMarker(ctx, tr, cam, col, name + " " + (int) Math.round(dist) + "m");
                }
                continue;
            }
            int x1 = r[0], y1 = r[1], x2 = r[2], y2 = r[3];
            if (x2 - x1 < 4) { int m = (x1 + x2) / 2; x1 = m - 2; x2 = m + 2; }
            if (y2 - y1 < 6) { int m = (y1 + y2) / 2; y1 = m - 3; y2 = m + 3; }

            ctx.fill(x1, y1, x2, y2, Gfx.argb(0x1C, col));
            Gfx.outline(ctx, x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0x70000000);
            if (cfg.boxStyle == 0) Gfx.corners(ctx, x1, y1, x2, y2, Math.max(3, Math.min(10, Math.min(x2 - x1, y2 - y1) / 3)), col);
            else Gfx.outline(ctx, x1, y1, x2, y2, col);

            if (cfg.playerHealth) {
                float ratio = Math.max(0f, Math.min(1f, pl.getHealth() / Math.max(1f, pl.getMaxHealth())));
                int bx = x1 - 5, bh = y2 - y1;
                ctx.fill(bx - 1, y1 - 1, bx + 3, y2 + 1, 0xA0000000);
                int fh = (int) (bh * ratio);
                ctx.fill(bx, y2 - fh, bx + 2, y2, Gfx.lerp(0xFFFF4D5E, 0xFF5CFF7A, ratio));
            }

            if (cfg.playerName || cfg.playerDistance) {
                StringBuilder sb = new StringBuilder();
                if (cfg.playerName) sb.append(friend ? "§a" : "§f").append(name);
                if (cfg.playerDistance) sb.append(cfg.playerName ? " §7" : "§7").append((int) Math.round(dist)).append('m');
                label(ctx, tr, sb.toString(), (x1 + x2) / 2, y1 - 12, col);
            }

            if (cfg.playerTracer) Gfx.line(ctx, proj.W / 2, proj.H - 2, (x1 + x2) / 2, y2, Gfx.argb(0x90, col));
        }
    }

    // ---------------- khối (rương, hopper, đe...) ----------------

    private final Map<String, ItemStack> customIcons = new HashMap<>();

    private ItemStack customIcon(String id) {
        return customIcons.computeIfAbsent(id, k -> {
            net.minecraft.block.Block b = BlockPicker.block(k);
            if (b == null) return ItemStack.EMPTY;
            Item it = b.asItem();
            return it == Items.AIR ? ItemStack.EMPTY : new ItemStack(it);
        });
    }

    /** Ore Finder: chỉ tô viền mỏng quanh khối quặng đoán được (nhìn xuyên tường), mờ dần theo khoảng cách. */
    private void drawOres(DrawContext ctx, VSConfig cfg) {
        double range = Math.max(1, cfg.oreRange);
        for (int[] h : VoidScopeClient.ORE.visible()) {
            int[] r = proj.projectBox(h[0], h[1], h[2], h[0] + 1, h[1] + 1, h[2] + 1);
            if (r == null || !proj.onScreen(r)) continue;
            int cx = (r[0] + r[2]) / 2, cy = (r[1] + r[3]) / 2;
            if (r[2] - r[0] < 3) { r[0] = cx - 1; r[2] = cx + 2; }
            if (r[3] - r[1] < 3) { r[1] = cy - 1; r[3] = cy + 2; }
            double dist = Math.sqrt(h[4]);
            int alpha = 0xFF - (int) (0x70 * Math.min(1.0, dist / range));
            Gfx.outline(ctx, r[0], r[1], r[2], r[3], Gfx.argb(alpha, cfg.color(cfg.oreTypeColor[h[3]])));
        }
    }

    private ItemStack[] icons;

    private static Item itemFor(StorageType t) {
        return switch (t) {
            case CHEST -> Items.CHEST;
            case TRAPPED -> Items.TRAPPED_CHEST;
            case ENDER -> Items.ENDER_CHEST;
            case BARREL -> Items.BARREL;
            case SHULKER -> Items.SHULKER_BOX;
            case HOPPER -> Items.HOPPER;
            case ANVIL -> Items.ANVIL;
            case FURNACE -> Items.FURNACE;
            case SPAWNER -> Items.SPAWNER;
            case DISPENSER -> Items.DISPENSER;
            case CUSTOM -> Items.AIR;
        };
    }

    private ItemStack icon(StorageType t) {
        if (icons == null) {
            icons = new ItemStack[StorageType.values().length];
            for (StorageType x : StorageType.values()) icons[x.ordinal()] = new ItemStack(itemFor(x));
        }
        return icons[t.ordinal()];
    }

    private void drawStorage(DrawContext ctx, TextRenderer tr, VSConfig cfg) {
        double r2 = (double) cfg.storageRange * cfg.storageRange;
        List<Cand> cand = new ArrayList<>();
        Map<String, VSConfig.CustomBlock> cmap = new HashMap<>();
        for (VSConfig.CustomBlock cb : cfg.customBlocks) if (cb.enabled) cmap.put(cb.id, cb);
        for (ChunkScanner.ChunkInfo info : VoidScopeClient.SCANNER.infos()) {
            for (ChunkScanner.Found f : info.found) {
                if (f.type == StorageType.CUSTOM) {
                    if (!cfg.customEsp || f.custom == null || !cmap.containsKey(f.custom)) continue;
                } else if (!cfg.storageEsp || !cfg.typeEnabled[f.type.ordinal()]) continue;
                double dx = f.x + 0.5 - proj.cx, dy = f.y + 0.5 - proj.cy, dz = f.z + 0.5 - proj.cz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 <= r2) cand.add(new Cand(f, d2));
            }
        }
        cand.sort(Comparator.comparingDouble(c -> c.d2));
        if (cand.size() > cfg.storageMaxBoxes) cand = cand.subList(0, cfg.storageMaxBoxes);

        int labels = 0, iconsDrawn = 0;
        double labelR2 = (double) cfg.storageLabelRange * cfg.storageLabelRange;
        double[] o = new double[3];
        for (Cand c : cand) {
            ChunkScanner.Found f = c.f;
            VSConfig.CustomBlock cb = f.type == StorageType.CUSTOM ? cmap.get(f.custom) : null;
            int col = cb != null ? cfg.color(cb.color) : cfg.color(cfg.typeColor[f.type.ordinal()]);
            int aFill = f.ghost ? 0x14 : 0x26, aLine = f.ghost ? 0x99 : 0xE0;

            int[] r = proj.projectBox(f.x, f.y, f.z, f.x + 1, f.y + 1, f.z + 1);
            int cx, cy;
            boolean pip;
            if (r == null) { // có đỉnh ở sau lưng (đứng rất sát) → dùng điểm giữa
                if (!proj.project(f.x + 0.5, f.y + 0.5, f.z + 0.5, o)) continue;
                cx = (int) o[0]; cy = (int) o[1];
                if (cx < -20 || cx > proj.W + 20 || cy < -20 || cy > proj.H + 20) continue;
                pip = true;
            } else {
                if (!proj.onScreen(r)) continue;
                cx = (r[0] + r[2]) / 2; cy = (r[1] + r[3]) / 2;
                boolean small = (r[2] - r[0] < 9) || (r[3] - r[1] < 9);
                pip = cfg.storagePips && small;
                if (!pip) { // kiểu khung thật (cũ): đảm bảo tối thiểu 3px để còn thấy
                    if (r[2] - r[0] < 3) { r[0] = cx - 1; r[2] = cx + 2; }
                    if (r[3] - r[1] < 3) { r[1] = cy - 1; r[3] = cy + 2; }
                }
            }

            boolean icon = false;
            if (pip) {
                ItemStack stack = cb != null ? customIcon(f.custom) : icon(f.type);
                if (cfg.storageIcons && iconsDrawn < 60 && !stack.isEmpty()) { // vẽ biểu tượng của chính khối đó
                    iconsDrawn++;
                    icon = true;
                    ctx.fill(cx - 10, cy - 10, cx + 10, cy + 10, f.ghost ? 0x90100A1F : 0xC0100A1F);
                    Gfx.outline(ctx, cx - 10, cy - 10, cx + 10, cy + 10, Gfx.argb(aLine, col));
                    ctx.drawItem(stack, cx - 8, cy - 8);
                } else {
                    Gfx.diamond(ctx, cx, cy, 4, 0xB0000000);
                    Gfx.diamond(ctx, cx, cy, 3, Gfx.argb(aLine, col));
                    if (!f.ghost) Gfx.diamond(ctx, cx, cy, 1, 0xFFFFFFFF);
                }
            } else {
                ctx.fill(r[0], r[1], r[2], r[3], Gfx.argb(aFill, col));
                Gfx.outline(ctx, r[0], r[1], r[2], r[3], Gfx.argb(aLine, col));
            }
            blocksDrawn++;

            if (labels < 25 && c.d2 <= labelR2) {
                labels++;
                int ly = pip ? cy - (icon ? 24 : 15) : r[1] - 12;
                String nm = cb != null ? BlockPicker.shortId(f.custom) : f.type.label;
                label(ctx, tr, "§f" + nm + (f.ghost ? " §8(nhớ)" : "") + " §7" + (int) Math.round(Math.sqrt(c.d2)) + "m", cx, ly, col);
            }
        }
    }

    // ---------------- marker chunk đáng ngờ ----------------

    private void drawMarkers(DrawContext ctx, TextRenderer tr, VSConfig cfg) {
        double[] o = new double[3], cam = new double[3];
        for (SusChunk s : VoidScopeClient.SCANNER.susSorted(proj.cx, proj.cz)) {
            int col = cfg.color(s.colorIndex());
            double dx = s.mx - proj.cx, dy = s.my - proj.cy, dz = s.mz - proj.cz;
            int dist = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
            String txt = "§e▲ §f" + shortText(s) + " §7" + dist + "m";
            if (proj.project(s.mx, s.my, s.mz, o) && o[0] > 8 && o[0] < proj.W - 8 && o[1] > 8 && o[1] < proj.H - 8) {
                int x = (int) o[0], y = (int) o[1];
                Gfx.diamond(ctx, x, y, 5, 0xC0000000);
                Gfx.diamond(ctx, x, y, 4, col);
                Gfx.diamond(ctx, x, y, 1, 0xFFFFFFFF);
                label(ctx, tr, txt, x, y - 18, col);
            } else if (cfg.susArrows) {
                proj.toCamera(s.mx, s.my, s.mz, cam);
                edgeMarker(ctx, tr, cam, col, "▲ " + dist + "m");
            }
        }
    }

    public static String shortText(SusChunk s) {
        StringBuilder sb = new StringBuilder();
        int h = s.get(StorageType.HOPPER);
        int st = s.get(StorageType.CHEST) + s.get(StorageType.TRAPPED) + s.get(StorageType.BARREL) + s.get(StorageType.SHULKER);
        if (h > 0) sb.append(h).append('H').append(' ');
        if (st > 0) sb.append(st).append('R').append(' ');
        if (s.get(StorageType.SPAWNER) > 0) sb.append(s.get(StorageType.SPAWNER)).append('S').append(' ');
        if (s.get(StorageType.ANVIL) > 0) sb.append(s.get(StorageType.ANVIL)).append('Đ').append(' ');
        return sb.toString().trim();
    }

    // ---------------- nhãn & mũi tên mép màn hình ----------------

    private void label(DrawContext ctx, TextRenderer tr, String text, int cx, int y, int accent) {
        int w = tr.getWidth(text);
        int x = cx - w / 2;
        ctx.fill(x - 3, y - 2, x + w + 3, y + 10, 0xB0100A1F);
        ctx.fill(x - 3, y - 2, x + w + 3, y - 1, accent);
        ctx.drawTextWithShadow(tr, text, x, y, 0xFFFFFFFF);
    }

    /** cam = {phải, lên, phía trước}. Vẽ chấm ở mép màn hình chỉ về hướng mục tiêu. */
    private void edgeMarker(DrawContext ctx, TextRenderer tr, double[] cam, int col, String text) {
        double dx = cam[0], dy = -cam[1];
        double len = Math.hypot(dx, dy);
        if (len < 1e-4) { dx = 0; dy = 1; len = 1; }
        dx /= len; dy /= len;
        int cx = proj.W / 2, cy = proj.H / 2, m = 16;
        double tx = dx == 0 ? 1e9 : ((dx > 0 ? proj.W - m : m) - cx) / dx;
        double ty = dy == 0 ? 1e9 : ((dy > 0 ? proj.H - m : m) - cy) / dy;
        double t = Math.min(tx, ty);
        int ex = (int) (cx + dx * t), ey = (int) (cy + dy * t);
        Gfx.disc(ctx, ex, ey, 5, 0xC0000000);
        Gfx.disc(ctx, ex, ey, 4, col);
        Gfx.line(ctx, ex, ey, (int) (ex - dx * 9), (int) (ey - dy * 9), col);
        int w = tr.getWidth(text);
        int lx = Math.max(2, Math.min(proj.W - w - 2, ex - w / 2));
        int ly = Math.max(2, Math.min(proj.H - 12, ey + (dy > 0 ? -16 : 8)));
        ctx.drawTextWithShadow(tr, text, lx, ly, col);
    }

    // ---------------- bảng thông tin ở góc ----------------

    private void drawPanel(DrawContext ctx, MinecraftClient mc, VSConfig cfg) {
        TextRenderer tr = mc.textRenderer;
        ChunkScanner sc = VoidScopeClient.SCANNER;
        List<String> lines = new ArrayList<>();
        lines.add("§b§lVOID§d§lSCOPE §a● ON");
        lines.add("§7Người: §f" + playersSeen + "  §7Khối: §f" + blocksDrawn + "  §7Chunk quét: §f" + sc.chunkCount());
        int gh = sc.ghostCount();
        lines.add("§7Sus chunk: " + (sc.susCount() > 0 ? "§e" : "§f") + sc.susCount() + (gh > 0 ? "  §8nhớ " + gh : "")
                + (VoidScopeClient.FREECAM.isActive() ? "  §d● FREECAM" : ""));
        long now = System.currentTimeMillis();
        for (ChunkScanner.Toast t : sc.toasts) {
            boolean blink = ((now / 350) & 1) == 0;
            lines.add((blink ? "§e" : "§6") + t.text);
        }
        int shown = 0;
        for (SusChunk s : sc.susSorted(mc.player.getX(), mc.player.getZ())) {
            if (shown++ >= 3) break;
            double dx = s.mx - mc.player.getX(), dz = s.mz - mc.player.getZ();
            lines.add("§e▲ §f" + (int) s.mx + "," + (int) s.mz + " §7" + shortText(s) + " §8" + (int) Math.sqrt(dx * dx + dz * dz) + "m");
        }
        int w = 0;
        for (String l : lines) w = Math.max(w, tr.getWidth(l));
        w += 14;
        int lh = 11, h = lines.size() * lh + 10;
        int W = mc.getWindow().getScaledWidth(), H = mc.getWindow().getScaledHeight();
        int x = (cfg.hudCorner == 1 || cfg.hudCorner == 3) ? W - w - 6 : 6;
        int y = (cfg.hudCorner >= 2) ? H - h - 46 : (cfg.hudCorner == 1 ? 40 : 6);

        Gfx.panel(ctx, x, y, w, h, 4, 0xC00D0719);
        Gfx.panelBorder(ctx, x, y, w, h, 4, 0xFF00E5FF, 0xFFFF3DDB, 0xFF3B2A66);
        for (int i = 0; i < lines.size(); i++)
            ctx.drawTextWithShadow(tr, lines.get(i), x + 7, y + 6 + i * lh, 0xFFFFFFFF);
    }
}
