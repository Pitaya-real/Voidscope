package com.voidscope;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Bảng điều khiển VoidScope: giao diện vẽ tay (vát góc, viền gradient neon), phông chữ riêng.
 * Tab đầu tiên là công tắc cho từng chức năng. Mọi thay đổi áp dụng ngay và được lưu khi đóng.
 */
public class VoidScopeScreen extends Screen {
    private interface Act { void run(); }
    private record SliderSpec(int x, int w, int min, int max, int step, IntConsumer set) {}
    private record Hit(int x, int y, int w, int h, Act act, SliderSpec slider) {}

    private static final int ACCENT = 0xFF00E5FF, ACCENT2 = 0xFFFF3DDB, TEXT = 0xFFE6E0FF,
            MUTED = 0xFF8C84B0, OFF = 0xFF3A3354;
    private static final String[] TABS = {"○ Chức năng", "● Người chơi", "■ Khối / Rương", "□ Tùy chỉnh",
            "▲ Sus chunk", "≡ Danh sách", "◆ Hiển thị", "◇ Ore Finder"};
    private static final int T_MOD = 0, T_PLAYERS = 1, T_STORAGE = 2, T_CUSTOM = 3, T_SUS = 4, T_LIST = 5, T_DISPLAY = 6, T_ORE = 7;
    private static final String[] PRESETS = {"respawn_anchor", "beacon", "tnt", "end_portal_frame", "trial_spawner", "vault"};
    private static final int ROW = 22;

    private final List<Hit> hits = new ArrayList<>();
    private final int[] scroll = new int[TABS.length];
    private SliderSpec dragging;
    private DrawContext g;
    private int tab, mx, my, contentH;
    private int px, py, pw, ph, side, cx0, cy0, cw, ch, viewTop, viewBottom;
    private TextFieldWidget friendField, blockField;
    private String flash = "";
    private long flashUntil;

    public VoidScopeScreen(Screen parent) { super(Text.literal("VoidScope")); }

    private static VSConfig cfg() { return VoidScopeClient.CONFIG; }

    @Override
    protected void init() {
        pw = Math.min(width - 6, 450);
        ph = Math.min(height - 6, 300);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        side = Math.min(100, pw / 4 + 22);
        cx0 = px + side + 10;
        cy0 = py + 36;
        cw = pw - side - 20;
        ch = ph - 36 - 10;
        friendField = new TextFieldWidget(textRenderer, cx0 + 4, cy0 + ch - 20, cw - 78, 18, Text.literal("Tên"));
        friendField.setMaxLength(16);
        addDrawableChild(friendField);
        blockField = new TextFieldWidget(textRenderer, cx0 + 4, cy0 + ch - 20, cw - 78, 18, Text.literal("Khối"));
        blockField.setMaxLength(40);
        addDrawableChild(blockField);
    }

    // =============== vẽ ===============

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        g = ctx; mx = mouseX; my = mouseY;
        hits.clear();
        VSConfig cfg = cfg();

        ctx.fill(0, 0, width, height, 0x88050010);
        Gfx.panel(ctx, px + 2, py + 3, pw, ph, 9, 0x70000000);
        Gfx.panel(ctx, px, py, pw, ph, 9, 0xF2110A22);
        Gfx.panelBorder(ctx, px, py, pw, ph, 9, ACCENT, ACCENT2, 0xFF3B2A66);

        // đầu bảng
        ctx.drawTextWithShadow(textRenderer, "§b§lVOID§d§lSCOPE", px + 14, py + 9, 0xFFFFFFFF);
        ctx.drawTextWithShadow(textRenderer, "§8radar · ESP · sus chunk", px + 14 + textRenderer.getWidth("§lVOIDSCOPE") + 10, py + 9, 0xFFFFFFFF);
        Gfx.hGradient(ctx, px + 12, py + 25, px + pw - 12, py + 26, ACCENT, ACCENT2);
        int closeX = px + pw - 26;
        boolean hc = hov(closeX, py + 5, 16, 16);
        ctx.fill(closeX, py + 5, closeX + 16, py + 21, hc ? 0x55FF3D5E : 0x22FFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "x", closeX + 8, py + 9, 0xFFFFFFFF);
        hits.add(new Hit(closeX, py + 5, 16, 16, this::close, null));

