package dev.quantumchamber.candidate;

import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.DoorLockedCue;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.chamber.TripSounds;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.universe.DimensionRole;
import java.util.Optional;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;

/** 伺服器側門互動：辨識保護範圍後一律消耗，只有 checked SELECTED 才公告成功。 */
public final class CandidateDoorInteraction {
    /** spec §10.8「Nether／End 選門」。 */
    public static final String MESSAGE_DIMENSION_DOOR_UNAVAILABLE = "message.quantumchamber.m5.dimension_door_unavailable";
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("quantumchamber");
    private final CandidateLedgerService ledger = new CandidateLedgerService();

    public Optional<ActionResult> onBulkheadUse(ServerWorld world, BlockPos pos, ServerPlayerEntity player) {
        if (!world.getRegistryKey().equals(SuperpositionWorld.KEY)) return Optional.empty();
        var server = world.getServer();
        if (!server.isOnThread()) return Optional.of(ActionResult.FAIL);
        try {
            var pages = CorridorPageManager.forServer(server);
            var location = pages.candidateDoor(world, pos);
            if (location.isEmpty()) return Optional.empty();
            if (!(ChamberSessions.gateway() instanceof SuperpositionSessionManager sessions)) return Optional.of(ActionResult.FAIL);
            var sessionUuid = location.get().key().sessionUuid();
            if (pages.exploreCorridor(sessionUuid)) return Optional.of(useExplore(pages, sessions, world, pos, player, location.get()));
            boolean[] unsupportedDimension = {false}, waiting = {false};
            var outcome = pages.exclusiveOperation(sessionUuid, () -> {
                // guard 內重新定位，不能信任互動初始讀到的 physical owner。
                var latest = pages.candidateDoor(world, pos);
                if (!latest.equals(location)) return CandidateLedgerService.SelectionOutcome.REJECTED;
                var record = pages.candidateSelectionRecord(latest.orElseThrow(), player);
                // 1.4.0 W4：門屬於這一趟、點的人也能選，只是走廊還沒準備好；來源艙條件不符或這個維度不能選門時，等多久都一樣，照舊不提示。
                waiting[0] = record.isEmpty() && pages.candidateWaitingRecord(latest.orElseThrow(), player).filter(row -> sourceSupported(row)
                        && sessions.candidateSourceAuthorized(server, row)).isPresent();
                if (record.isEmpty() || !sessions.candidateSourceAuthorized(server, record.get()))
                    return CandidateLedgerService.SelectionOutcome.REJECTED;
                // spec §11.3：來源不是 OVERWORLD 的新選擇一律拒絕，不寫 SELECTED；走廊照常可走。已是 MEASURED 的 M4 receipt 維持原行為。
                if (record.get().state() == SessionState.SUPERPOSITION && !sourceSupported(record.get())) {
                    unsupportedDimension[0] = true;
                    return CandidateLedgerService.SelectionOutcome.REJECTED;
                }
                var result = ledger.trySelect(server, record.get().sessionUuid(), latest.orElseThrow().key(), player.getUuid(), world.getTime());
                if (result == CandidateLedgerService.SelectionOutcome.SELECTED) sessions.candidateMeasured(server, record.get().sessionUuid());
                return result;
            });
            if (outcome == CandidateLedgerService.SelectionOutcome.SELECTED) {
                tellSelected(player);
                soundLocked(server, SessionRecoveryState.get(server).flushedRecords().get(sessionUuid).participants());
                return Optional.of(ActionResult.SUCCESS);
            }
            if (unsupportedDimension[0]) {
                player.sendMessage(Text.translatable(MESSAGE_DIMENSION_DOOR_UNAVAILABLE), true);
                TripSounds.REFUSED.play(player);
            }
            if (outcome == CandidateLedgerService.SelectionOutcome.ALREADY_SELECTED) tellLocked(player);
            if (waiting[0]) tellWaiting(sessions, player);
            if (outcome == CandidateLedgerService.SelectionOutcome.COMMIT_FAILED) {
                failSession(pages, sessionUuid);
                // 這一次寫出讀不回來時，要等 failSession 再寫一次、核對磁碟之後才確定要重開，所以在它之後看。
                if (sessions.journalStopped()) tellJournalStopped(world, sessionUuid);
            }
            return Optional.of(ActionResult.FAIL);
        } catch (RuntimeException rejected) {
            LOGGER.debug("側門互動拒絕：{}: {}", rejected.getClass().getName(), rejected.getMessage());
            return Optional.of(ActionResult.FAIL);
        }
    }

