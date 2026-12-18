package com.voidscope;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.*;

/**
 * Quét các chunk đã tải: ghi lại vị trí rương/hopper/đe/... và đánh giá chunk "đáng ngờ".
 * Chỉ dùng dữ liệu mà server đã gửi cho client, không gửi gói tin nào.
 */
public final class ChunkScanner {
    public static final class Found {
        public final int x, y, z;
        public final StorageType type;
        public String custom;   // id khối nếu type == CUSTOM
        public boolean ghost;   // true = hiện không còn thấy (server ẩn/đã rời xa) nhưng từng thấy
        Found(int x, int y, int z, StorageType type) { this.x = x; this.y = y; this.z = z; this.type = type; }
    }

    public static final class ChunkInfo {
        public final int cx, cz;
        public long lastScan;
        public boolean loaded = true;
        public final int[] counts = new int[StorageType.values().length];
        public final List<Found> found = new ArrayList<>();
        ChunkInfo(int cx, int cz) { this.cx = cx; this.cz = cz; }
        void add(int x, int y, int z, StorageType t) { found.add(new Found(x, y, z, t)); counts[t.ordinal()]++; }
        void addCustom(int x, int y, int z, String id) {
            Found f = new Found(x, y, z, StorageType.CUSTOM);
            f.custom = id;
            addRaw(f);
        }
        void addRaw(Found f) { found.add(f); counts[f.type.ordinal()]++; }
    }

    public static final class Toast {
        public final String text; public final int colorIdx; public final long until;
        Toast(String text, int colorIdx, long until) { this.text = text; this.colorIdx = colorIdx; this.until = until; }
    }

    private static final int RESCAN_TICKS = 100;

    private final Map<Long, ChunkInfo> infos = new HashMap<>();
    private final Map<Long, SusChunk> sus = new LinkedHashMap<>();
    private final ArrayDeque<SusChunk> pending = new ArrayDeque<>();
    public final List<Toast> toasts = new ArrayList<>();

    private final Set<Block> customSet = new HashSet<>();
    private final Map<Block, String> customIds = new HashMap<>();
    private ClientWorld lastWorld;
    private long tick, nextBuild, nextNotify;
    private List<int[]> order;
    private int cursor;

    // ---------- truy cập dữ liệu ----------

    public Collection<ChunkInfo> infos() { return infos.values(); }
    public int susCount() { return sus.size(); }
    public int chunkCount() { return infos.size(); }

    public int blockCount() {
        int n = 0;
        for (ChunkInfo i : infos.values()) n += i.found.size();
        return n;
    }

    /** Danh sách chunk đáng ngờ, gần người chơi nhất lên đầu. */
    public List<SusChunk> susSorted(double px, double pz) {
        List<SusChunk> l = new ArrayList<>(sus.values());
        l.sort(Comparator.comparingDouble(s -> {
            double dx = s.blockX() - px, dz = s.blockZ() - pz;
            return dx * dx + dz * dz;
        }));
        return l;
    }

    public void clearSus() { sus.clear(); pending.clear(); }

    /** Xóa toàn bộ bộ nhớ khối và danh sách sus chunk. */
    public void clearAll() { infos.clear(); sus.clear(); pending.clear(); toasts.clear(); order = null; cursor = 0; }

    public int ghostCount() {
        int n = 0;
        for (ChunkInfo i : infos.values()) for (Found f : i.found) if (f.ghost) n++;
        return n;
    }