        // thanh bên
        ctx.fill(px + 8, cy0 - 2, px + side + 4, py + ph - 10, 0x40000000);
        for (int i = 0; i < TABS.length; i++) {
            int ty = cy0 + i * 20, tx = px + 10, tw = side - 4;
            boolean sel = i == tab, h = hov(tx, ty, tw, 20);
            if (sel) {
                ctx.fill(tx, ty, tx + tw, ty + 20, 0x40A66BFF);
                ctx.fill(tx, ty, tx + 2, ty + 20, ACCENT);
            } else if (h) ctx.fill(tx, ty, tx + tw, ty + 20, 0x22FFFFFF);
            ctx.drawTextWithShadow(textRenderer, TABS[i], tx + 7, ty + 6, sel ? ACCENT : (h ? TEXT : MUTED));
            final int idx = i;
            hits.add(new Hit(tx, ty, tw, 20, () -> { tab = idx; dragging = null; }, null));
        }
        if (ph >= 250) {
            ctx.drawTextWithShadow(textRenderer, "§8RShift: mở bảng", px + 12, py + ph - 34, 0xFFFFFFFF);
            ctx.drawTextWithShadow(textRenderer, "§8U: bật/tắt nhanh", px + 12, py + ph - 23, 0xFFFFFFFF);
        }

        // nội dung (có cuộn)
        boolean inputTab = tab == T_PLAYERS || tab == T_CUSTOM;
        viewTop = cy0;
        viewBottom = cy0 + ch - (inputTab ? 24 : 0);
        friendField.visible = tab == T_PLAYERS;
        blockField.visible = tab == T_CUSTOM;
        ctx.enableScissor(cx0 - 4, viewTop, cx0 + cw + 4, viewBottom);
        int y = viewTop - scroll[tab];
        y = switch (tab) {
            case T_MOD -> tabModules(y, cfg);
            case T_PLAYERS -> tabPlayers(y, cfg);
            case T_STORAGE -> tabStorage(y, cfg);
            case T_CUSTOM -> tabCustom(y, cfg);
            case T_SUS -> tabSus(y, cfg);
            case T_LIST -> tabList(y);
            case T_ORE -> tabOre(y, cfg);
            default -> tabDisplay(y, cfg);
        };
        ctx.disableScissor();
        contentH = y + scroll[tab] - viewTop;
        int viewH = viewBottom - viewTop;
        scroll[tab] = Math.max(0, Math.min(scroll[tab], Math.max(0, contentH - viewH)));
        if (contentH > viewH) { // thanh cuộn
            int bh = Math.max(14, viewH * viewH / contentH);
            int by = viewTop + (viewH - bh) * scroll[tab] / Math.max(1, contentH - viewH);
            ctx.fill(cx0 + cw + 2, viewTop, cx0 + cw + 4, viewBottom, 0x30FFFFFF);
            ctx.fill(cx0 + cw + 2, by, cx0 + cw + 4, by + bh, ACCENT);
        }

        if (inputTab) { // ô nhập cố định ở đáy + nút thêm
            int bx = cx0 + cw - 70, by = cy0 + ch - 20;
            boolean h = hov(bx, by, 70, 18);
            ctx.fill(bx, by, bx + 70, by + 18, h ? 0x55A66BFF : 0x33A66BFF);
            Gfx.outline(ctx, bx, by, bx + 70, by + 18, ACCENT2);
            ctx.drawCenteredTextWithShadow(textRenderer, tab == T_PLAYERS ? "+ Bạn bè" : "+ Thêm", bx + 35, by + 5, 0xFFFFFFFF);
            hits.add(new Hit(bx, by, 70, 18, tab == T_PLAYERS ? this::addFriend : this::addCustomFromField, null));
        }

        super.render(ctx, mouseX, mouseY, delta); // vẽ ô nhập chữ

