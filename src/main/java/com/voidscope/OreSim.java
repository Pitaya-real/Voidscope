package com.voidscope;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;

import java.util.*;

/**
 * Ore Finder theo seed: tự chạy lại thuật toán sinh quặng của Minecraft (Overworld) để đoán vị trí quặng,
 * kể cả ở chunk server chưa gửi. Tự viết, không dùng mã của mod nào khác.
 *
 * Nguyên lý: mỗi chunk có "hạt giống trang trí" tính từ seed thế giới + toạ độ chunk; mỗi loại quặng (feature)
 * lấy hạt giống riêng = hạt giống chunk + chỉ số feature + 10000 * bước sinh (6 = quặng ngầm).
 * Vì chỉ số feature phụ thuộc danh sách quần xã nên mod tự "hiệu chỉnh": thử nhiều chỉ số rồi chọn chỉ số
 * cho kết quả khớp nhất với các chunk đã tải thật.
 */
public final class OreSim {
    public enum Ore {
        COAL("Than", 6), IRON("Sắt", 4), GOLD("Vàng", 2), REDSTONE("Redstone", 5),
        DIAMOND("Kim cương", 0), LAPIS("Lapis", 7), COPPER("Đồng", 9);
        public final String label; public final int defaultColor;
        Ore(String label, int defaultColor) { this.label = label; this.defaultColor = defaultColor; }
    }

    private static final int BOTTOM = -64, TOP = 320, STEP = 6, MAX_CAND = 70;

    private static final class LongList {
        long[] a = new long[64]; int n;
        void add(long v) { if (n == a.length) a = Arrays.copyOf(a, n * 2); a[n++] = v; }
        void clear() { n = 0; }
        long[] toArray() { return Arrays.copyOf(a, n); }
    }

    /** Một feature quặng (cấu hình theo bản 1.18+). discards/maxYs: các biến thể cần thử nếu chưa chắc giá trị. */
    private static final class Feat {
        final String name; final Ore ore; final int countMin, countMax, rarity; final boolean trap;
        final int minY, size, defIndex; final float[] discards; final int[] maxYs;
        Feat(String name, Ore ore, int c0, int c1, int rarity, boolean trap, int minY, int[] maxYs, int size, float[] discards, int def) {
            this.name = name; this.ore = ore; this.countMin = c0; this.countMax = c1; this.rarity = rarity; this.trap = trap;
            this.minY = minY; this.maxYs = maxYs; this.size = size; this.discards = discards; this.defIndex = def;
        }
        int variants() { return discards.length * maxYs.length; }
        float discard(int v) { return discards[v / maxYs.length]; }
        int maxY(int v) { return maxYs[v % maxYs.length]; }
        boolean randomDependsOnTerrain() { for (float d : discards) if (d > 0f && d < 1f) return true; return false; }
    }

    private static Feat f(String n, Ore o, int c0, int c1, int rar, boolean trap, int y0, int[] y1, int size, float[] d, int def) {
        return new Feat(n, o, c0, c1, rar, trap, y0, y1, size, d, def);
    }

    private static final float[] D0 = {0f}, D5 = {0.5f}, D7 = {0.7f}, D1 = {1f};

