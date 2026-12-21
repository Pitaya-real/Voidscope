package com.voidscope;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Cấu hình lưu tại config/voidscope/config.json */
public class VSConfig {
    /** Một khối do người chơi tự thêm vào ESP tùy chỉnh. */
    public static class CustomBlock {
        public String id = "minecraft:respawn_anchor";
        public boolean enabled = true;
        public int color = 4;
        public CustomBlock() {}
        public CustomBlock(String id, int color) { this.id = id; this.color = color; }
    }
    /** Bảng màu (RGB). Mọi ô chọn màu trong GUI đều xoay vòng qua bảng này. */
    public static final int[] PALETTE = {
            0x00E5FF, 0xFF3DDB, 0xFFC83D, 0x7CFF4D, 0xFF8A3D,
            0xFF4D5E, 0xF2F2FF, 0xA66BFF, 0x2EFFB4, 0xFF7AA8 };
    public static final String[] PALETTE_NAMES = {
            "Xanh lơ", "Hồng neon", "Vàng", "Xanh lá", "Cam", "Đỏ", "Trắng", "Tím", "Ngọc", "Hồng nhạt" };

    public int configVersion = 0;
    public boolean enabled = true;

    // --- ESP người chơi ---
    public boolean playerEsp = false;
    public boolean playerTracer = true;
    public boolean playerName = true;
    public boolean playerDistance = true;
    public boolean playerHealth = true;
    public boolean playerArrows = true;
    public int playerRange = 256;
    public int playerColor = 5;
    public int friendColor = 3;
    public int boxStyle = 0; // 0 = khung góc, 1 = khung đầy
    public List<String> friends = new ArrayList<>();

    // --- ESP khối ---
    public boolean storageEsp = false;
    public int storageRange = 160;
    public int storageMaxBoxes = 300;
    public int storageLabelRange = 40;
    public boolean oreEsp = false;        // Ore Finder (đoán theo seed)
    public long oreSeed = 6608149111735331168L;
    public boolean[] oreTypeEnabled;
    public int[] oreTypeColor;
    public int oreRange = 48;
    public int oreMax = 250;
    public int oreMinY = -64;
    public int oreMaxY = 80;
    public boolean customEsp = false;     // ESP khối tùy chỉnh
    public List<CustomBlock> customBlocks = new ArrayList<>();
    public boolean storageMemory = true;
    public boolean storagePips = true;    // chấm đánh dấu khi khối ở xa (khung quá nhỏ)
    public boolean storageIcons = true;   // biểu tượng của khối khi ở xa  // nhớ vị trí khối đã từng thấy (kể cả khi server ẩn lại)
    public boolean[] typeEnabled;
    public int[] typeColor;

    // --- Sus chunk (stash / farm finder) ---
    public boolean susEnabled = false;
    public int susScanRadius = 12;
    public int susHopper = 10;
    public int susStorage = 12;
    public int susSpawner = 3;
    public int susAnvil = 4;
    public int susFurnace = 16;
    public boolean susChat = true;
    public boolean susMarkers = true;
    public boolean susArrows = true;      // mũi tên chỉ hướng khi sus chunk ngoài màn hình

