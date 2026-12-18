package com.voidscope;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Tìm khối theo tên người dùng gõ (ví dụ "anchor" -> minecraft:respawn_anchor). */
public final class BlockPicker {
    private BlockPicker() {}

    public static Identifier parse(String s) {
        if (s == null) return null;
        s = s.trim().toLowerCase().replace(' ', '_');
        if (s.isEmpty()) return null;
        if (!s.contains(":")) s = "minecraft:" + s;
        return Identifier.tryParse(s);
    }

    /** Trả về khối theo id đầy đủ; null nếu không có hoặc là không khí. */
    public static Block block(String id) {
        Identifier i = parse(id);
        if (i == null || !Registries.BLOCK.containsId(i)) return null;
        Block b = Registries.BLOCK.get(i);
        return b == Blocks.AIR ? null : b;
    }

    /** Danh sách id khớp: khớp chính xác thì chỉ trả 1, không thì mọi id có chứa chuỗi đã gõ. */
    public static List<String> find(String query) {
        List<String> out = new ArrayList<>();
        Identifier exact = parse(query);
        if (exact != null && block(exact.toString()) != null) { out.add(exact.toString()); return out; }
        String q = query == null ? "" : query.trim().toLowerCase().replace(' ', '_');
        if (q.contains(":")) q = q.substring(q.indexOf(':') + 1);
        if (q.isEmpty()) return out;
        for (Identifier id : Registries.BLOCK.getIds()) {
            if (id.getPath().contains(q) && !id.getPath().equals("air")) out.add(id.toString());
        }
        Collections.sort(out);
        return out;
    }

    public static String shortId(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }
}
