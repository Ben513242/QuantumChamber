package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.StartRejection;
import dev.quantumchamber.collapse.DepartureRootCheck.Action;
import dev.quantumchamber.collapse.DepartureRootCheck.Plan;
import dev.quantumchamber.collapse.DepartureRootCheck.Step;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.universe.DimensionRole;
import java.util.Map;
import java.util.UUID;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;

/**
 * 投影艙電路 spec 4.1、4.3～4.5、[D-9]：從投影艙出發時 A 檢查的純規則。等待段每個 tick 的處置（{@link DepartureRootCheck#next}）、{@code check} 的分支
 * （{@link DepartureRootCheck#plan}），以及 A 的判定 → 被拒原因的對應（{@link DepartureRootCheck#reason}）。防的是等待段卡住不放（B 停止要求或 A 一直沒判定）、
 * B 自己放棄時誤逾時（提示與記號）、判定後誤逾時、舊的段被別座 A 沿用，以及提示對錯原因。
 */
class DepartureRootCheckTest {
    private static final ChamberOriginAuthority A = root(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
    private static final ChamberOriginAuthority OTHER = root(UUID.fromString("00000000-0000-0000-0000-00000000000b"));

    private static ChamberOriginAuthority root(UUID chamber) {
        return new ChamberOriginAuthority(chamber, Identifier.of("minecraft", "overworld"), DimensionRole.OVERWORLD, new BlockPos(8, 70, 8), Direction.NORTH,
                ChamberInstanceKind.ORIGIN);
    }

    /** B 最後一次要求之後 40 ticks 內保留、第 41 tick 靜默釋放；靜默釋放優先於逾時（B 已不再要求時不提示、不設記號）。 */
    @Test
    void stopRequestingReleasesSilentlyAfterFortyTicks() {
        assertAll(
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(140, 100, 100, false), "最後要求之後 40 ticks：保留"),
                () -> assertEquals(Action.RELEASE_SILENT, DepartureRootCheck.next(141, 100, 100, false), "最後要求之後 41 ticks：靜默釋放"),
                () -> assertEquals(Action.RELEASE_SILENT, DepartureRootCheck.next(141, 100, 100, true), "已判定也一樣靜默釋放"),
                () -> assertEquals(Action.RELEASE_SILENT, DepartureRootCheck.next(400, 100, 300, false), "開段已滿 200 ticks、但 B 已停止要求：靜默，不逾時"));
    }