    // --- Hiển thị ---
    public boolean hud = false;
    public int hudCorner = 1; // 0 trên-trái, 1 trên-phải, 2 dưới-trái, 3 dưới-phải
    public boolean hudToasts = true;
    public int fovAdjust = 0;
    public boolean freecamSelf = true;    // hiện khung thân thể thật khi freecam
    public int freecamSpeed = 8; // đơn vị 0.1 block/tick (8 = 16 block/giây)

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("voidscope").resolve("config.json");
    }

    public static VSConfig load() {
        VSConfig c = null;
        try {
            Path p = path();
            if (Files.exists(p)) c = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), VSConfig.class);
        } catch (Exception e) {
            System.err.println("[VoidScope] Không đọc được config, dùng mặc định: " + e);
        }
        if (c == null) c = new VSConfig();
        if (c.configVersion < 3) { // từ bản này: mọi chức năng mặc định TẮT, người dùng tự bật trong GUI
            c.playerEsp = false; c.storageEsp = false; c.susEnabled = false; c.hud = false; c.customEsp = false;
        }
        if (c.configVersion < 2) { // bản cũ: nâng tầm nhìn mặc định
            c.storageRange = Math.max(c.storageRange, 160);
            c.storageLabelRange = Math.max(c.storageLabelRange, 40);
            c.configVersion = 2;
        }
        c.configVersion = 3;
        c.sanitize();
        c.save();
        return c;
    }

    public void save() {
        try {
            Path p = path();
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[VoidScope] Không lưu được config: " + e);
        }
    }

    public void sanitize() {
        int n = StorageType.values().length;
        if (typeEnabled == null || typeEnabled.length != n) {
            boolean[] old = typeEnabled;
            typeEnabled = new boolean[n];
            for (StorageType t : StorageType.values())
                typeEnabled[t.ordinal()] = (old != null && t.ordinal() < old.length) ? old[t.ordinal()] : t.defaultOn;
        }
        if (typeColor == null || typeColor.length != n) {
            int[] old = typeColor;
            typeColor = new int[n];
            for (StorageType t : StorageType.values())
                typeColor[t.ordinal()] = (old != null && t.ordinal() < old.length) ? old[t.ordinal()] : t.defaultColor;
        }
        int on = OreSim.Ore.values().length;
        if (oreTypeEnabled == null || oreTypeEnabled.length != on) {
            oreTypeEnabled = new boolean[on];
            oreTypeEnabled[OreSim.Ore.DIAMOND.ordinal()] = true; // mặc định chỉ kim cương để đỡ rối
        }
        if (oreTypeColor == null || oreTypeColor.length != on) {
            oreTypeColor = new int[on];
            for (OreSim.Ore o : OreSim.Ore.values()) oreTypeColor[o.ordinal()] = o.defaultColor;
        }
        for (int i = 0; i < on; i++) oreTypeColor[i] = Math.floorMod(oreTypeColor[i], PALETTE.length);
        oreRange = clamp(oreRange, 16, 128);
        oreMax = clamp(oreMax, 20, 600);
        oreMinY = clamp(oreMinY, -64, 320);
        oreMaxY = clamp(oreMaxY, -64, 320);
        if (oreMinY > oreMaxY) oreMinY = oreMaxY;
        if (customBlocks == null) customBlocks = new ArrayList<>();
        customBlocks.removeIf(b -> b == null || b.id == null || b.id.isBlank());
        while (customBlocks.size() > 40) customBlocks.remove(customBlocks.size() - 1);
        for (CustomBlock b : customBlocks) b.color = Math.floorMod(b.color, PALETTE.length);
        for (int i = 0; i < n; i++) typeColor[i] = Math.floorMod(typeColor[i], PALETTE.length);
        if (friends == null) friends = new ArrayList<>();
        playerColor = Math.floorMod(playerColor, PALETTE.length);
        friendColor = Math.floorMod(friendColor, PALETTE.length);
        boxStyle = Math.max(0, Math.min(1, boxStyle));
        hudCorner = Math.max(0, Math.min(3, hudCorner));
        playerRange = clamp(playerRange, 16, 512);
        storageRange = clamp(storageRange, 8, 512);
        storageMaxBoxes = clamp(storageMaxBoxes, 10, 1000);
        storageLabelRange = clamp(storageLabelRange, 0, 96);
        susScanRadius = clamp(susScanRadius, 2, 32);
        susHopper = clamp(susHopper, 1, 500);
        susStorage = clamp(susStorage, 1, 500);
        susSpawner = clamp(susSpawner, 1, 100);
        susAnvil = clamp(susAnvil, 1, 100);
        susFurnace = clamp(susFurnace, 1, 500);
        fovAdjust = clamp(fovAdjust, -30, 30);
        freecamSpeed = clamp(freecamSpeed, 1, 40);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    public int color(int idx) { return 0xFF000000 | PALETTE[Math.floorMod(idx, PALETTE.length)]; }

    public boolean isFriend(String name) {
        for (String f : friends) if (f.equalsIgnoreCase(name)) return true;
        return false;
    }

    public boolean addCustom(String id) {
        for (CustomBlock b : customBlocks) if (b.id.equalsIgnoreCase(id)) return false;
        if (customBlocks.size() >= 40) return false;
        customBlocks.add(new CustomBlock(id, 4));
        return true;
    }

    public boolean removeCustom(String id) {
        return customBlocks.removeIf(b -> b.id.equalsIgnoreCase(id));
    }

    public boolean addFriend(String name) {
        if (name == null || name.isBlank() || isFriend(name)) return false;
        friends.add(name.trim());
        return true;
    }

    public boolean removeFriend(String name) {
        return friends.removeIf(f -> f.equalsIgnoreCase(name));
    }
}
