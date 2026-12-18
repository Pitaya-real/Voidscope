package com.voidscope;

/** Các loại khối được định vị. defaultColor là chỉ số trong bảng màu VSConfig.PALETTE. */
public enum StorageType {
    CHEST("Rương", 2, true, true),
    TRAPPED("Rương bẫy", 5, true, true),
    ENDER("Rương Ender", 7, true, false),
    BARREL("Thùng", 4, true, true),
    SHULKER("Shulker", 1, true, true),
    HOPPER("Hopper", 0, true, false),
    ANVIL("Đe", 6, true, false),
    FURNACE("Lò nung", 9, false, false),
    SPAWNER("Spawner", 3, true, false),
    DISPENSER("Dispenser/Dropper", 8, false, false),
    /** Khối do người chơi tự thêm (danh sách tùy chỉnh trong GUI). */
    CUSTOM("Tùy chỉnh", 4, false, false);

    public final String label;
    public final int defaultColor;
    public final boolean defaultOn;
    /** true = tính vào số "kho chứa" (rương, rương bẫy, thùng, shulker). */
    public final boolean storage;

    StorageType(String label, int defaultColor, boolean defaultOn, boolean storage) {
        this.label = label; this.defaultColor = defaultColor; this.defaultOn = defaultOn; this.storage = storage;
    }
}