    /**
     * 從投影艙出發的走廊（M8 列）的一般門，M8 spec 3.2～3.4。
     * <ol>
     * <li>已選定（一般門或 HOME 門）之後，點 current 實例上任何完整的側門都提示已鎖定（D-28）。還沒返還的參與者這時已被 {@code ServerPlayNetworkHandlerRecoveryMixin}
     *     凍結，真 client 的點門封包到不了這裡，所以看不到這一則（沿 M4 spec §10、M5 spec §10.8）。</li>
     * <li>HOME 占住期間不受理：其他人看到已有人在選，原點門者看到檢查中（D-29），都不改變占住。</li>
     * <li>其餘在 guard 內重新定位並核對選門條件，以一筆 checked 寫入選定；先寫成的人贏。條件不符時不提示，與 A 的走廊相同；走廊只是還沒準備好時提示稍後再點一次（1.4.0 W4）。</li>
     * <li>寫入沒有成立時只提示點門者、記 WARN，列保持未選定，大家可以再點（D-21）；不像 A 的走廊那樣整組返還。寫出結果不明時，下一次存檔核對之前再點仍寫不進；
     *     QUARANTINED 由隔離收斂返還當站（M8 spec 7.4）。</li>
     * </ol>
     */
    private ActionResult useExplore(CorridorPageManager pages, SuperpositionSessionManager sessions, ServerWorld world, BlockPos pos, ServerPlayerEntity player,
            CorridorPageManager.CandidateDoorLocation door) {
        var server = world.getServer();
        var sessionUuid = door.key().sessionUuid();
        if (pages.exploreDoorLocked(door.key(), door.owner())) {
            tellLocked(player);
            return ActionResult.FAIL;
        }
        var holder = sessions.homeSelectHolder(server, sessionUuid);
        if (holder.isPresent()) {
            M7HomeFeedback.actionbar(player, holder.get().equals(player.getUuid()) ? M7HomeFeedback.Reason.CHECKING_ROOT : M7HomeFeedback.Reason.HOME_SELECTING);
            return ActionResult.FAIL;
        }
        var result = pages.exclusiveOperation(sessionUuid, () -> pages.candidateDoor(world, pos).filter(door::equals).flatMap(latest -> pages.exploreSelectionRow(latest, player))
                .filter(row -> sessions.exploreSourceAuthorized(server, row)).map(row -> ledger.selectExplore(server, row, door.key(), player.getUuid(), world.getTime())));
        if (result.isEmpty()) {
            if (pages.exploreWaitingRow(door, player).filter(row -> sessions.exploreSourceAuthorized(server, row)).isPresent()) tellWaiting(sessions, player);
            return ActionResult.FAIL;
        }
        if (!result.get().committed()) {
            sessions.exploreSelectFailed(sessionUuid, result.get());
            M7HomeFeedback.actionbar(player, sessions.orJournalStopped(M7HomeFeedback.Reason.DOOR_SELECT_FAILED));
            return ActionResult.FAIL;
        }
        LOGGER.info("一般門選門已 checked（MEASURED）：session={} player={} station={} side={}", sessionUuid, player.getUuid(), door.key().logicalStationIndex(), door.key().wallSide());
        tellSelected(player);
        soundLocked(server, SessionRecoveryState.get(server).allFlushedSessions().get(sessionUuid).participants());
        return ActionResult.SUCCESS;
    }

    /** spec §11.3：只有主世界的艙能選一般門。 */
    private static boolean sourceSupported(SessionRecoveryRecord record) {
        return record.candidateContext().orElseThrow().sourceFamilyRef().role() == DimensionRole.OVERWORLD;
    }

    private static void tellWaiting(SuperpositionSessionManager sessions, ServerPlayerEntity player) {
        M7HomeFeedback.actionbar(player, sessions.orJournalStopped(M7HomeFeedback.Reason.CORRIDOR_BUILDING));
    }

    /** 旅程紀錄停止寫入之後這一趟的人都被凍結到重開伺服器，所以還在走廊裡的參與者都告知，不只點門的人。 */
    private static void tellJournalStopped(ServerWorld corridor, java.util.UUID sessionUuid) {
        var server = corridor.getServer();
        for (var person : SessionRecoveryState.get(server).flushedRecords().get(sessionUuid).participants()) {
            var member = server.getPlayerManager().getPlayer(person.playerUuid());
            if (member != null && member.getServerWorld() == corridor) M7HomeFeedback.actionbar(member, M7HomeFeedback.Reason.JOURNAL_STOPPED);
        }
    }

    private static void tellSelected(ServerPlayerEntity player) { player.sendMessage(Text.translatable("message.quantumchamber.candidate.selected"), true); }
    /** 已選定之後再點門。從投影艙出發的走廊，HOME 門也用它（M8 spec D-28）。 */
    public static void tellLocked(ServerPlayerEntity player) {
        player.sendMessage(Text.translatable("message.quantumchamber.candidate.locked"), true);
        TripSounds.REFUSED.play(player);
    }

    /** 選門已寫入，回家門的選定也用它：提示音等整隊回到艙內才播（1.6.0 C4）。 */
    public static void soundLocked(net.minecraft.server.MinecraftServer server, java.util.Collection<SessionRecoveryRecord.Participant> crew) {
        DoorLockedCue.selected(server, crew.stream().map(SessionRecoveryRecord.Participant::playerUuid).toList());
    }

    /** guard 已釋放後同步標記 failure；不發任何成功訊息，也不依賴 refresh、斷線或重啟收斂。 */
    private static void failSession(CorridorPageManager pages, java.util.UUID sessionUuid) {
        LOGGER.warn("側門選擇 checked 提交失敗，session={} 以 flushed authority 標記 failure 並安全返還", sessionUuid);
        try { pages.failCandidateSession(sessionUuid, new IllegalStateException("候選選擇 checked 提交失敗")); }
        catch (RuntimeException failure) {
            LOGGER.error("候選選擇失敗後無法標記 session failure，session={}：{}: {}", sessionUuid,
                    failure.getClass().getName(), failure.getMessage());
        }
    }
}