    private static final Feat[] FEATS = {
        f("coal_upper", Ore.COAL, 30, 30, 0, false, 136, new int[]{319, 320}, 17, new float[]{0f, 0.5f}, 9),
        f("coal_lower", Ore.COAL, 20, 20, 0, true, 0, new int[]{192}, 17, D5, 10),
        f("iron_upper", Ore.IRON, 90, 90, 0, true, 80, new int[]{384}, 9, D0, 11),
        f("iron_middle", Ore.IRON, 10, 10, 0, true, -24, new int[]{56}, 9, D0, 12),
        f("iron_small", Ore.IRON, 10, 10, 0, false, -64, new int[]{72}, 4, D0, 13),
        f("gold", Ore.GOLD, 4, 4, 0, true, -64, new int[]{32}, 9, D5, 15),
        f("gold_lower", Ore.GOLD, 0, 1, 0, false, -64, new int[]{-48}, 9, D5, 16),
        f("redstone", Ore.REDSTONE, 4, 4, 0, false, -64, new int[]{15}, 8, D0, 17),
        f("redstone_lower", Ore.REDSTONE, 8, 8, 0, true, -96, new int[]{-32}, 8, D0, 18),
        f("diamond", Ore.DIAMOND, 7, 7, 0, true, -144, new int[]{16}, 4, D5, 19),
        f("diamond_medium", Ore.DIAMOND, 2, 2, 0, false, -64, new int[]{-4}, 8, D5, 20),
        f("diamond_large", Ore.DIAMOND, 1, 1, 9, true, -144, new int[]{16}, 12, D7, 21),
        f("diamond_buried", Ore.DIAMOND, 4, 4, 0, true, -144, new int[]{16}, 8, D1, 22),
        f("lapis", Ore.LAPIS, 2, 2, 0, true, -32, new int[]{32}, 7, D0, 23),
        f("lapis_buried", Ore.LAPIS, 4, 4, 0, false, -64, new int[]{64}, 7, D1, 24),
        f("copper", Ore.COPPER, 16, 16, 0, true, -16, new int[]{112}, 10, D0, 25),
    };

    private static final class Entry {
        final long[][] pos = new long[Ore.values().length][];
        int mask;
        boolean withWorld;
    }

    private final Random rnd = new Random();
    private final Map<Long, Entry> cache = new HashMap<>();
    private final int[] fIndex = new int[FEATS.length], fVar = new int[FEATS.length];
    private final boolean[] fTried = new boolean[FEATS.length], fOk = new boolean[FEATS.length];
    private final float[] fMatch = new float[FEATS.length];
    private long seedInUse;
    private boolean seedSet;
    private long tick, nextBuild;
    private List<int[]> order;
    private int cursor;
    private List<int[]> visible = new ArrayList<>();
    private ClientWorld lastWorld;

    // hiệu chỉnh
    private List<int[]> calChunks;
    private int calFeature = -1, calCand, calVar, calChunkIdx;
    private int[] calHits, calTested;
    private final LongList tmp = new LongList();

    public OreSim() { resetAll(); }

    public List<int[]> visible() { return visible; }

    public void recalibrate() { resetAll(); }

    private void resetAll() {
        cache.clear(); order = null; cursor = 0; visible = new ArrayList<>();
        calChunks = null; calFeature = -1;
        for (int i = 0; i < FEATS.length; i++) {
            fIndex[i] = FEATS[i].defIndex; fVar[i] = 0; fTried[i] = false; fOk[i] = false; fMatch[i] = 0f;
        }
    }

    // ---------- khối thật ----------

