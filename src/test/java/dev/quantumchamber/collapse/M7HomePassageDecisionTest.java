package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomePassage.DormantEntry;
import dev.quantumchamber.collapse.HomePassage.MeasuredStep;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.CorridorPageManager.HomeAttach;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M7 T6-2：回程塌縮流程的純謂詞（T6 設計稿 2.3 的 LIVE_COMMIT／WAIT_DORMANT／DORMANT 分流，{@link HomePassage#measuredStep}）與 M-5 的開服接手動作
 * （設計稿 2.6、11.2，{@link CorridorPageManager#homeAttachAction}）。只用無參數的 {@code @Test}（m7-ci-gametest 的宣告限制）。
 */
class M7HomePassageDecisionTest {
    private static final UUID SID = UUID.fromString("00000000-0000-0000-0000-0000000006a1");
    private static final UUID CHAMBER = UUID.fromString("00000000-0000-0000-0000-0000000006c1");
    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-0000000006b1");
    private static final UniverseId UNIVERSE = UniverseId.of(UUID.fromString("00000000-0000-0000-0000-0000000006e1"));
    private static final BlockPos POS = new BlockPos(8, 70, 8);
    private static final List<SpaceLease> LEASES = List.of(new SpaceLease(0, new BlockBox(610000, 64, 610000, 610006, 70, 610006)));
    private static final long SELECTED_AT = 100, COMMITTED_AT = 150, STOPPED_AT = 120;

    /**
     * M-5：已清理（全員已返還、空租約）、帶 StopReason、CloseIntent＝NONE 的 COLLAPSING，開服時不取 B 來源票、不建 space（NONE）；只由回程終局 owner 以原艙停止收尾。
     * 沒有 StopReason 的已清理 COLLAPSING 仍只取 B 票（交 PREPARE 原地接手）；租約非空、帶 StopReason 的 COLLAPSING 仍要返還（取票、重建 space）。
     */
    @Test void settledCollapsingWithStopTakesNoSourceTicket() {
        var returned = List.of(person(true));
        var stop = Optional.of(RootReason.ROOT_DISABLED);
        assertAll(
                () -> assertEquals(HomeAttach.NONE, CorridorPageManager.homeAttachAction(collapsing(returned, List.of(), stop, STOPPED_AT)),
                        "ATTACH_STOPPED_SETTLED_COLLAPSING_TICKET：已清理、帶 StopReason 的 COLLAPSING 開服時不得取 B 來源票（M-5）"),
                () -> assertEquals(HomeAttach.TICKET_ONLY, CorridorPageManager.homeAttachAction(collapsing(returned, List.of(), Optional.empty(), -1)),
                        "ATTACH_COLLAPSING_TICKET：沒有 StopReason 的已清理 COLLAPSING 仍只取 B 票"),
                () -> assertEquals(HomeAttach.TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(collapsing(List.of(person(false)), LEASES, stop, STOPPED_AT)),
                        "ATTACH_STOPPED_RETURNING_COLLAPSING：租約非空、帶 StopReason 的 COLLAPSING 仍要返還（取 B 票、重建 space）"));
    }

    /**
     * 開服當下就在 journal 的選定 MEASURED（設計稿 2.3 WAIT_DORMANT、spec §10 :299）：還沒有返還到 DORMANT 時一律不提交（不論退避與是否失敗過），等返還引擎送到 DORMANT；
     * 已是 DORMANT 時走 B 的進入觸發。
     */
    @Test void startupMeasuredWaitsForDormant() {
        var checks = new ArrayList<Executable>();
        for (boolean liveFailed : new boolean[]{false, true})
            for (boolean backoffReady : new boolean[]{false, true}) {
                var label = " liveFailed=" + liveFailed + " backoffReady=" + backoffReady;
                checks.add(() -> assertEquals(MeasuredStep.WAIT, HomePassage.measuredStep(false, true, liveFailed, backoffReady),
                        "STARTUP_MEASURED_COMMITTED：開服當下非 DORMANT 的選定 MEASURED 不得直接提交，等返還到 DORMANT：" + label));
                checks.add(() -> assertEquals(MeasuredStep.DORMANT_EDGE, HomePassage.measuredStep(true, true, liveFailed, backoffReady),
                        "STARTUP_DORMANT_NOT_EDGE：開服當下的 DORMANT 走 B 的進入觸發：" + label));
            }
        assertAll(checks);
    }

    /**
     * 本 instance 選定的 live MEASURED（設計稿 2.3 LIVE_COMMIT）：退避期外、沒有提交失敗過時提交；退避期內不提交；提交失敗過之後不再 live 重試，等返還到 DORMANT
     * （比照 M5：live 提交失敗之後交保留式返還，DORMANT 之後才依進入觸發與退避重試）。DORMANT 一律走進入觸發（退避在觸發成立之後才看）。
     */
    @Test void liveMeasuredCommitsOnceThenWaitsForDormant() {
        assertAll(
                () -> assertEquals(MeasuredStep.COMMIT_LIVE, HomePassage.measuredStep(false, false, false, true), "LIVE_NOT_COMMITTED：選門之後的 live MEASURED 要提交"),
                () -> assertEquals(MeasuredStep.WAIT, HomePassage.measuredStep(false, false, false, false), "LIVE_COMMIT_IN_BACKOFF：退避期內不提交"),
                () -> assertEquals(MeasuredStep.WAIT, HomePassage.measuredStep(false, false, true, true), "LIVE_COMMIT_RETRIED：提交失敗過之後不再 live 重試"),
                () -> assertEquals(MeasuredStep.WAIT, HomePassage.measuredStep(false, false, true, false), "LIVE_COMMIT_RETRIED：提交失敗過、退避期內"),
                () -> assertEquals(MeasuredStep.DORMANT_EDGE, HomePassage.measuredStep(true, false, false, true), "DORMANT_NOT_EDGE：DORMANT 走進入觸發"),
                () -> assertEquals(MeasuredStep.DORMANT_EDGE, HomePassage.measuredStep(true, false, true, false), "DORMANT_NOT_EDGE：失敗過、退避期內的 DORMANT 仍走進入觸發（退避在觸發之後看）"));
    }

    /**
     * T6-3 Step 0（T6-2 規格席 I-1；設計稿 2.3 DORMANT 列、2.4 第 3 步、spec §9.2 :263、:264）：DORMANT 的進入觸發成立之後，B 權威只有「技術等待」（UNKNOWN，或重判之後
     * 仍是 AUTHORITY_UNREADABLE 而原因是未確認的寫入）不提交、不消耗觸發；VALID、持久錯配（ENTRY_AUTHORITY_INVALID、AUTHORITY_CORRUPT）與其他來源的
     * AUTHORITY_UNREADABLE 都照樣提交 COLLAPSING，交 PREPARE 判出封存（MEASURED 不能直接進 SEALED，比照 M5 {@code resumeDormant} 先提交、之後封存）。
     */
    @Test void dormantCommitsOnPersistentInvalidButWaitsOnTechnicalOrUnknown() {
        assertAll(
                () -> assertEquals(DormantEntry.COMMIT, HomePassage.dormantEntry(EntryStatus.VALID, false), "DORMANT_VALID_NOT_COMMITTED：VALID 要提交"),
                () -> assertEquals(DormantEntry.COMMIT, HomePassage.dormantEntry(EntryStatus.ENTRY_AUTHORITY_INVALID, false),
                        "DORMANT_PERSISTENT_INVALID_NOT_COMMITTED：ENTRY_AUTHORITY_INVALID 照樣提交，交 PREPARE 封存"),
                () -> assertEquals(DormantEntry.COMMIT, HomePassage.dormantEntry(EntryStatus.AUTHORITY_CORRUPT, false),
                        "DORMANT_PERSISTENT_INVALID_NOT_COMMITTED：AUTHORITY_CORRUPT 照樣提交，交 PREPARE 封存"),
                () -> assertEquals(DormantEntry.COMMIT, HomePassage.dormantEntry(EntryStatus.AUTHORITY_UNREADABLE, false),
                        "DORMANT_OTHER_UNREADABLE_NOT_COMMITTED：其他來源的 AUTHORITY_UNREADABLE 照樣提交，交 PREPARE 封存"),
                () -> assertEquals(DormantEntry.WAIT, HomePassage.dormantEntry(EntryStatus.AUTHORITY_UNREADABLE, true),
                        "DORMANT_TECHNICAL_WAIT_COMMITTED：未確認寫入的技術等待不提交、不消耗觸發"),
                () -> assertEquals(DormantEntry.WAIT, HomePassage.dormantEntry(EntryStatus.UNKNOWN, false), "DORMANT_UNKNOWN_COMMITTED：UNKNOWN 不提交、不消耗觸發"));
    }

    /**
     * T6-3（設計稿 2.4 R2-M7、13 節 T6-3；T6-2 品質 M-7）：長時間技術等待的 WARN。同一段連續的技術等待超過 {@code CollapseService.WAIT_WARN_TICKS}（600）ticks 時只記一次
     * （第 601 個 tick），之後同一段等待不再記；等待結束之後下一段重新計時，剛好 600 ticks 不記、第 601 個 tick 再記一次。
     */
    @Test void technicalWaitWarnsOnceAfter600Ticks() {
        var wait = new HomePassage.TechnicalWait();
        var first = new ArrayList<Integer>();
        for (int tick = 1000; tick <= 3000; tick++) if (wait.waiting(tick)) first.add(tick);
        wait.end();
        var second = new ArrayList<Integer>();
        for (int tick = 5000; tick <= 5600; tick++) if (wait.waiting(tick)) second.add(tick);
        boolean late = wait.waiting(5601);
        boolean again = wait.waiting(5602);
        assertAll(
                () -> assertEquals(600, CollapseService.WAIT_WARN_TICKS, "門檻共用 CollapseService.WAIT_WARN_TICKS"),
                () -> assertEquals(List.of(1601), first, "TECHNICAL_WAIT_WARN_NOT_DEDUPED：同一段技術等待只在超過 600 ticks 的那一個 tick 記一次 WARN"),
                () -> assertEquals(List.of(), second, "TECHNICAL_WAIT_WARN_EARLY：等待結束之後重新計時，剛好 600 ticks 還不記"),
                () -> assertEquals(true, late, "TECHNICAL_WAIT_WARN_NOT_RESET：等待結束之後的下一段等待超過 600 ticks 時再記一次"),
                () -> assertEquals(false, again, "TECHNICAL_WAIT_WARN_NOT_DEDUPED：下一段等待也只記一次"));
    }

    // ---- fixture ----

    private static Participant person(boolean returned) {
        return new Participant(FIRST, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), returned);
    }

    private static HomeSessionRecord collapsing(List<Participant> people, List<SpaceLease> leases, Optional<RootReason> stop, long stoppedAt) {
        var home = new Home(new Selected(HomeDoorLayout.key(SID), FIRST, SELECTED_AT), COMMITTED_AT, -1, -1, List.of(), List.of(), stop, stoppedAt, new None(),
                Optional.empty());
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new EntryEndpoint(CHAMBER, UNIVERSE, Identifier.of("quantumchamber", "universe/" + UNIVERSE.value() + "/overworld"), DimensionRole.OVERWORLD,
                POS, Direction.NORTH, ChamberInstanceKind.PROJECTION);
        return new HomeSessionRecord(SID, CHAMBER, root, entry, people, leases, SessionState.COLLAPSING, home);
    }
}
