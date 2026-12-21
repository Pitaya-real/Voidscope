package com.voidscope;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.Consumer;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/** /voidscope (hoặc /vs) ... */
public final class VSCommands {
    private VSCommands() {}

    private static void say(CommandContext<FabricClientCommandSource> c, String s) {
        c.getSource().sendFeedback(Text.literal("§5[§dVoidScope§5] §r" + s));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> onOff(String name, String label, Consumer<Boolean> set) {
        return literal(name)
                .then(literal("on").executes(c -> { set.accept(true); VoidScopeClient.CONFIG.save(); say(c, "§a" + label + ": BẬT"); return 1; }))
                .then(literal("off").executes(c -> { set.accept(false); VoidScopeClient.CONFIG.save(); say(c, "§a" + label + ": TẮT"); return 1; }));
    }

    private static int oreType(CommandContext<FabricClientCommandSource> c, boolean on) {
        String n = StringArgumentType.getString(c, "name").toLowerCase();
        for (OreSim.Ore o : OreSim.Ore.values()) {
            if (o.name().toLowerCase().equals(n)) {
                VoidScopeClient.CONFIG.oreTypeEnabled[o.ordinal()] = on;
                VoidScopeClient.CONFIG.save();
                say(c, "§a" + o.label + ": " + (on ? "BẬT" : "TẮT"));
                return 1;
            }
        }
        say(c, "§eTên hợp lệ: coal, iron, gold, redstone, diamond, lapis, copper");
        return 0;
    }

    public static void register(CommandDispatcher<FabricClientCommandSource> d) {
        LiteralCommandNode<FabricClientCommandSource> root = d.register(literal("voidscope")
            .then(literal("gui").executes(c -> { VoidScopeClient.openGuiNextTick = true; return 1; }))
            .then(literal("toggle").executes(c -> {
                VoidScopeClient.CONFIG.enabled = !VoidScopeClient.CONFIG.enabled;
                VoidScopeClient.CONFIG.save();
                say(c, VoidScopeClient.CONFIG.enabled ? "§aBẬT" : "§cTẮT");
                return 1;
            }))
            .then(literal("freecam").executes(c -> { VoidScopeClient.FREECAM.toggle(MinecraftClient.getInstance()); return 1; }))
            .then(onOff("players", "ESP người chơi", v -> VoidScopeClient.CONFIG.playerEsp = v))
            .then(onOff("storage", "ESP khối", v -> VoidScopeClient.CONFIG.storageEsp = v))
            .then(literal("ore")
                .then(literal("on").executes(c -> { VoidScopeClient.CONFIG.oreEsp = true; VoidScopeClient.CONFIG.save(); say(c, "§aOre Finder: BẬT"); return 1; }))
                .then(literal("off").executes(c -> { VoidScopeClient.CONFIG.oreEsp = false; VoidScopeClient.CONFIG.save(); say(c, "§aOre Finder: TẮT"); return 1; }))
                .then(literal("seed").then(argument("seed", LongArgumentType.longArg()).executes(c -> {
                    VoidScopeClient.CONFIG.oreSeed = LongArgumentType.getLong(c, "seed"); VoidScopeClient.CONFIG.save();
                    say(c, "§aSeed: " + VoidScopeClient.CONFIG.oreSeed + " §7(mod sẽ hiệu chỉnh lại)"); return 1; })))
                .then(literal("range").then(argument("n", IntegerArgumentType.integer(16, 128)).executes(c -> {
                    VoidScopeClient.CONFIG.oreRange = IntegerArgumentType.getInteger(c, "n"); VoidScopeClient.CONFIG.save();
                    say(c, "§aTầm xa quặng: " + VoidScopeClient.CONFIG.oreRange); return 1; })))
                .then(literal("max").then(argument("n", IntegerArgumentType.integer(20, 600)).executes(c -> {
                    VoidScopeClient.CONFIG.oreMax = IntegerArgumentType.getInteger(c, "n"); VoidScopeClient.CONFIG.save();
                    say(c, "§aSố khung quặng tối đa: " + VoidScopeClient.CONFIG.oreMax); return 1; })))
                .then(literal("type").then(argument("name", StringArgumentType.word())
                    .then(literal("on").executes(c -> oreType(c, true)))
                    .then(literal("off").executes(c -> oreType(c, false)))))
                .then(literal("recalibrate").executes(c -> { VoidScopeClient.ORE.recalibrate(); say(c, "§aĐang hiệu chỉnh lại theo các chunk đã tải..."); return 1; }))
                .then(literal("status").executes(c -> {
                    say(c, "§7Seed: §f" + VoidScopeClient.CONFIG.oreSeed);
                    for (String l : VoidScopeClient.ORE.status()) say(c, "§7" + l);
                    return 1;
                })))
            .then(onOff("custom", "ESP khối tùy chỉnh", v -> VoidScopeClient.CONFIG.customEsp = v))
            .then(literal("block")
                .then(literal("add").then(argument("name", StringArgumentType.word()).executes(c -> {
                    List<String> m = BlockPicker.find(StringArgumentType.getString(c, "name"));
                    if (m.isEmpty()) say(c, "§eKhông tìm thấy khối nào khớp.");
                    else if (m.size() > 1) say(c, "§eNhiều khối khớp: §f" + String.join(", ", m.subList(0, Math.min(5, m.size()))) + " §e... gõ rõ hơn.");
                    else if (VoidScopeClient.CONFIG.addCustom(m.get(0))) { VoidScopeClient.CONFIG.save(); say(c, "§aĐã thêm: " + m.get(0)); }
                    else say(c, "§eĐã có trong danh sách.");
                    return 1;
                })))
                .then(literal("remove").then(argument("name", StringArgumentType.word()).executes(c -> {
                    List<String> m = BlockPicker.find(StringArgumentType.getString(c, "name"));
                    boolean ok = !m.isEmpty() && VoidScopeClient.CONFIG.removeCustom(m.get(0));
                    if (ok) VoidScopeClient.CONFIG.save();
                    say(c, ok ? "§aĐã xóa: " + m.get(0) : "§eKhông có trong danh sách.");
                    return 1;
                })))
                .then(literal("list").executes(c -> {
                    StringBuilder sb = new StringBuilder();
                    for (VSConfig.CustomBlock b : VoidScopeClient.CONFIG.customBlocks) sb.append(BlockPicker.shortId(b.id)).append(b.enabled ? "" : "(tắt)").append(", ");
                    say(c, sb.length() == 0 ? "§7Chưa có khối tùy chỉnh." : "§7Khối tùy chỉnh: §f" + sb);
                    return 1;
                })))
            .then(onOff("sus", "Quét sus chunk", v -> VoidScopeClient.CONFIG.susEnabled = v))
            .then(onOff("hud", "Bảng thông tin", v -> VoidScopeClient.CONFIG.hud = v))
            .then(literal("friend")
                .then(literal("add").then(argument("name", StringArgumentType.word()).executes(c -> {
                    String n = StringArgumentType.getString(c, "name");
                    if (VoidScopeClient.CONFIG.addFriend(n)) { VoidScopeClient.CONFIG.save(); say(c, "§aĐã thêm bạn: " + n); }
                    else say(c, "§eĐã có trong danh sách.");
                    return 1;
                })))
                .then(literal("remove").then(argument("name", StringArgumentType.word()).executes(c -> {
                    String n = StringArgumentType.getString(c, "name");
                    if (VoidScopeClient.CONFIG.removeFriend(n)) { VoidScopeClient.CONFIG.save(); say(c, "§aĐã xóa: " + n); }
                    else say(c, "§eKhông có trong danh sách.");
                    return 1;
                })))
                .then(literal("list").executes(c -> {
                    List<String> f = VoidScopeClient.CONFIG.friends;
                    say(c, f.isEmpty() ? "§7Chưa có bạn bè." : "§7Bạn bè: §a" + String.join(", ", f));
                    return 1;
                })))
            .then(literal("list").executes(c -> {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc.player == null) return 0;
                List<SusChunk> l = VoidScopeClient.SCANNER.susSorted(mc.player.getX(), mc.player.getZ());
                say(c, "§7Sus chunk: §f" + l.size());
                int n = 0;
                for (SusChunk s : l) {
                    if (n++ >= 10) break;
                    say(c, "§e▲ §f" + (int) s.mx + ", " + (int) s.my + ", " + (int) s.mz + " §7(" + s.levelName() + ") " + s.reasons);
                }
                return 1;
            }))
            .then(literal("types").executes(c -> {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc.player == null) return 0;
                List<String> l = VoidScopeClient.SCANNER.describeTypes(mc.player.getX(), mc.player.getY(), mc.player.getZ());
                say(c, "§7Khối ghi nhận theo loại:");
                if (l.isEmpty()) say(c, "§8(chưa có)");
                for (String s : l) say(c, s);
                return 1;
            }))
            .then(literal("forget").executes(c -> { VoidScopeClient.SCANNER.clearAll(); say(c, "§aĐã xóa bộ nhớ khối."); return 1; }))
            .then(literal("clear").executes(c -> { VoidScopeClient.SCANNER.clearSus(); say(c, "§aĐã xóa danh sách sus chunk."); return 1; }))
            .then(literal("status").executes(c -> {
                VSConfig f = VoidScopeClient.CONFIG;
                say(c, "§7Tổng: " + (f.enabled ? "§aBẬT" : "§cTẮT") + " §7| Người chơi: " + (f.playerEsp ? "§aON" : "§cOFF")
                        + " §7| Khối: " + (f.storageEsp ? "§aON" : "§cOFF") + " §7| Sus: " + (f.susEnabled ? "§aON" : "§cOFF")
                        + " §7| Freecam: " + (VoidScopeClient.FREECAM.isActive() ? "§aON" : "§cOFF"));
                say(c, "§7Chunk đã quét: §f" + VoidScopeClient.SCANNER.chunkCount() + " §7| Khối ghi nhận: §f"
                        + VoidScopeClient.SCANNER.blockCount() + " §7| Sus chunk: §f" + VoidScopeClient.SCANNER.susCount());
                return 1;
            })));
        d.register(literal("vs").redirect(root));
    }
}