    /** Thống kê theo loại: số đang thấy / số đang nhớ / khoảng cách gần nhất. Dùng để kiểm tra server có ẩn khối hay không. */
    public List<String> describeTypes(double px, double py, double pz) {
        int n = StorageType.values().length;
        int[] live = new int[n], ghost = new int[n];
        double[] near = new double[n];
        Arrays.fill(near, Double.MAX_VALUE);
        for (ChunkInfo i : infos.values()) {
            for (Found f : i.found) {
                int o = f.type.ordinal();
                if (f.ghost) ghost[o]++; else live[o]++;
                double dx = f.x + 0.5 - px, dy = f.y + 0.5 - py, dz = f.z + 0.5 - pz;
                near[o] = Math.min(near[o], Math.sqrt(dx * dx + dy * dy + dz * dz));
            }
        }
        List<String> out = new ArrayList<>();
        for (StorageType t : StorageType.values()) {
            int o = t.ordinal();
            if (live[o] + ghost[o] == 0) continue;
            out.add("§f" + t.label + "§7: " + live[o] + " thấy" + (ghost[o] > 0 ? " §8(+" + ghost[o] + " nhớ)" : "")
                    + " §7gần nhất " + (int) near[o] + "m");
        }
        return out;
    }

    public void reevaluateAll(MinecraftClient mc, VSConfig cfg) {
        for (ChunkInfo i : new ArrayList<>(infos.values())) evaluate(cfg, i, true);
    }

    private void reset() {
        infos.clear(); sus.clear(); pending.clear(); toasts.clear(); order = null; cursor = 0;
    }

    // ---------- vòng lặp mỗi tick ----------

    public void tick(MinecraftClient mc, VSConfig cfg) {
        ClientWorld w = mc.world;
        ClientPlayerEntity p = mc.player;
        if (w == null || p == null) {
            if (lastWorld != null) { reset(); lastWorld = null; }
            return;
        }
        if (w != lastWorld) { reset(); lastWorld = w; }
        tick++;
        long now = System.currentTimeMillis();
        toasts.removeIf(t -> t.until < now);
        drainNotifications(p, cfg);

        if (!cfg.enabled || !(cfg.storageEsp || cfg.susEnabled || cfg.customEsp)) return;
        rebuildCustom(cfg);
        if (order == null) {
            if (tick < nextBuild) return;
            buildOrder(mc, p, cfg);
        }
        int budget = 3, iter = 0;
        while (cursor < order.size() && budget > 0 && iter++ < 300) {
            int[] c = order.get(cursor++);
            long key = ChunkPos.toLong(c[0], c[1]);
            WorldChunk ch = w.getChunkManager().getWorldChunk(c[0], c[1]);
            ChunkInfo old = infos.get(key);
            if (ch == null) {
                if (old != null) old.loaded = false;   // giữ lại làm "bộ nhớ"
                continue;
            }
            if (old != null && old.loaded && tick - old.lastScan < RESCAN_TICKS) continue;
            scan(cfg, p, ch, key);
            budget--;
        }
        if (cursor >= order.size()) { order = null; nextBuild = tick + 10; }
    }

    private void rebuildCustom(VSConfig cfg) {
        customSet.clear(); customIds.clear();
        if (!cfg.customEsp) return;
        for (VSConfig.CustomBlock cb : cfg.customBlocks) {
            if (!cb.enabled) continue;
            Block b = BlockPicker.block(cb.id);
            if (b != null) { customSet.add(b); customIds.put(b, cb.id); }
        }
    }

