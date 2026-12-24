package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/**
 * 一座艙的位置在某個宇宙是不是已經有寫好的投影艙（1.7.0 S1，題目 2）：再去只會修補外殼與艙門，不會第一次寫入、蓋掉那裡的方塊。
 * 自己的投影艙，或原地重蓋之後可以接管的舊投影艙都算。只讀記憶體中已確認的紀錄，不載入世界；紀錄不健康時丟例外。
 */
public final class ProjectionPresence {
    private ProjectionPresence() {}

    public static boolean standing(MinecraftServer server, @Nullable UUID chamber, ChamberFrame frame, UniverseId universe) {
        var site = new ProjectionLedger.Site(universe, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing());
        var here = CollapseAuthorities.get(server).confirmedProjections().stream()
                .filter(entry -> entry.site().equals(site) && entry.status() != ProjectionLedger.Entry.Status.SUPERSEDED).toList();
        if (here.isEmpty() || here.stream().anyMatch(entry -> entry.status() != ProjectionLedger.Entry.Status.COMPLETE)) return false;
        var others = here.stream().filter(entry -> !entry.chamberUuid().equals(chamber)).toList();
        return others.isEmpty() || TakeoverJudgment.judge(server, others, unreadable -> { }) == TakeoverJudgment.Verdict.TAKE;
    }
}