        if (System.currentTimeMillis() < flashUntil)
            ctx.drawCenteredTextWithShadow(textRenderer, flash, px + pw / 2, py + ph + 6 > height - 12 ? py + ph - 12 : py + ph + 6, 0xFFFFFFFF);
    }

    // =============== các tab ===============

    private int tabModules(int y, VSConfig c) {
        MinecraftClient mc = MinecraftClient.getInstance();
        y = section(y, "BẬT / TẮT CHỨC NĂNG");
        y = toggle(y, "VoidScope (công tắc tổng)", c.enabled, v -> { c.enabled = v; if (!v) VoidScopeClient.FREECAM.disable(mc); });
        y = toggle(y, "ESP người chơi", c.playerEsp, v -> c.playerEsp = v);
        y = toggle(y, "ESP rương / hopper / đe...", c.storageEsp, v -> c.storageEsp = v);
        y = toggle(y, "ESP khối tùy chỉnh", c.customEsp, v -> c.customEsp = v);
        y = toggle(y, "Ore Finder (đoán theo seed)", c.oreEsp, v -> c.oreEsp = v);
        y = toggle(y, "Quét sus chunk (stash / farm)", c.susEnabled, v -> { c.susEnabled = v; reeval(); });
        y = toggle(y, "Freecam (phím G)", VoidScopeClient.FREECAM.isActive(), v -> VoidScopeClient.FREECAM.toggle(mc));
        y = toggle(y, "Bảng thông tin ở góc", c.hud, v -> c.hud = v);
        y = button(y, "Tắt tất cả chức năng", ACCENT2, () -> {
            c.playerEsp = false; c.storageEsp = false; c.customEsp = false; c.oreEsp = false; c.susEnabled = false; c.hud = false;
            VoidScopeClient.FREECAM.disable(mc);
            flash("Đã tắt tất cả chức năng.");
        });
        y = note(y, "Mỗi chức năng có thêm tùy chọn riêng ở các tab bên.");
        return y;
    }

    private int tabPlayers(int y, VSConfig c) {
        y = section(y, "ESP NGƯỜI CHƠI");
        y = toggle(y, "Bật ESP người chơi", c.playerEsp, v -> c.playerEsp = v);
        y = toggle(y, "Đường nối (tracer)", c.playerTracer, v -> c.playerTracer = v);
        y = toggle(y, "Hiện tên", c.playerName, v -> c.playerName = v);
        y = toggle(y, "Hiện khoảng cách", c.playerDistance, v -> c.playerDistance = v);
        y = toggle(y, "Thanh máu", c.playerHealth, v -> c.playerHealth = v);
        y = toggle(y, "Mũi tên khi ngoài màn hình", c.playerArrows, v -> c.playerArrows = v);
        y = choice(y, "Kiểu khung", new String[]{"Khung góc", "Khung đầy"}, c.boxStyle, i -> c.boxStyle = i);
        y = slider(y, "Tầm xa", c.playerRange, 32, 512, 16, " block", v -> c.playerRange = v);
        y = colorRow(y, "Màu người chơi", c.playerColor, i -> c.playerColor = i);
        y = colorRow(y, "Màu bạn bè", c.friendColor, i -> c.friendColor = i);
        y = section(y, "BẠN BÈ (đổi màu riêng)");
        if (c.friends.isEmpty()) y = note(y, "Chưa có. Gõ tên ở ô dưới rồi bấm \"+ Bạn bè\".");
        for (String f : new ArrayList<>(c.friends)) {
            if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
            g.drawTextWithShadow(textRenderer, "§a" + f, cx0 + 6, y + 6, 0xFFFFFFFF);
            int bx = cx0 + cw - 22;
            g.fill(bx, y + 3, bx + 16, y + 17, hov(bx, y + 3, 16, 14) ? 0x66FF3D5E : 0x33FF3D5E);
            g.drawCenteredTextWithShadow(textRenderer, "x", bx + 8, y + 6, 0xFFFFFFFF);
            reg(bx, y + 3, 16, 14, () -> c.removeFriend(f), null);
            y += ROW;
        }
        return y;
    }

    private int tabStorage(int y, VSConfig c) {
        y = section(y, "ESP KHỐI");
        y = toggle(y, "Bật ESP khối", c.storageEsp, v -> c.storageEsp = v);
        y = toggle(y, "Nhớ vị trí đã từng thấy", c.storageMemory, v -> c.storageMemory = v);
        y = toggle(y, "Chấm đánh dấu khi ở xa", c.storagePips, v -> c.storagePips = v);
        y = toggle(y, "Biểu tượng khối khi ở xa", c.storageIcons, v -> c.storageIcons = v);
        y = slider(y, "Tầm xa", c.storageRange, 16, 512, 16, " block", v -> c.storageRange = v);
        y = slider(y, "Số khung tối đa", c.storageMaxBoxes, 50, 800, 25, "", v -> c.storageMaxBoxes = v);
        y = slider(y, "Hiện nhãn trong tầm", c.storageLabelRange, 0, 64, 4, " block", v -> c.storageLabelRange = v);
        y = note(y, "Game chỉ vẽ rương/shulker trong ~64 block, biểu tượng giúp thấy khối ở xa.");
        y = section(y, "LOẠI KHỐI (bật/tắt + màu)");
        for (StorageType t : StorageType.values()) if (t != StorageType.CUSTOM) y = typeRow(y, c, t);
        y = section(y, "BỘ NHỚ");
        y = button(y, "Xóa bộ nhớ khối", ACCENT2, () -> { VoidScopeClient.SCANNER.clearAll(); flash("Đã xóa bộ nhớ khối."); });
        return y;
    }

    private int tabCustom(int y, VSConfig c) {
        y = section(y, "ESP KHỐI TÙY CHỈNH");
        y = toggle(y, "Bật ESP khối tùy chỉnh", c.customEsp, v -> c.customEsp = v);
        y = note(y, "Gõ tên khối (vd: anchor) ở ô dưới rồi bấm \"+ Thêm\".");
        y = note(y, "Đừng thêm khối quá phổ biến (đá, đất...) sẽ gây lag.");
        y = section(y, "GỢI Ý NHANH");
        int x = cx0 + 4, yy = y;
        for (String id : PRESETS) {
            int w = textRenderer.getWidth(id) + 12;
            if (x + w > cx0 + cw - 4) { x = cx0 + 4; yy += 18; }
            boolean h = hovRow(x, yy, w, 15);
            g.fill(x, yy, x + w, yy + 15, h ? 0x55A66BFF : 0x33A66BFF);
            Gfx.outline(g, x, yy, x + w, yy + 15, 0xFF5A4A99);
            g.drawTextWithShadow(textRenderer, id, x + 6, yy + 3, TEXT);
            final String full = "minecraft:" + id;
            reg(x, yy, w, 15, () -> addCustom(full), null);
            x += w + 4;
        }
        y = yy + 22;
        y = section(y, "DANH SÁCH (" + c.customBlocks.size() + ")");
        if (c.customBlocks.isEmpty()) y = note(y, "Chưa có khối nào.");
        for (VSConfig.CustomBlock b : new ArrayList<>(c.customBlocks)) {
            boolean on = b.enabled;
            if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
            int removeX = cx0 + cw - 20, sx = removeX - 34, chipX = sx - 32;
            g.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(BlockPicker.shortId(b.id), chipX - cx0 - 14), cx0 + 6, y + 6, on ? TEXT : MUTED);
            g.fill(chipX - 1, y + 4, chipX + 25, y + 18, 0xFF000000);
            g.fill(chipX, y + 5, chipX + 24, y + 17, c.color(b.color));
            switchAt(sx, y + 5, on);
            g.fill(removeX, y + 3, removeX + 16, y + 17, hov(removeX, y + 3, 16, 14) ? 0x66FF3D5E : 0x33FF3D5E);
            g.drawCenteredTextWithShadow(textRenderer, "x", removeX + 8, y + 6, 0xFFFFFFFF);
            reg(cx0, y, chipX - cx0 - 2, ROW - 2, () -> b.enabled = !on, null);
            reg(chipX - 2, y, 30, ROW - 2, () -> b.color = (b.color + 1) % VSConfig.PALETTE.length, null);
            reg(sx - 2, y, 34, ROW - 2, () -> b.enabled = !on, null);
            reg(removeX, y + 3, 16, 14, () -> c.removeCustom(b.id), null);
            y += ROW;
        }
        return y;
    }

    private int tabSus(int y, VSConfig c) {
        y = section(y, "PHÁT HIỆN CHUNK ĐÁNG NGỜ");
        y = toggle(y, "Bật quét sus chunk", c.susEnabled, v -> { c.susEnabled = v; reeval(); });
        y = slider(y, "Bán kính quét", c.susScanRadius, 4, 24, 1, " chunk", v -> c.susScanRadius = v);
        y = section(y, "NGƯỠNG (chạm 1 ngưỡng là bị gắn cờ)");
        y = slider(y, "Hopper ≥", c.susHopper, 1, 100, 1, "", v -> { c.susHopper = v; reeval(); });
        y = slider(y, "Rương/thùng/shulker ≥", c.susStorage, 1, 100, 1, "", v -> { c.susStorage = v; reeval(); });
        y = slider(y, "Spawner ≥", c.susSpawner, 1, 20, 1, "", v -> { c.susSpawner = v; reeval(); });
        y = slider(y, "Đe ≥", c.susAnvil, 1, 30, 1, "", v -> { c.susAnvil = v; reeval(); });
        y = slider(y, "Lò nung ≥", c.susFurnace, 1, 100, 1, "", v -> { c.susFurnace = v; reeval(); });
        y = section(y, "THÔNG BÁO");
        y = toggle(y, "Báo trong chat", c.susChat, v -> c.susChat = v);
        y = toggle(y, "Marker trên màn hình", c.susMarkers, v -> c.susMarkers = v);
        y = toggle(y, "Mũi tên chỉ hướng sus chunk", c.susArrows, v -> c.susArrows = v);
        y = note(y, "Chunk tự nhiên (làng, hầm mỏ, dinh thự) có thể báo nhầm.");
        return y;
    }

    private int tabList(int y) {
        MinecraftClient mc = MinecraftClient.getInstance();
        List<SusChunk> list = mc.player == null ? new ArrayList<>()
                : VoidScopeClient.SCANNER.susSorted(mc.player.getX(), mc.player.getZ());
        y = section(y, "ĐANG PHÁT HIỆN: " + list.size() + " chunk");
        y = button(y, "Xóa danh sách", ACCENT2, () -> { VoidScopeClient.SCANNER.clearSus(); flash("Đã xóa danh sách."); });
        if (list.isEmpty()) y = note(y, "Chưa có chunk đáng ngờ trong vùng đã tải.");
        for (SusChunk s : list) {
            boolean h = hov(cx0, y, cw, 36);
            g.fill(cx0, y, cx0 + cw, y + 34, h ? 0x30FFFFFF : 0x1CFFFFFF);
            g.fill(cx0, y, cx0 + 2, y + 34, cfg().color(s.colorIndex()));
            double dx = s.mx - mc.player.getX(), dz = s.mz - mc.player.getZ();
            String where = (int) s.mx + ", " + (int) s.my + ", " + (int) s.mz;
            g.drawTextWithShadow(textRenderer, "§e▲ §f" + where + " §8· " + (int) Math.sqrt(dx * dx + dz * dz) + "m", cx0 + 8, y + 5, 0xFFFFFFFF);
            g.drawTextWithShadow(textRenderer, "§7" + textRenderer.trimToWidth(s.reasons, cw - 70), cx0 + 8, y + 19, 0xFFFFFFFF);
            int bx = cx0 + cw - 44, by = y + 8;
            g.fill(bx, by, bx + 38, by + 16, hov(bx, by, 38, 16) ? 0x66A66BFF : 0x33A66BFF);
            Gfx.outline(g, bx, by, bx + 38, by + 16, ACCENT);
            g.drawCenteredTextWithShadow(textRenderer, "Copy", bx + 19, by + 4, 0xFFFFFFFF);
            final String copy = (int) s.mx + " " + (int) s.my + " " + (int) s.mz;
            reg(bx, by, 38, 16, () -> { mc.keyboard.setClipboard(copy); flash("Đã copy: " + copy); }, null);
            y += 38;
        }
        return y;
    }

    private int tabDisplay(int y, VSConfig c) {
        MinecraftClient mc = MinecraftClient.getInstance();
        y = section(y, "FREECAM  (phím G)");
        y = toggle(y, "Bật Freecam", VoidScopeClient.FREECAM.isActive(), v -> VoidScopeClient.FREECAM.toggle(mc));
        y = toggle(y, "Hiện khung thân thể khi freecam", c.freecamSelf, v -> c.freecamSelf = v);
        y = slider(y, "Tốc độ bay", c.freecamSpeed, 1, 40, 1, "", v -> c.freecamSpeed = v);
        y = note(y, "Chuột phải/trái vẫn theo hướng nhìn của nhân vật.");
        y = section(y, "BẢNG THÔNG TIN");
        y = toggle(y, "Bảng thông tin ở góc", c.hud, v -> c.hud = v);
        y = choice(y, "Vị trí bảng", new String[]{"Trên-trái", "Trên-phải", "Dưới-trái", "Dưới-phải"}, c.hudCorner, i -> c.hudCorner = i);
        y = toggle(y, "Thông báo nổi (toast)", c.hudToasts, v -> c.hudToasts = v);
        y = section(y, "GIAO DIỆN & HIỆU CHỈNH");
        y = slider(y, "Bù FOV (độ)", c.fovAdjust, -30, 30, 1, "°", v -> c.fovAdjust = v);
        y = note(y, "Nếu khung bị lệch khi chạy/sprint, chỉnh số này.");
        y = section(y, "KHÁC");
        y = toggle(y, "Bật VoidScope (tổng)", c.enabled, v -> c.enabled = v);
        y = button(y, "Đặt lại mặc định", ACCENT2, () -> {
            VoidScopeClient.CONFIG = new VSConfig();
            VoidScopeClient.CONFIG.sanitize();
            VoidScopeClient.CONFIG.configVersion = 3;
            VoidScopeClient.CONFIG.save();
            flash("Đã đặt lại mặc định.");
        });
        return y;
    }

    private int tabOre(int y, VSConfig c) {
        y = section(y, "ORE FINDER (đoán theo seed)");
        y = toggle(y, "Bật Ore Finder", c.oreEsp, v -> c.oreEsp = v);
        y = note(y, "Seed: " + c.oreSeed + "  (đổi: /vs ore seed <số>)");
        y = slider(y, "Tầm xa", c.oreRange, 16, 128, 4, " block", v -> c.oreRange = v);
        y = slider(y, "Số khung tối đa", c.oreMax, 20, 600, 10, "", v -> c.oreMax = v);
        y = slider(y, "Độ cao Y tối thiểu", c.oreMinY, -64, 320, 4, "", v -> c.oreMinY = v);
        y = slider(y, "Độ cao Y tối đa", c.oreMaxY, -64, 320, 4, "", v -> c.oreMaxY = v);
        y = section(y, "LOẠI QUẶNG (bật/tắt + màu)");
        for (OreSim.Ore o : OreSim.Ore.values()) y = oreRow(y, c, o);
        y = section(y, "ĐỘ KHỚP VỚI THẾ GIỚI THẬT");
        for (String s : VoidScopeClient.ORE.status()) y = note(y, s);
        y = button(y, "Hiệu chỉnh lại", ACCENT2, () -> { VoidScopeClient.ORE.recalibrate(); flash("Đang hiệu chỉnh lại..."); });
        return y;
    }

    private int oreRow(int y, VSConfig c, OreSim.Ore o) {
        int i = o.ordinal();
        boolean on = c.oreTypeEnabled[i];
        if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
        g.drawTextWithShadow(textRenderer, o.label, cx0 + 6, y + 6, on ? TEXT : MUTED);
        int sx = cx0 + cw - 34, chipX = sx - 34;
        switchAt(sx, y + 5, on);
        g.fill(chipX - 1, y + 4, chipX + 25, y + 18, 0xFF000000);
        g.fill(chipX, y + 5, chipX + 24, y + 17, c.color(c.oreTypeColor[i]));
        reg(cx0, y, cw - 72, ROW - 2, () -> c.oreTypeEnabled[i] = !on, null);
        reg(chipX - 2, y, 30, ROW - 2, () -> c.oreTypeColor[i] = (c.oreTypeColor[i] + 1) % VSConfig.PALETTE.length, null);
        reg(sx - 2, y, 34, ROW - 2, () -> c.oreTypeEnabled[i] = !on, null);
        return y + ROW;
    }

    // =============== điều khiển ===============

    private boolean hov(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean hovRow(int x, int y, int w, int h) {
        return hov(x, y, w, h) && my >= viewTop && my < viewBottom;
    }

    private void reg(int x, int y, int w, int h, Act a, SliderSpec s) {
        if (y < viewTop - 1 || y + h > viewBottom + 1) return;
        hits.add(new Hit(x, y, w, h, a, s));
    }

    private int section(int y, String title) {
        g.drawTextWithShadow(textRenderer, title, cx0 + 4, y + 4, ACCENT2);
        int w = textRenderer.getWidth(title);
        g.fill(cx0 + w + 10, y + 9, cx0 + cw - 4, y + 10, 0x55FF3DDB);
        return y + 19;
    }

    private int note(int y, String text) {
        g.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(text, cw - 8), cx0 + 4, y + 2, MUTED);
        return y + 14;
    }

    private int toggle(int y, String label, boolean v, Consumer<Boolean> set) {
        if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
        g.drawTextWithShadow(textRenderer, label, cx0 + 6, y + 6, TEXT);
        switchAt(cx0 + cw - 34, y + 5, v);
        reg(cx0, y, cw, ROW - 2, () -> set.accept(!v), null);
        return y + ROW;
    }

    private void switchAt(int sx, int sy, boolean v) {
        int sw = 28, sh = 12;
        Gfx.pill(g, sx, sy, sw, sh, v ? ACCENT : OFF);
        int kx = v ? sx + sw - sh + 1 : sx + 1;
        g.fill(kx, sy + 1, kx + sh - 2, sy + sh - 1, 0xFFFFFFFF);
    }

    private int choice(int y, String label, String[] opts, int cur, IntConsumer set) {
        if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
        g.drawTextWithShadow(textRenderer, label, cx0 + 6, y + 6, TEXT);
        String t = opts[Math.floorMod(cur, opts.length)];
        int w = textRenderer.getWidth(t) + 14, bx = cx0 + cw - w - 6;
        g.fill(bx, y + 3, bx + w, y + 17, 0x33A66BFF);
        Gfx.outline(g, bx, y + 3, bx + w, y + 17, ACCENT);
        g.drawCenteredTextWithShadow(textRenderer, t, bx + w / 2, y + 6, 0xFFFFFFFF);
        reg(cx0, y, cw, ROW - 2, () -> set.accept((cur + 1) % opts.length), null);
        return y + ROW;
    }

    private int colorRow(int y, String label, int idx, IntConsumer set) {
        if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
        g.drawTextWithShadow(textRenderer, label, cx0 + 6, y + 6, TEXT);
        String name = VSConfig.PALETTE_NAMES[Math.floorMod(idx, VSConfig.PALETTE.length)];
        int chipX = cx0 + cw - 30;
        g.drawTextWithShadow(textRenderer, name, chipX - 6 - textRenderer.getWidth(name), y + 6, MUTED);
        g.fill(chipX - 1, y + 4, chipX + 25, y + 18, 0xFF000000);
        g.fill(chipX, y + 5, chipX + 24, y + 17, cfg().color(idx));
        reg(cx0, y, cw, ROW - 2, () -> set.accept((idx + 1) % VSConfig.PALETTE.length), null);
        return y + ROW;
    }

    private int typeRow(int y, VSConfig c, StorageType t) {
        int o = t.ordinal();
        boolean on = c.typeEnabled[o];
        if (hovRow(cx0, y, cw, ROW - 2)) g.fill(cx0, y, cx0 + cw, y + ROW - 2, 0x22FFFFFF);
        g.drawTextWithShadow(textRenderer, t.label, cx0 + 6, y + 6, on ? TEXT : MUTED);
        int sx = cx0 + cw - 34, chipX = sx - 34;
        switchAt(sx, y + 5, on);
        g.fill(chipX - 1, y + 4, chipX + 25, y + 18, 0xFF000000);
        g.fill(chipX, y + 5, chipX + 24, y + 17, c.color(c.typeColor[o]));
        reg(cx0, y, cw - 72, ROW - 2, () -> c.typeEnabled[o] = !on, null);
        reg(chipX - 2, y, 30, ROW - 2, () -> c.typeColor[o] = (c.typeColor[o] + 1) % VSConfig.PALETTE.length, null);
        reg(sx - 2, y, 34, ROW - 2, () -> c.typeEnabled[o] = !on, null);
        return y + ROW;
    }

    private int slider(int y, String label, int val, int min, int max, int step, String unit, IntConsumer set) {
        g.drawTextWithShadow(textRenderer, label, cx0 + 6, y + 2, TEXT);
        String vs = val + unit;
        g.drawTextWithShadow(textRenderer, vs, cx0 + cw - 6 - textRenderer.getWidth(vs), y + 2, ACCENT);
        int tx = cx0 + 28, tw = cw - 56, ty = y + 17;
        g.fill(tx, ty, tx + tw, ty + 4, 0xFF2A2342);
        int fw = (int) (tw * (val - min) / (float) (max - min));
        Gfx.hGradient(g, tx, ty, tx + Math.max(0, fw), ty + 4, ACCENT, ACCENT2);
        g.fill(tx + fw - 2, ty - 2, tx + fw + 3, ty + 6, 0xFFFFFFFF);
        smallBtn(cx0 + 4, y + 12, 18, 14, "-", () -> set.accept(Math.max(min, val - step)));
        smallBtn(cx0 + cw - 22, y + 12, 18, 14, "+", () -> set.accept(Math.min(max, val + step)));
        reg(tx - 2, y + 11, tw + 4, 16, null, new SliderSpec(tx, tw, min, max, step, set));
        return y + 31;
    }

    private void smallBtn(int x, int y, int w, int h, String t, Act a) {
        boolean hv = hovRow(x, y, w, h);
        g.fill(x, y, x + w, y + h, hv ? 0x66A66BFF : 0x33A66BFF);
        Gfx.outline(g, x, y, x + w, y + h, 0xFF5A4A99);
        g.drawCenteredTextWithShadow(textRenderer, t, x + w / 2, y + 3, 0xFFFFFFFF);
        reg(x, y, w, h, a, null);
    }

    private int button(int y, String text, int col, Act a) {
        int bx = cx0 + 4, bw = cw - 8;
        boolean h = hovRow(bx, y, bw, 18);
        g.fill(bx, y, bx + bw, y + 18, h ? Gfx.argb(0x55, col) : Gfx.argb(0x2A, col));
        Gfx.outline(g, bx, y, bx + bw, y + 18, col);
        g.drawCenteredTextWithShadow(textRenderer, text, bx + bw / 2, y + 5, 0xFFFFFFFF);
        reg(bx, y, bw, 18, a, null);
        return y + 24;
    }

    // =============== thao tác ===============

    private void flash(String s) { flash = s; flashUntil = System.currentTimeMillis() + 2500; }

    private void reeval() {
        MinecraftClient mc = MinecraftClient.getInstance();
        VoidScopeClient.SCANNER.reevaluateAll(mc, cfg());
    }

    private void addFriend() {
        String n = friendField.getText().trim();
        if (n.isEmpty()) { flash("Hãy nhập tên người chơi."); return; }
        if (cfg().addFriend(n)) { flash("Đã thêm bạn: " + n); friendField.setText(""); }
        else flash("Đã có trong danh sách.");
    }

    private void addCustomFromField() {
        String q = blockField.getText().trim();
        if (q.isEmpty()) { flash("Hãy nhập tên khối (vd: anchor)."); return; }
        List<String> m = BlockPicker.find(q);
        if (m.isEmpty()) { flash("Không tìm thấy khối: " + q); return; }
        if (m.size() > 1) {
            flash("Nhiều khối khớp: " + String.join(", ", m.subList(0, Math.min(3, m.size()))) + " ... gõ rõ hơn.");
            return;
        }
        if (addCustom(m.get(0))) blockField.setText("");
    }

    private boolean addCustom(String id) {
        if (cfg().addCustom(id)) { flash("Đã thêm: " + id); return true; }
        flash("Đã có trong danh sách (hoặc danh sách đã đầy).");
        return false;
    }

    private void applySlider(SliderSpec s, double mouseX) {
        double t = (mouseX - s.x()) / (double) s.w();
        t = Math.max(0, Math.min(1, t));
        int raw = s.min() + (int) Math.round(t * (s.max() - s.min()) / s.step()) * s.step();
        s.set().accept(Math.max(s.min(), Math.min(s.max(), raw)));
    }

    public boolean mouseClicked(Click click, boolean doubled) {
        double x = click.x(), y = click.y();
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                if (h.slider() != null) { dragging = h.slider(); applySlider(dragging, x); }
                else if (h.act() != null) h.act().run();
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (dragging != null) { applySlider(dragging, click.x()); return true; }
        return false;
    }

    public boolean mouseReleased(Click click) {
        boolean was = dragging != null;
        dragging = null;
        return was;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll[tab] = Math.max(0, scroll[tab] - (int) (verticalAmount * 20));
        return true;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        VoidScopeClient.CONFIG.sanitize();
        VoidScopeClient.CONFIG.save();
        reeval();
        if (client != null) client.setScreen(null);
    }
}
