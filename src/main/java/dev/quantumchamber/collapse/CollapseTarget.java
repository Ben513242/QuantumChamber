package dev.quantumchamber.collapse;

import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.universe.DimensionRole;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.world.World;

/**
 * 「collapse 目標」（M8 spec D-4）：目的端共用元件（{@link DestinationResolver}、{@link DestinationPreparer}、{@link UniverseCrossing}）看得到的列資料，只有一筆
 * {@code Destination=UNIVERSE}、已離開走廊的列凍結下來的欄位。元件不看 journal 的列型別，也不寫 journal 的列：journal 的邊一律由呼叫端以自己的 checked API 寫入。
 * @param sessionUuid log 與 chunk ticket 的 session
 * @param chamberUuid projection ledger 的 key（原艙的身分）
 * @param frame 目的投影的位置與朝向（目的世界的同 XYZ、同朝向，M5 spec §9.2）
 * @param destination 提交 COLLAPSING 時寫入的目的地（M5 spec §7.2）
 * @param candidate 被選中的候選：NEW 或 EXISTING 決定 RESOLVE 的做法與到達提示
 * @param selectedBy 選門的玩家（NEW 的 discovery 的 firstObserver，M5 spec §6.4）
 * @param sourceRole 凍結的 {@code SourceFamilyRef} 的 role（EXISTING 的重驗，M5 spec §8.1）
 * @param sourceWorld 出發艙所在的世界（電路複製 spec 3.2：第一次寫入之後從這裡複製紅石電路）：舊候選列是原艙的世界，M8 一般門列是當站的世界。只在記憶體，由列的既有欄位推導
 *     （{@code origin().worldKey()}／{@code entryEndpoint().worldKey()}），不寫進任何檔案（電路複製 spec 第 5 節）
 */
record CollapseTarget(UUID sessionUuid, UUID chamberUuid, ChamberFrame frame, CollapseDestination.Universe destination, QuantumCandidate candidate, UUID selectedBy,
        DimensionRole sourceRole, RegistryKey<World> sourceWorld) {
    CollapseTarget {
        Objects.requireNonNull(sessionUuid, "sessionUuid");
        Objects.requireNonNull(chamberUuid, "chamberUuid");
        Objects.requireNonNull(frame, "frame");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(selectedBy, "selectedBy");
        Objects.requireNonNull(sourceRole, "sourceRole");
        Objects.requireNonNull(sourceWorld, "sourceWorld");
    }

    /**
     * legacy 候選列的目標：目的投影與原艙同 XYZ、同朝向。{@code view} 必須是 {@code Destination=UNIVERSE}、全員已返還、沒有 lease 的塌縮列（RESOLVE 起的 COLLAPSING，
     * 或 PASSAGE_READY）；不符時丟 {@link IllegalArgumentException}。塌縮列一定有 candidate context 與 SELECTED（{@code SessionRecoveryRecord} 的建構子已驗證）。
     */
    static CollapseTarget of(SessionRecoveryRecord view) {
        Objects.requireNonNull(view, "view");
        if (!(view.collapse().destination() instanceof CollapseDestination.Universe universe)) {
            throw new IllegalArgumentException("只有 Destination=UNIVERSE 的塌縮列有目的端：" + view.state());
        }
        if (!view.spaceLeases().isEmpty() || !view.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)) {
            throw new IllegalArgumentException("RESOLVE 在全員返還、lease 清空之後才開始（spec §7.3）");
        }
        if (!(view.candidateSelection().orElseThrow() instanceof CandidateSelection.Selected selected)) {
            throw new IllegalArgumentException("塌縮狀態必須是 SELECTED");
        }
        return new CollapseTarget(view.sessionUuid(), view.chamberUuid(), new ChamberFrame(view.origin().controllerPos(), view.origin().facing()), universe,
                view.selectedCandidate().orElseThrow(), selected.selectedBy(), view.candidateContext().orElseThrow().sourceFamilyRef().role(),
                RegistryKey.of(RegistryKeys.WORLD, view.origin().worldKey()));
    }

    /**
     * M8 一般門列的目標（M8 spec D-4）：目的投影與當站同 XYZ、同朝向（當站本身就是原艙的投影）。{@code row} 必須已寫入 {@code Destination=UNIVERSE}、全員已返還、沒有 lease；
     * 不符時丟 {@link IllegalArgumentException}。
     */
    static CollapseTarget ofExplore(HomeSessionRecord row) {
        Objects.requireNonNull(row, "row");
        var explore = row.explore().orElseThrow(() -> new IllegalArgumentException("只有一般門列有目的宇宙：" + row.state()));
        if (!(explore.destination() instanceof HomeSessionRecord.Destination.Universe universe)) {
            throw new IllegalArgumentException("只有 Destination=UNIVERSE 的一般門列有目的端：" + row.state() + " " + explore.destination());
        }
        if (!row.spaceLeases().isEmpty() || !row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)) {
            throw new IllegalArgumentException("RESOLVE 在全員返還、lease 清空之後才開始（M5 spec §7.3）");
        }
        if (!(explore.candidateSelection() instanceof CandidateSelection.Selected selected)) {
            throw new IllegalArgumentException("塌縮狀態必須是 SELECTED");
        }
        var entry = row.entryEndpoint();
        // 選定之後 ledger 只剩被選中的那一筆（HomeSessionRecord.Explore 的驗證）。
        return new CollapseTarget(row.sessionUuid(), row.chamberUuid(), new ChamberFrame(entry.controllerPos(), entry.facing()), new CollapseDestination.Universe(universe.id()),
                explore.candidateLedger().getFirst().candidate(), selected.selectedBy(), explore.candidateContext().sourceFamilyRef().role(),
                RegistryKey.of(RegistryKeys.WORLD, entry.worldKey()));
    }
}
