package com.voidscope;

/** Một chunk bị đánh giá là đáng ngờ (farm/base/stash). */
public final class SusChunk {
    public final int cx, cz;
    public int[] counts = new int[StorageType.values().length];
    public int level = 1;               // 1 = nhẹ, 2 = vừa, 3 = rất cao
    public String reasons = "";
    public double mx, my, mz;           // tâm của các khối đếm được (để đặt marker)
    public long foundTick;

    public SusChunk(int cx, int cz) { this.cx = cx; this.cz = cz; }

    public int get(StorageType t) { return counts[t.ordinal()]; }

    public int blockX() { return (cx << 4) + 8; }
    public int blockZ() { return (cz << 4) + 8; }

    /** Mã màu theo mức: vàng / cam / đỏ (chỉ số trong PALETTE). */
    public int colorIndex() { return level >= 3 ? 5 : (level == 2 ? 4 : 2); }

    public String levelName() { return level >= 3 ? "CAO" : (level == 2 ? "VỪA" : "NHẸ"); }
}