    private void buildOrder(MinecraftClient mc, ClientPlayerEntity p, VSConfig cfg) {
        int r = Math.max(cfg.susEnabled ? cfg.susScanRadius : 0, (cfg.storageEsp || cfg.customEsp) ? (cfg.storageRange >> 4) + 1 : 0);
        r = Math.max(2, Math.min(r, mc.options.getViewDistance().getValue()));
        int pcx = p.getChunkPos().x, pcz = p.getChunkPos().z;
        List<int[]> list = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) list.add(new int[]{pcx + dx, pcz + dz, dx * dx + dz * dz});
        list.sort(Comparator.comparingInt(a -> a[2]));
        order = list;
        cursor = 0;
        // dọn chunk quá xa để tiết kiệm bộ nhớ
        int far = Math.max(r + 4, 64);
        infos.values().removeIf(i -> Math.abs(i.cx - pcx) > far || Math.abs(i.cz - pcz) > far);
        sus.values().removeIf(s -> Math.abs(s.cx - pcx) > far || Math.abs(s.cz - pcz) > far);
        int total = 0;
        for (ChunkInfo i : infos.values()) total += i.found.size();
        if (total > 30000) { // quá nhiều: bỏ các chunk xa nhất
            List<ChunkInfo> l = new ArrayList<>(infos.values());
            l.sort(Comparator.comparingInt(i -> -(Math.abs(i.cx - pcx) + Math.abs(i.cz - pcz))));
            for (ChunkInfo i : l) {
                if (total <= 30000) break;
                total -= i.found.size();
                long k = ChunkPos.toLong(i.cx, i.cz);
                infos.remove(k); sus.remove(k);
            }
        }
    }

    // ---------- quét 1 chunk ----------

    private static StorageType classify(BlockState st) {
        Block b = st.getBlock();
        if (b == Blocks.TRAPPED_CHEST) return StorageType.TRAPPED;
        if (b == Blocks.CHEST) return StorageType.CHEST;
        if (b == Blocks.ENDER_CHEST) return StorageType.ENDER;
        if (b == Blocks.BARREL) return StorageType.BARREL;
        if (b instanceof ShulkerBoxBlock) return StorageType.SHULKER;
        if (b == Blocks.HOPPER) return StorageType.HOPPER;
        if (b == Blocks.FURNACE || b == Blocks.BLAST_FURNACE || b == Blocks.SMOKER) return StorageType.FURNACE;
        if (b == Blocks.SPAWNER) return StorageType.SPAWNER;
        if (b == Blocks.DISPENSER || b == Blocks.DROPPER) return StorageType.DISPENSER;
        return null;
    }

    private void scan(VSConfig cfg, ClientPlayerEntity p, WorldChunk ch, long key) {
        ChunkInfo info = new ChunkInfo(ch.getPos().x, ch.getPos().z);
        info.lastScan = tick;

        boolean needStorage = cfg.storageEsp || cfg.susEnabled;
        if (needStorage) {
            List<Map.Entry<BlockPos, BlockEntity>> bes = new ArrayList<>(ch.getBlockEntities().entrySet());
            for (Map.Entry<BlockPos, BlockEntity> e : bes) {
                StorageType t = classify(e.getValue().getCachedState());
                if (t != null) info.add(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ(), t);
            }
        }

        // Đe và khối tùy chỉnh không phải block entity nên quét theo section (chỉ section có chứa chúng)
        ChunkSection[] secs = ch.getSectionArray();
        int bottom = ch.getBottomSectionCoord();
        int sx = ch.getPos().getStartX(), sz = ch.getPos().getStartZ();
        boolean needCustom = cfg.customEsp && !customSet.isEmpty();
        int customCount = 0;
        for (int i = 0; i < secs.length; i++) {
            ChunkSection sec = secs[i];
            if (sec == null || sec.isEmpty()) continue;
            boolean anvil = needStorage && sec.hasAny(s -> s.isIn(BlockTags.ANVIL));
            boolean custom = needCustom && customCount < 400 && sec.hasAny(s -> customSet.contains(s.getBlock()));
            if (!anvil && !custom) continue;
            int by = (bottom + i) << 4;
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        BlockState st = sec.getBlockState(x, y, z);
                        if (anvil && st.isIn(BlockTags.ANVIL)) info.add(sx + x, by + y, sz + z, StorageType.ANVIL);
                        if (custom && customCount < 400 && customSet.contains(st.getBlock())) {
                            info.addCustom(sx + x, by + y, sz + z, customIds.get(st.getBlock()));
                            customCount++;
                        }
                    }
        }

        // Giữ lại những khối từng thấy nhưng lần quét này không còn thấy (server có thể ẩn rương/shulker khi ở xa)
        ChunkInfo old = infos.get(key);
        if (cfg.storageMemory && old != null) {
            Set<Long> live = new HashSet<>();
            for (Found f : info.found) live.add(BlockPos.asLong(f.x, f.y, f.z));
            for (Found f : old.found) {
                if (live.contains(BlockPos.asLong(f.x, f.y, f.z))) continue;
                double dx = f.x + 0.5 - p.getX(), dy = f.y + 0.5 - p.getY(), dz = f.z + 0.5 - p.getZ();
                if (dx * dx + dy * dy + dz * dz <= 9.0) continue; // đứng sát mà vẫn không thấy → khối đã biến mất
                Found g = new Found(f.x, f.y, f.z, f.type);
                g.custom = f.custom;
                g.ghost = true;
                info.addRaw(g);
            }
        }
        infos.put(key, info);
        evaluate(cfg, info, false);
    }

    // ---------- đánh giá "sus" ----------

    private static int rule(int count, int threshold, String name, StringBuilder sb) {
        if (count < threshold) return 0;
        if (sb.length() > 0) sb.append(", ");
        sb.append(count).append(' ').append(name);
        double ratio = count / (double) threshold;
        return ratio >= 4 ? 3 : (ratio >= 2 ? 2 : 1);
    }

    private void evaluate(VSConfig cfg, ChunkInfo info, boolean silent) {
        long key = ChunkPos.toLong(info.cx, info.cz);
        if (!cfg.susEnabled) { sus.remove(key); return; }
        int[] c = info.counts;
        int storage = c[StorageType.CHEST.ordinal()] + c[StorageType.TRAPPED.ordinal()]
                + c[StorageType.BARREL.ordinal()] + c[StorageType.SHULKER.ordinal()];
        StringBuilder sb = new StringBuilder();
        int[] lv = {
                rule(c[StorageType.HOPPER.ordinal()], cfg.susHopper, "hopper", sb),
                rule(storage, cfg.susStorage, "rương/thùng", sb),
                rule(c[StorageType.SPAWNER.ordinal()], cfg.susSpawner, "spawner", sb),
                rule(c[StorageType.ANVIL.ordinal()], cfg.susAnvil, "đe", sb),
                rule(c[StorageType.FURNACE.ordinal()], cfg.susFurnace, "lò", sb) };
        int level = 0, triggered = 0;
        for (int l : lv) { if (l > 0) { triggered++; level = Math.max(level, l); } }
        if (triggered == 0) { sus.remove(key); return; }
        if (triggered >= 2) level = Math.min(3, level + 1);

        double sx = 0, sy = 0, sz = 0;
        for (Found f : info.found) { sx += f.x + 0.5; sy += f.y + 0.5; sz += f.z + 0.5; }
        int n = Math.max(1, info.found.size());

        SusChunk s = sus.get(key);
        boolean isNew = s == null;
        int oldLevel = isNew ? 0 : s.level;
        if (isNew) { s = new SusChunk(info.cx, info.cz); s.foundTick = tick; sus.put(key, s); }
        s.counts = c.clone();
        s.level = level;
        s.reasons = sb.toString();
        s.mx = sx / n; s.my = sy / n; s.mz = sz / n;
        if (!silent && (isNew || level > oldLevel) && !pending.contains(s)) pending.add(s);
    }

    // ---------- thông báo (chat + toast), tối đa 1 tin / 15 tick để không spam ----------

    private void drainNotifications(ClientPlayerEntity p, VSConfig cfg) {
        if (pending.isEmpty() || tick < nextNotify) return;
        SusChunk s = pending.poll();
        if (s == null || !sus.containsValue(s)) return;
        nextNotify = tick + 15;
        double dx = s.mx - p.getX(), dz = s.mz - p.getZ();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        String where = (int) s.mx + ", " + (int) s.my + ", " + (int) s.mz;
        if (cfg.susChat) {
            p.sendMessage(Text.literal("§5[§dVoidScope§5] §e▲ Chunk đáng ngờ §7(" + s.levelName() + ") §f"
                    + where + " §7- " + s.reasons + " §8(cách " + dist + "m)"), false);
        }
        if (cfg.hudToasts) {
            toasts.add(new Toast("▲ " + s.reasons + " @ " + (int) s.mx + "," + (int) s.mz, s.colorIndex(),
                    System.currentTimeMillis() + 9000));
            while (toasts.size() > 3) toasts.remove(0);
        }
    }
}