    public static Ore oreOf(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.COAL_ORE || b == Blocks.DEEPSLATE_COAL_ORE) return Ore.COAL;
        if (b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE) return Ore.IRON;
        if (b == Blocks.GOLD_ORE || b == Blocks.DEEPSLATE_GOLD_ORE) return Ore.GOLD;
        if (b == Blocks.REDSTONE_ORE || b == Blocks.DEEPSLATE_REDSTONE_ORE) return Ore.REDSTONE;
        if (b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE) return Ore.DIAMOND;
        if (b == Blocks.LAPIS_ORE || b == Blocks.DEEPSLATE_LAPIS_ORE) return Ore.LAPIS;
        if (b == Blocks.COPPER_ORE || b == Blocks.DEEPSLATE_COPPER_ORE) return Ore.COPPER;
        return null;
    }

    private static boolean loaded(ClientWorld w, int x, int z) {
        return w.getChunkManager().isChunkLoaded(x >> 4, z >> 4);
    }

    private static boolean replaceable(BlockState s) {
        return oreOf(s) != null || s.isIn(BlockTags.STONE_ORE_REPLACEABLES) || s.isIn(BlockTags.DEEPSLATE_ORE_REPLACEABLES);
    }

    private static boolean target(ClientWorld w, int x, int y, int z) {
        if (w == null || !loaded(w, x, z)) return true;
        return replaceable(w.getBlockState(new BlockPos(x, y, z)));
    }

    private static boolean exposed(ClientWorld w, int x, int y, int z) {
        if (w == null) return false;
        int[][] d = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] o : d) {
            int nx = x + o[0], ny = y + o[1], nz = z + o[2];
            if (loaded(w, nx, nz) && w.getBlockState(new BlockPos(nx, ny, nz)).isAir()) return true;
        }
        return false;
    }

    // ---------- thuật toán sinh quặng ----------

    private long populationSeed(long worldSeed, int blockX, int blockZ) {
        rnd.setSeed(worldSeed);
        long l = rnd.nextLong() | 1L;
        long m = rnd.nextLong() | 1L;
        long n = (long) blockX * l + (long) blockZ * m ^ worldSeed;
        rnd.setSeed(n);
        return n;
    }

    /** Mô phỏng một feature quặng của một chunk, ghi các vị trí quặng vào out. w = null: coi mọi khối là đá. */
    private void simulate(ClientWorld w, long worldSeed, int cx, int cz, Feat f, int index, int variant, LongList out) {
        long pop = populationSeed(worldSeed, cx * 16, cz * 16);
        rnd.setSeed(pop + (long) index + (long) (10000 * STEP));
        int count;
        if (f.rarity > 0) {
            if (!(rnd.nextFloat() < 1.0F / (float) f.rarity)) return;
            count = 1;
        } else {
            count = f.countMin == f.countMax ? f.countMin : rnd.nextInt(f.countMax - f.countMin + 1) + f.countMin;
        }
        int maxY = f.maxY(variant);
        float discard = f.discard(variant);
        ClientWorld ww = f.randomDependsOnTerrain() ? w : null;
        for (int i = 0; i < count; i++) {
            int x = rnd.nextInt(16) + cx * 16;
            int z = rnd.nextInt(16) + cz * 16;
            int y;
            if (!f.trap) {
                y = rnd.nextInt(maxY - f.minY + 1) + f.minY;
            } else {
                int k = maxY - f.minY;
                int l = k / 2, m = k - l;
                y = f.minY + (rnd.nextInt(m + 1)) + (rnd.nextInt(l + 1));
            }
            vein(ww, f, discard, x, y, z, out);
        }
    }

    private void vein(ClientWorld w, Feat f, float discard, int ox, int oy, int oz, LongList out) {
        Random r = rnd;
        float fl = r.nextFloat() * (float) Math.PI;
        float g = (float) f.size / 8.0F;
        int i = MathHelper.ceil(((float) f.size / 16.0F * 2.0F + 1.0F) / 2.0F);
        double d = (double) ox + Math.sin((double) fl) * (double) g;
        double e = (double) ox - Math.sin((double) fl) * (double) g;
        double h = (double) oz + Math.cos((double) fl) * (double) g;
        double j = (double) oz - Math.cos((double) fl) * (double) g;
        double l = (double) (oy + r.nextInt(3) - 2);
        double m = (double) (oy + r.nextInt(3) - 2);
        int n = ox - MathHelper.ceil(g) - i;
        int o = oy - 2 - i;
        int p = oz - MathHelper.ceil(g) - i;
        int q = 2 * (MathHelper.ceil(g) + i);
        int rr = 2 * (2 + i);

        int k = f.size;
        BitSet bits = new BitSet(q * rr * q);
        double[] ds = new double[k * 4];
        for (int a = 0; a < k; a++) {
            float fr = (float) a / (float) k;
            double px = MathHelper.lerp((double) fr, d, e);
            double py = MathHelper.lerp((double) fr, l, m);
            double pz = MathHelper.lerp((double) fr, h, j);
            double hh = r.nextDouble() * (double) k / 16.0;
            double mm = ((double) (MathHelper.sin((float) Math.PI * fr) + 1.0F) * hh + 1.0) / 2.0;
            ds[a * 4] = px; ds[a * 4 + 1] = py; ds[a * 4 + 2] = pz; ds[a * 4 + 3] = mm;
        }
        for (int a = 0; a < k - 1; a++) {
            if (ds[a * 4 + 3] <= 0.0) continue;
            double ga = ds[a * 4 + 3];
            for (int b = a + 1; b < k; b++) {
                double hb = ds[b * 4 + 3];
                if (hb <= 0.0) continue;
                double dx = ds[a * 4] - ds[b * 4], dy = ds[a * 4 + 1] - ds[b * 4 + 1], dz = ds[a * 4 + 2] - ds[b * 4 + 2];
                double dr = ga - hb;
                if (dr * dr > dx * dx + dy * dy + dz * dz) {
                    if (dr > 0.0) ds[b * 4 + 3] = -1.0; else ds[a * 4 + 3] = -1.0;
                }
            }
        }
        for (int a = 0; a < k; a++) {
            double s = ds[a * 4 + 3];
            if (s < 0.0) continue;
            double t = ds[a * 4], u = ds[a * 4 + 1], v = ds[a * 4 + 2];
            int w0 = Math.max(MathHelper.floor(t - s), n);
            int aa = Math.max(MathHelper.floor(u - s), o);
            int ab = Math.max(MathHelper.floor(v - s), p);
            int ac = Math.max(MathHelper.floor(t + s), w0);
            int ad = Math.max(MathHelper.floor(u + s), aa);
            int ae = Math.max(MathHelper.floor(v + s), ab);
            for (int af = w0; af <= ac; af++) {
                double ag = ((double) af + 0.5 - t) / s;
                if (!(ag * ag < 1.0)) continue;
                for (int ah = aa; ah <= ad; ah++) {
                    double ai = ((double) ah + 0.5 - u) / s;
                    if (!(ag * ag + ai * ai < 1.0)) continue;
                    for (int aj = ab; aj <= ae; aj++) {
                        double ak = ((double) aj + 0.5 - v) / s;
                        if (!(ag * ag + ai * ai + ak * ak < 1.0) || ah < BOTTOM || ah >= TOP) continue;
                        int al = af - n + (ah - o) * q + (aj - p) * q * rr;
                        if (al < 0 || bits.get(al)) continue;
                        bits.set(al);
                        if (!target(w, af, ah, aj)) continue;
                        if (discard > 0f && discard < 1f) {
                            if (!(r.nextFloat() >= discard) && exposed(w, af, ah, aj)) continue;
                        } else if (discard >= 1f) {
                            if (exposed(w, af, ah, aj)) continue;
                        }
                        out.add(BlockPos.asLong(af, ah, aj));
                    }
                }
            }
        }
    }

    // ---------- vòng lặp mỗi tick ----------

    public void tick(MinecraftClient mc, VSConfig cfg) {
        ClientWorld w = mc.world;
        ClientPlayerEntity p = mc.player;
        if (w == null || p == null) { if (lastWorld != null) { resetAll(); lastWorld = null; } return; }
        if (w != lastWorld) { resetAll(); lastWorld = w; }
        if (!cfg.enabled || !cfg.oreEsp) { visible = new ArrayList<>(); return; }
        tick++;
        if (!seedSet || seedInUse != cfg.oreSeed) { seedInUse = cfg.oreSeed; seedSet = true; resetAll(); }

        calibrate(w, cfg, 3_000_000L);
        generate(w, p, cfg, 3_000_000L);
        if (tick % 4 == 0) visible = collect(w, p, cfg);
    }

    private int enabledMask(VSConfig cfg) {
        int m = 0;
        for (Ore o : Ore.values()) if (cfg.oreTypeEnabled[o.ordinal()]) m |= 1 << o.ordinal();
        return m;
    }

    private void generate(ClientWorld w, ClientPlayerEntity p, VSConfig cfg, long budgetNs) {
        long end = System.nanoTime() + budgetNs;
        int want = enabledMask(cfg);
        if (want == 0) return;
        if (order == null) {
            if (tick < nextBuild) return;
            int r = cfg.oreRange / 16 + 2;
            int pcx = p.getChunkPos().x, pcz = p.getChunkPos().z;
            List<int[]> l = new ArrayList<>();
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) l.add(new int[]{pcx + dx, pcz + dz, dx * dx + dz * dz});
            l.sort(Comparator.comparingInt(a -> a[2]));
            order = l; cursor = 0;
            final int far = r + 6;
            cache.keySet().removeIf(k -> Math.abs(ChunkPos.getPackedX(k) - pcx) > far || Math.abs(ChunkPos.getPackedZ(k) - pcz) > far);
        }
        while (cursor < order.size() && System.nanoTime() < end) {
            int[] c = order.get(cursor);
            long key = ChunkPos.toLong(c[0], c[1]);
            Entry e = cache.computeIfAbsent(key, k -> new Entry());
            boolean isLoaded = w.getChunkManager().isChunkLoaded(c[0], c[1]);
            int missing = want & ~e.mask;
            if (missing == 0 && isLoaded && !e.withWorld) missing = want;
            if (missing == 0) { cursor++; continue; }
            for (Ore o : Ore.values()) {
                if ((missing & (1 << o.ordinal())) == 0) continue;
                LongList out = new LongList();
                for (int fi = 0; fi < FEATS.length; fi++) {
                    if (FEATS[fi].ore == o) simulate(isLoaded ? w : null, cfg.oreSeed, c[0], c[1], FEATS[fi], fIndex[fi], fVar[fi], out);
                }
                e.pos[o.ordinal()] = out.toArray();
                e.mask |= 1 << o.ordinal();
            }
            e.withWorld = isLoaded;
            cursor++;
        }
        if (cursor >= order.size()) { order = null; nextBuild = tick + 20; }
    }

    private List<int[]> collect(ClientWorld w, ClientPlayerEntity p, VSConfig cfg) {
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        double r2 = (double) cfg.oreRange * cfg.oreRange;
        int pcx = p.getChunkPos().x, pcz = p.getChunkPos().z, rc = cfg.oreRange / 16 + 2;
        List<int[]> cand = new ArrayList<>();
        for (int dx = -rc; dx <= rc; dx++) {
            for (int dz = -rc; dz <= rc; dz++) {
                Entry e = cache.get(ChunkPos.toLong(pcx + dx, pcz + dz));
                if (e == null) continue;
                for (Ore o : Ore.values()) {
                    if (!cfg.oreTypeEnabled[o.ordinal()]) continue;
                    long[] arr = e.pos[o.ordinal()];
                    if (arr == null) continue;
                    for (long v : arr) {
                        int y = BlockPos.unpackLongY(v);
                        if (y < cfg.oreMinY || y > cfg.oreMaxY) continue;
                        int x = BlockPos.unpackLongX(v), z = BlockPos.unpackLongZ(v);
                        double ddx = x + 0.5 - px, ddy = y + 0.5 - py, ddz = z + 0.5 - pz;
                        double d2 = ddx * ddx + ddy * ddy + ddz * ddz;
                        if (d2 > r2) continue;
                        cand.add(new int[]{x, y, z, o.ordinal(), (int) d2});
                    }
                }
            }
        }
        cand.sort(Comparator.comparingInt(a -> a[4]));
        List<int[]> out = new ArrayList<>();
        for (int[] c : cand) {
            if (out.size() >= cfg.oreMax) break;
            if (loaded(w, c[0], c[2])) { // chunk đã tải: bỏ vị trí không thể có quặng (không khí, đất, nước...)
                BlockState s = w.getBlockState(new BlockPos(c[0], c[1], c[2]));
                Ore real = oreOf(s);
                if (real != null) { if (real.ordinal() != c[3]) continue; }
                else if (!replaceable(s)) continue;
            }
            out.add(c);
        }
        return out;
    }

    // ---------- hiệu chỉnh chỉ số feature bằng các chunk đã tải ----------

    private int nextToCalibrate(VSConfig cfg) {
        for (int i = 0; i < FEATS.length; i++)
            if (!fTried[i] && cfg.oreTypeEnabled[FEATS[i].ore.ordinal()]) return i;
        return -1;
    }

    private void calibrate(ClientWorld w, VSConfig cfg, long budgetNs) {
        long end = System.nanoTime() + budgetNs;
        if (calFeature < 0 && nextToCalibrate(cfg) < 0) return;
        if (calChunks == null) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player == null) return;
            int pcx = mc.player.getChunkPos().x, pcz = mc.player.getChunkPos().z;
            List<int[]> l = new ArrayList<>();
            for (int dx = -8; dx <= 8; dx++)
                for (int dz = -8; dz <= 8; dz++)
                    if (w.getChunkManager().isChunkLoaded(pcx + dx, pcz + dz)) l.add(new int[]{pcx + dx, pcz + dz, dx * dx + dz * dz});
            if (l.size() < 6) return;
            l.sort(Comparator.comparingInt(a -> a[2]));
            calChunks = new ArrayList<>(l.subList(0, Math.min(24, l.size())));
        }
        while (System.nanoTime() < end) {
            if (calFeature < 0) {
                calFeature = nextToCalibrate(cfg);
                if (calFeature < 0) return;
                int slots = FEATS[calFeature].variants() * MAX_CAND;
                calHits = new int[slots]; calTested = new int[slots];
                calCand = 0; calVar = 0; calChunkIdx = 0;
            }
            Feat f = FEATS[calFeature];
            int slot = calVar * MAX_CAND + calCand;
            int[] c = calChunks.get(calChunkIdx);
            tmp.clear();
            simulate(null, cfg.oreSeed, c[0], c[1], f, calCand, calVar, tmp);
            for (int i = 0; i < tmp.n; i++) {
                long v = tmp.a[i];
                int x = BlockPos.unpackLongX(v), y = BlockPos.unpackLongY(v), z = BlockPos.unpackLongZ(v);
                if (!loaded(w, x, z)) continue;
                calTested[slot]++;
                if (oreOf(w.getBlockState(new BlockPos(x, y, z))) == f.ore) calHits[slot]++;
            }
            if (++calChunkIdx >= calChunks.size()) {
                calChunkIdx = 0;
                if (++calCand >= MAX_CAND) {
                    calCand = 0;
                    if (++calVar >= f.variants()) { finishFeature(f, cfg); calFeature = -1; }
                }
            }
        }
    }

    private void finishFeature(Feat f, VSConfig cfg) {
        int fi = Arrays.asList(FEATS).indexOf(f);
        int best = -1, second = -1;
        for (int s = 0; s < calHits.length; s++) {
            if (best < 0 || calHits[s] > calHits[best]) { second = best; best = s; }
            else if (second < 0 || calHits[s] > calHits[second]) second = s;
        }
        fTried[fi] = true;
        if (best >= 0 && calHits[best] >= 4 && calHits[best] * 4 >= calTested[best]
                && (second < 0 || calHits[best] >= 2 * calHits[second])) {
            fIndex[fi] = best % MAX_CAND;
            fVar[fi] = best / MAX_CAND;
            fOk[fi] = true;
            fMatch[fi] = calHits[best] / (float) Math.max(1, calTested[best]);
            for (Entry e : cache.values()) e.mask &= ~(1 << f.ore.ordinal()); // tính lại quặng này
        }
    }

    // ---------- báo cáo ----------

    public List<String> status() {
        List<String> l = new ArrayList<>();
        int ok = 0, tried = 0;
        for (int i = 0; i < FEATS.length; i++) {
            if (fTried[i]) tried++;
            if (fOk[i]) ok++;
        }
        l.add("Đã hiệu chỉnh " + ok + "/" + tried + " feature đã thử (" + FEATS.length + " tổng)");
        for (int i = 0; i < FEATS.length; i++) {
            if (!fTried[i]) continue;
            l.add(FEATS[i].name + ": " + (fOk[i] ? "chỉ số " + fIndex[i] + ", khớp " + Math.round(fMatch[i] * 100) + "%" : "không khớp (dùng mặc định)"));
        }
        if (tried == 0) l.add("Chưa hiệu chỉnh: cần ≥ 6 chunk đã tải và bật ít nhất 1 loại quặng.");
        return l;
    }
}
