/*
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package codeblockmod.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 全局记录「哪个玩家在哪个坐标交互过方块」（右键按钮/拉杆/门等）。
 *
 * 用途：让代码方块【精确】知道"是谁按了这个按钮"，而不是靠 nearestPlayer() 猜最近的人——
 * 多人站一起时，只有真正伸手按下去的那个人会被记录。
 *
 * 触发源：{@code UseBlockCallback}（右键方块）。压力板/绊线钩这类"踩上去"的没有 use 事件，
 * 那种场景请退回 nearestPlayer()。
 *
 * 存储：按维度分桶，{@code Map<BlockPos, Rec>}，单维度上限 MAX_PER_DIM 条（满了整体清空，
 * 只做短期记录，不追求长期持久化）。
 */
public final class PlayerUseTracker {
    private PlayerUseTracker() {}

    private static final class Rec {
        final String player;
        final long tick;
        Rec(String player, long tick) { this.player = player; this.tick = tick; }
    }

    /** 单维度最多保留多少条记录（防内存无限增长）。 */
    private static final int MAX_PER_DIM = 2048;

    private static final Map<String, Map<BlockPos, Rec>> BY_DIM = new ConcurrentHashMap<>();

    /** 记录一次交互。只能在服务端主线程调用。 */
    public static void record(Level level, BlockPos pos, String playerName) {
        if (level == null || pos == null || playerName == null || playerName.isEmpty()) return;
        MinecraftServer server = level.getServer();
        long tick = server != null ? server.getTickCount() : System.currentTimeMillis();
        String dim = level.dimension().toString();
        Map<BlockPos, Rec> bucket = BY_DIM.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        if (bucket.size() > MAX_PER_DIM) bucket.clear();
        bucket.put(pos.immutable(), new Rec(playerName, tick));
    }

    /** 当前服务端 tick（拿不到时退化为毫秒时间戳，仅供比较用）。 */
    private static long nowTick(Level level) {
        MinecraftServer server = level != null ? level.getServer() : null;
        return server != null ? server.getTickCount() : System.currentTimeMillis();
    }

    /**
     * 查询：谁在 withinTicks 刻内交互过 pos 这个位置？没有/已过期返回 ""。
     * withinTicks <= 0 表示不限时间（只要记录还在）。
     */
    public static String whoUsed(Level level, BlockPos pos, int withinTicks) {
        if (level == null || pos == null) return "";
        Map<BlockPos, Rec> bucket = BY_DIM.get(level.dimension().toString());
        if (bucket == null) return "";
        Rec r = bucket.get(pos.immutable());
        if (r == null) return "";
        if (withinTicks > 0) {
            long now = nowTick(level);
            // 记录用的是毫秒兜底时，差值单位也是毫秒；两种来源一致即可比较
            if (now - r.tick > withinTicks) return "";
        }
        return r.player;
    }

    /**
     * 查询：半径 radius 内，谁【最近】交互过方块（在 withinTicks 刻内）？
     * 多人同时按不同按钮时，取时间最新的那个。
     */
    public static String whoUsedNearby(Level level, BlockPos center, double radius, int withinTicks) {
        if (level == null || center == null) return "";
        Map<BlockPos, Rec> bucket = BY_DIM.get(level.dimension().toString());
        if (bucket == null) return "";
        long now = nowTick(level);
        double r2 = radius * radius;
        String best = "";
        long bestTick = Long.MIN_VALUE;
        for (Map.Entry<BlockPos, Rec> e : bucket.entrySet()) {
            Rec rec = e.getValue();
            if (withinTicks > 0 && now - rec.tick > withinTicks) continue;
            BlockPos p = e.getKey();
            double dx = p.getX() - center.getX();
            double dy = p.getY() - center.getY();
            double dz = p.getZ() - center.getZ();
            if (dx * dx + dy * dy + dz * dz > r2) continue;
            if (rec.tick > bestTick) { bestTick = rec.tick; best = rec.player; }
        }
        return best;
    }
}