    /** 開段起 199 ticks 保留、200 ticks 逾時（B 仍在要求，最後一次要求距今不超過 20 ticks）；A 已判定（READY 後被 M9 原因擋下）時不逾時。 */
    @Test
    void timeoutAtTwoHundredTicksUnlessJudged() {
        assertAll(
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(299, 100, 280, false), "開段起 199 ticks：保留"),
                () -> assertEquals(Action.TIMEOUT, DepartureRootCheck.next(300, 100, 280, false), "開段起 200 ticks、最後要求 20 ticks 前（B 仍在要求）：逾時"),
                () -> assertEquals(Action.TIMEOUT, DepartureRootCheck.next(300, 100, 300, false), "開段起 200 ticks、這一 tick 才要求過：逾時"),
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(300, 100, 280, true), "已判定：不逾時"),
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(5000, 100, 4990, true), "已判定、B 持續要求：一直保留"),
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(100, 100, 100, false), "開段的那一 tick：保留"));
    }

    /**
     * [D-9]：B 在開段後第 160～199 tick 之間停止要求時，第 200 tick 起不逾時（不提示、不設記號），保留到最後一次要求之後 41 ticks 靜默釋放。界線是 B 的定期刷新間隔 20 ticks。
     */
    @Test
    void noTimeoutAfterTheStationStoppedRequesting() {
        assertAll(
                () -> assertEquals(Action.TIMEOUT, DepartureRootCheck.next(300, 100, 280, false), "最後要求 20 ticks 前：仍在要求，逾時"),
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(300, 100, 279, false), "最後要求 21 ticks 前：已停止要求，不逾時"),
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(300, 100, 275, false), "第 200 tick、最後要求在 25 ticks 前：不逾時"),
                () -> assertEquals(Action.KEEP, DepartureRootCheck.next(300, 100, 260, false), "最後要求剛好 40 ticks 前：不逾時，也還沒釋放"),
                () -> assertEquals(Action.RELEASE_SILENT, DepartureRootCheck.next(316, 100, 275, false), "之後沒有再要求：最後要求之後 41 ticks 靜默釋放"),
                () -> assertEquals(Action.TIMEOUT, DepartureRootCheck.next(310, 100, 300, false), "B 在 40 ticks 內又要求：已滿 200 ticks，逾時"));
    }

    /**
     * {@code check} 的分支：READY 有段時記下已判定、沒有段時直接出發；UNKNOWN 沒有段時開段、有段時沿用，判定過之後又 UNKNOWN 時重新起算；其他一律拒絕。
     * 防禦：這個 B 現有的段屬於另一座 A（同一個位置換成另一座艙的投影）時先釋放，之後當成沒有段（UNKNOWN 就重開一段，READY 就直接出發）。
     */
    @Test
    void checkBranchesIncludingTheDefensiveOnes() {
        assertAll(
                () -> assertEquals(new Plan(false, Step.PROCEED), DepartureRootCheck.plan(RootStatus.READY, null, A, false), "READY、沒有段：出發"),
                () -> assertEquals(new Plan(false, Step.JUDGED), DepartureRootCheck.plan(RootStatus.READY, A, A, false), "READY、有段：記下已判定再出發"),
                () -> assertEquals(new Plan(false, Step.OPEN), DepartureRootCheck.plan(RootStatus.UNKNOWN, null, A, false), "UNKNOWN、沒有段：開段"),
                () -> assertEquals(new Plan(false, Step.CONTINUE), DepartureRootCheck.plan(RootStatus.UNKNOWN, A, A, false), "UNKNOWN、有段、還沒判定：沿用"),
                () -> assertEquals(new Plan(false, Step.RESTART), DepartureRootCheck.plan(RootStatus.UNKNOWN, A, A, true), "判定過之後又 UNKNOWN：重新起算逾時"),
                () -> assertEquals(new Plan(true, Step.OPEN), DepartureRootCheck.plan(RootStatus.UNKNOWN, OTHER, A, false), "段屬於另一座 A、UNKNOWN：先釋放再重開"),
                () -> assertEquals(new Plan(true, Step.OPEN), DepartureRootCheck.plan(RootStatus.UNKNOWN, OTHER, A, true), "段屬於另一座 A（已判定過）、UNKNOWN：先釋放再重開"),
                () -> assertEquals(new Plan(true, Step.PROCEED), DepartureRootCheck.plan(RootStatus.READY, OTHER, A, true), "段屬於另一座 A、READY：先釋放再出發，不沿用舊段"),
                () -> assertEquals(new Plan(false, Step.REJECT), DepartureRootCheck.plan(RootStatus.LOW, A, A, true), "不合格：拒絕"));
        for (var status : RootStatus.values()) {
            if (status == RootStatus.READY || status == RootStatus.UNKNOWN) continue;
            assertEquals(Step.REJECT, DepartureRootCheck.plan(status, null, A, false).step(), status + "：拒絕");
        }
    }

    /** 五種不合格各自對到 spec 4.3 的提示；READY 與 UNKNOWN 不是拒絕原因。 */
    @Test
    void rootStatusMapsToTheSpecReason() {
        var expected = Map.of(
                RootStatus.LOW, StartRejection.ROOT_UNPOWERED,
                RootStatus.DISABLED, StartRejection.ROOT_DISABLED,
                RootStatus.INVALID_STRUCTURE, StartRejection.ROOT_INVALID,
                RootStatus.IDENTITY_MISMATCH, StartRejection.ROOT_UNVERIFIED,
                RootStatus.DESTROYED, StartRejection.ROOT_DESTROYED);
        assertEquals(RootStatus.values().length, expected.size() + 2, "前提：RootStatus 只多 READY 與 UNKNOWN");
        assertAll(
                () -> expected.forEach((status, reason) -> assertEquals(reason, DepartureRootCheck.reason(status), status + " 的原因")),
                () -> assertEquals("message.quantumchamber.depart.root_unpowered", DepartureRootCheck.reason(RootStatus.LOW).key(), "LOW 的字句 key"),
                () -> assertThrows(IllegalArgumentException.class, () -> DepartureRootCheck.reason(RootStatus.READY), "READY 不是拒絕"),
                () -> assertThrows(IllegalArgumentException.class, () -> DepartureRootCheck.reason(RootStatus.UNKNOWN), "UNKNOWN 是等待，不是拒絕"));
    }
}
