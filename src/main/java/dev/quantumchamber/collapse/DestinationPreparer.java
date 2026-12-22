package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.UniverseDiscoveryRecord;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.collapse.CollapseService.WriteStep;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 目的端的準備（M8 T1，spec D-4）：預載目的世界（M5 spec §9.1）與投影（§6.5、§9.2）。由 {@link CollapseService} 純搬移出來，行為、log 字句與順序不變，供 legacy 候選列與
 * M8 的一般門列共用。每個 PREPARE 的 tick，呼叫端先 {@link #preload}，投影保護索引已退化時自己進 SEALED（§9.3），全部 FULL 之後才 {@link #project}；
 * 這一段回過 {@link Step.Prepared} 之後不得再呼叫 {@link #project}，由呼叫端記住（理由見 {@link #project}）。
 * <ul>
 * <li>只處理目的世界與 M5 的權威，不看、不寫 journal 的列：每個 tick 走一步（{@link #project}），結果以 {@link Step} 回傳；等待的 WARN、進 SEALED 與準備完成之後的事由呼叫端處置。</li>
 * <li>跨 tick 的簿記由呼叫端保管（{@link SessionProgress}、{@link SegmentProgress}），生命週期跟著呼叫端的 session 與 PREPARE 的段落；都不持久化。</li>
 * <li>每個呼叫端一個 instance：預載 ticket 的簿記在這裡，釋放的時機由呼叫端依自己的 journal 列決定（{@link #held}、{@link #release}），所以不同種類的列不共用一份簿記。</li>
 * <li>投影艙複製紅石電路（電路複製 spec 3.1、3.9）：PENDING 的第一次寫入成功之後，同一個 tick 從出發艙複製電路（{@link #copyCircuit}，盡力而為、不封存）；第一次寫入那一段的
 *     checkpoint 涵蓋外框 11×11×11 的 chunk，複製的格和投影一起存下。修復不複製。</li>
 * </ul>
 * 只在 server thread 使用。這裡的 log 都帶 {@link CollapseService#LOG_MARKER} 與 {@code session=}。
 */
final class DestinationPreparer {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /**
     * spec §9.1：M5 在目的世界的預載 chunk ticket（比照 {@code quantumchamber_source}／{@code quantumchamber_corridor}）。argument 是 session UUID，
     * radius 0（level FULL）：只讓預載範圍的 chunk 到達 FULL，不讓它們 tick。
     */
    private static final ChunkTicketType<UUID> DESTINATION_TICKET = ChunkTicketType.create("quantumchamber_destination", Comparator.comparing(UUID::toString));
    private final MinecraftServer server;
    /** 每個 session 在目的世界持有的預載 ticket（§9.1，以 session 為 key，不持久化）；什麼時候釋放由呼叫端決定（{@link #release}）。 */
    private final Map<UUID, DestinationTicket> destinations = new HashMap<>();

    DestinationPreparer(MinecraftServer server) { this.server = Objects.requireNonNull(server, "server"); }

    /** {@link #project} 這個 tick 的結果。 */
    sealed interface Step {
        /** 下一個 tick 再試；{@code reason} 是這個等待產生點（M9 T9：等待提示的類別），{@code what} 是正在等的事（併入呼叫端 §9.1 的 600 ticks WARN）。 */
        record Waiting(WaitReason reason, String what) implements Step {
            public Waiting { Objects.requireNonNull(reason, "reason"); Objects.requireNonNull(what, "what"); }
        }

        /** 投影已完成：這一段的寫法與寫入的格數。 */
        record Prepared(ProjectionWriter.Mode mode, int written) implements Step {
            public Prepared { Objects.requireNonNull(mode, "mode"); }
        }

        /** 進 SEALED 的原因與 root cause；journal 由呼叫端寫入。 */
        record Sealed(SealedReason reason, RuntimeException cause) implements Step {
            public Sealed { Objects.requireNonNull(reason, "reason"); Objects.requireNonNull(cause, "cause"); }
        }
    }

    /** {@link #readiness} 這個 tick 的結果。 */
    sealed interface Readiness {
        /** 目的端的前置條件都成立，可以提交 PASSAGE_READY。 */
        record Ready() implements Readiness { }

        /** 下一個 tick 再試；{@code reason} 是這個等待產生點（M9 T9：等待提示的類別），{@code what} 是正在等的事。 */
        record Waiting(WaitReason reason, String what) implements Readiness {
            public Waiting { Objects.requireNonNull(reason, "reason"); Objects.requireNonNull(what, "what"); }
        }

        /** 進 SEALED 的原因與 root cause；journal 由呼叫端寫入。 */
        record Sealed(SealedReason reason, RuntimeException cause) implements Readiness {
            public Sealed { Objects.requireNonNull(reason, "reason"); Objects.requireNonNull(cause, "cause"); }
        }
    }

    /** 一個 session 的投影簿記，跨 PREPARE 的段落保留。 */
    static final class SessionProgress {
        /**
         * 這個 session 寫過的投影方塊（第一次寫入或修復）還沒有被原生存檔 checkpoint 涵蓋（F5-1 fix round 1，quality Q-m1）：寫了方塊時設定，checkpoint 之後的再驗乾淨時清除
         * （{@link DestinationPreparer#project}）。跨 PREPARE 的段落保留：閘門失效、進入 SEALED 與重試之間也保留。修復一格都沒有寫時，它為真就仍要先做 checkpoint 才準備
         * 完成（F4b-2 spec S-M2 原本只在單一一段 PREPARE 內成立：上一段修復了方塊、checkpoint 之前閘門失效，下一段的修復寫 0 格就沒有 checkpoint 地提交 PASSAGE_READY）。
         * 不持久化：重啟之前沒有存到的修復，重啟之後的修復會再寫一次（寫了方塊就做 checkpoint）。
         */
        boolean uncheckpointed;
        /**
         * M8 T12A（spec 修訂 R-1 第 4 點、D-36）：投影艙第一次出現時死亡、playerdata 還沒有存下的玩家。{@link ProjectionArrival#arrive} 每死一人立即加入；之後第一次成功的原生存檔
         * checkpoint 之後，{@link ProjectionArrival#savePlayers} 取出並清空。放在這裡而不是 {@link SegmentProgress}：致死在判斷寫入結果之前，寫入或 checkpoint 失敗時呼叫端會丟掉
         * 整段進度，人卻已經死了，重試成功的那一次 checkpoint 才存得到他。不持久化（session 終局或重啟時丟棄，交給原版的存檔）。
         */
        final Set<UUID> killed = new LinkedHashSet<>();
        /** {@link ProjectionArrival#savePlayers} 的 WARN 去重（{@link CollapseService#sideEffect}；成功時清掉鍵）。 */
        final Map<String, String> warnings = new HashMap<>();
        /** 電路複製的 WARN 已記過（{@link DestinationPreparer#copyCircuit}；spec 3.8：同一個 session 只記一則，不論之後的重做成功或失敗、原因是否相同）。不持久化。 */
        boolean circuitCopyWarned;
    }

    /** 一段 PREPARE 的投影進度：進入 PREPARE 時建立、離開時丟棄。權威的狀態（projection ledger 的 PENDING／COMPLETE）不在這裡，每個 tick 重新查。 */
    static final class SegmentProgress {
        /** 最近一次登記到投影保護索引的已確認 entry（同一份不重複登記）。 */
        ProjectionLedger.Entry registered;
        /** 第一次寫入已寫完並逐格驗證（本段），之後只等 checkpoint、再驗與 COMPLETE；{@code writtenCells} 是那次實際改變的格數。 */
        boolean written;
        int writtenCells;
        /** 「第一次寫入之後被改動、已修復」的 INFO 已記過（每一段 PREPARE 一次，F4b-2 fix round 1，quality Q-I1）。 */
        boolean repairLogged;
    }

    /**
     * §9.1 的預載：這個 session 在目的世界還沒有 ticket 時，對 {@link PassageTransferPolicy#preloadChunks} 的每個 chunk 加上 {@link #DESTINATION_TICKET}（level FULL，argument
     * 是 session UUID）；之後每個 tick 以非建立模式（{@code getWorldChunk}，不載入、不阻塞）查詢，全部 FULL 才回 true。
     */
    boolean preload(UUID sid, ServerWorld world, ChamberFrame frame) {
        var held = destinations.get(sid);
        if (held == null || held.world() != world) {
            if (held != null) release(sid);
            held = new DestinationTicket(world, PassageTransferPolicy.preloadChunks(frame));
            // 先記下再加：加到一半丟出時，釋放會移除已加的（removeTicket 對沒有的 ticket 不做任何事）。
            destinations.put(sid, held);
            for (var chunk : held.chunks()) world.getChunkManager().addTicket(DESTINATION_TICKET, chunk, 0, sid);
        }
        for (var chunk : held.chunks()) if (world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null) return false;
        return true;
    }

    /** 這個 session 的預載 ticket 涵蓋的 chunk 數；只在 {@link #preload} 之後、{@link #release} 之前呼叫。 */
    int heldChunks(UUID sid) {
        return destinations.get(sid).chunks().size();
    }

    /** 目前在目的世界持有預載 ticket 的 session（快照）。 */
    List<UUID> held() {
        return List.copyOf(destinations.keySet());
    }

    /** 釋放這個 session 在目的世界的 ticket（沒有時不做任何事），回傳是否釋放了。 */
    boolean release(UUID sid) {
        var held = destinations.remove(sid);
        if (held == null) return false;
        for (var chunk : held.chunks()) held.world().getChunkManager().removeTicket(DESTINATION_TICKET, chunk, 0, sid);
        return true;
    }

    /**
     * 預載完成之後的投影（spec §6.5、§9.2；F4b-1 交下的呼叫順序），每個 tick 從權威重新推導：
     * <ol>
     * <li>projection ledger：未確認的寫入先收斂（以權威為單位退避）；仍未確認時等下一個 tick（可能是別的 session 的寫入：只重試收斂、不做新決策，也不進
     *     SEALED；F4b-2 fix round 1，quality Q-M1），損壞或讀不到時以結果帶的原因進 SEALED。M9 T12：之後先做 site 對齊與接管舊外殼（{@link ProjectionTakeover}，
     *     spec 4.3 第 0～4 步）：要等時等待、衝突或接管寫入失敗時進 SEALED；接管成立時重讀這座艙的 entry（此時是 COMPLETE）。沒有這個 (chamber, UniverseId) 的 entry 時做 §6.5 的實體交叉檢查：
     *     目的地的投影 Controller 位置已有 Controller 就是
     *     {@code PROJECTION_CONFLICT}，不寫 PENDING、不清 interior。已有 entry（PENDING 或 COMPLETE）時不做這個檢查。</li>
     * <li>§9.2 的衝突：目的 volume 與另一座艙的 COMPLETE 投影相交 → {@code PROJECTION_CONFLICT}，不覆寫。</li>
     * <li>PENDING：一律以 {@code writeProjection(PENDING)} 取得 site 驗證（plan Step 1 第 4 組；不直接拿查到的 COMPLETE 跳過驗證）：新 key 是 checked 寫入，
     *     既有 PENDING 是 {@code UNCHANGED}（照第一次寫入），既有 COMPLETE 是 {@code ALREADY_COMPLETE}（只修復）；site 不符是 {@code AUTHORITY_CORRUPT}。
     *     寫入沒有確認（含讀回失敗）就進 SEALED，不寫任何方塊（§6 收斂規則第 2 點）。確認之後以寫入結果登記到投影保護索引（只供辨識）。</li>
     * <li>投影艙第一次出現（M8 T12A，spec 修訂 R-1、D-34）：第一次寫入、而且寫入之前 Controller 不在時，寫之前先等預載範圍的 entity storage（{@link ChunkSaveCheckpoint#ready}；
     *     未就緒時下一個 tick 再試，併入 §9.1 的 600 ticks WARN），這時 {@link ProjectionWriter} 不檢查玩家。寫入之前不在、寫入之後在，就在判斷寫入結果之前交給
     *     {@link ProjectionArrival#arrive}：範圍內的玩家死亡、非玩家實體移除、粒子。Controller 已在（重做）與修復都不等、不經這裡，照舊等人、不致死。</li>
     * <li>電路複製（電路複製 spec 3.1～3.8）：第一次寫入回 {@code WRITTEN} 時，在第一次出現的處置之後、判斷寫入結果之前，從出發艙複製電路（{@link #copyCircuit}）。
     *     寫到一半當機之後的重做（PENDING、Controller 已在）也是第一次寫入，會再複製一次；修復、被擋、沒載入、驗證或寫入失敗都不複製。失敗只記 WARN，不影響這一步的結果。</li>
     * <li>寫方塊（{@link ProjectionWriter}）：第一次寫入（PENDING）或修復（COMPLETE）。玩家擋住、volume 的 chunk 不是都 FULL：下一個 tick 再試；
     *     驗證或寫入失敗：{@code PROJECTION_FAILED}，以結果帶的 failure 當 root cause。修復一格都沒有寫，而且這個 session 之前寫過的方塊都已有 checkpoint，而且（本艙, 宇宙）
     *     沒有「接管後還沒 checkpoint」的記號（{@link CollapseAuthorities#takeoverUncheckpointed}，M9 T12 [D-42]；有記號時照樣走下面的 checkpoint），就是準備完成
     *     （方塊沒有改變，不寫 ledger、不做 checkpoint）；修復寫了任何一格時，與第一次寫入一樣要先做下面的 checkpoint 才算準備完成（F5-1，F4b-2 spec S-M2），只是不寫 COMPLETE
     *     （ledger 已是 COMPLETE）。「之前寫過的方塊還沒有 checkpoint」跨 PREPARE 的段落記在 {@link SessionProgress#uncheckpointed}（F5-1 fix round 1，quality Q-m1：上一段修復了
     *     方塊、checkpoint 之前閘門失效時，下一段的修復寫 0 格也要先做 checkpoint）。</li>
     * <li>寫了方塊之後：checkpoint 的相關 chunks 先問 {@link ChunkSaveCheckpoint#ready}（未就緒等下一個 tick）。相關 chunks 在第一次寫入（ledger 是 PENDING）時是外框 11×11×11
     *     涵蓋的 chunk，tier 7 也一樣（電路複製 spec 3.9、D-7：複製的格可能在 7×7×7 的 chunk 之外）；修復時是投影尺寸的外框範圍。ready 與 save 用同一個集合。</li>
     * <li>checkpoint 之前，以修復模式再驗一次不變量 cell（F4b-1 交下的未保護窗口：PENDING 期間不變量 cell 不受保護，第一次寫入之後可能被改動）。修復了任何一格，
     *     或被擋住（玩家站在要修復的格上、chunk 不是 FULL）：不做 checkpoint，下一個 tick 再驗（F4b-2 fix round 1，quality Q-I1：不變量 cell 一直被改動時不會每個
     *     tick 都存檔；這是等待，併入 §9.1 的 600 ticks WARN，「已修復」的 INFO 每一段 PREPARE 只記一次）。</li>
     * <li>再驗乾淨才做原生存檔 checkpoint（失敗 {@code PROJECTION_FAILED}）。checkpoint 只存世界；成功之後立刻存下第一次出現的死者的 playerdata
     *     （{@link ProjectionArrival#savePlayers}，M8 T12A D-36：先世界、後玩家，之間當機只會多一份，不會遺失）。</li>
     * <li>checkpoint 之後、寫 COMPLETE 之前，以修復模式再驗一次：這次修復寫了任何一格，checkpoint 就沒有涵蓋它，不寫 COMPLETE，下一個 tick 從 checkpoint 之前的
     *     再驗重來。同一個 tick 內，checkpoint、這次驗證與 COMPLETE 的寫入之間只存第一次出現的死者的 playerdata（{@link ProjectionArrival#savePlayers}），不改世界，
     *     所以驗證通過時寫下的 COMPLETE 對應的就是 checkpoint 存下的方塊；只有 checkpoint 本身改動方塊時這次驗證才會修復（GameTest 以 checkpoint 探針模擬）。</li>
     * <li>第一次寫入：checked 寫入 COMPLETE（沒有確認就進 SEALED），確認之後登記到索引（不變量 cell 從這時起受保護）。之後（修復則直接）準備完成。</li>
     * </ol>
     * 這一段回過 {@link Step.Prepared} 之後，同一個 {@code segment} 不得再呼叫：這一段寫過方塊時 {@link SegmentProgress#written} 仍為真，每次呼叫都會再走到
     * {@link ChunkSaveCheckpoint#save}，也就是每個 tick 做一次全伺服器存檔。準備完成之後只重試提交 PASSAGE_READY。
     * <p>M10（spec 6.1～6.5）：接管處理之後、衝突檢查之前，以 {@link ProjectionTierSource} 決定這個宇宙的投影尺寸（既有 entry 優先，否則艙登記 record 的等級）。衝突以這個尺寸的
     * 外框範圍檢查；PENDING 帶這個尺寸寫入；之後的寫入、第一次出現、電路複製的複製區、修復那一段 checkpoint 的相關 chunks 與再驗都用寫入結果的 entry 的尺寸（第一次寫入那一段的
     * checkpoint 一律是外框 11×11×11，見上）。上面說的「volume」在 tier 11 時是外框範圍。
     */
    Step project(CollapseTarget target, SessionProgress session, SegmentProgress segment, ServerWorld world, ProjectionProtectionIndex index) {
        requireDestination(target, world.getRegistryKey());
        var frame = target.frame();
        var id = target.destination().id();
        var authorities = CollapseAuthorities.get(server);
        authorities.convergeIfNeeded(CollapseAuthorities.Authority.PROJECTION_LEDGER);
        var known = authorities.projection(target.chamberUuid(), id);
        if (known.status() == CollapseAuthorities.Lookup.Status.UNCONFIRMED) {
            // F4b-2 fix round 1（quality Q-M1，controller 裁定）：未確認的寫入可能是別的 session 的；收斂之前只重試收斂、不做新決策（spec §6 收斂規則第 2 點），
            // 也不進 SEALED。只有本 session 自己的 checked 寫入失敗才進 SEALED（下面的 PENDING 與 COMPLETE）。
            return new Step.Waiting(WaitReason.LEDGER_UNCONFIRMED, "projection ledger 有尚未確認的寫入（收斂之前不做新決策）");
        }
        if (!known.succeeded()) {
            return new Step.Sealed(known.sealedReason().orElseThrow(), known.failure().orElseThrow());
        }
        // M9 T12（spec 4.3 第 0～4 步）：site 對齊與接管舊外殼（ProjectionTakeover）。接管成立時重讀 known（[D-26]）：此時是本艙的 COMPLETE，不走下面 ABSENT 的實體交叉檢查。
        var takeover = ProjectionTakeover.prepare(server, authorities, index, world, target);
        if (takeover.stop() != null) return takeover.stop();
        if (takeover.tookOver()) {
            known = authorities.projection(target.chamberUuid(), id);
            if (!known.succeeded()) return new Step.Sealed(known.sealedReason().orElseThrow(), known.failure().orElseThrow());
        }
        if (known.status() == CollapseAuthorities.Lookup.Status.ABSENT) {
            switch (ProjectionWriter.controllerPresence(world, frame)) {
                case PRESENT -> {
                    return new Step.Sealed(SealedReason.PROJECTION_CONFLICT, new IllegalStateException("projection ledger 沒有這座艙在這個宇宙的 entry，目的地的投影 Controller 位置 "
                            + frame.controllerPos().toShortString() + " 卻已有 Controller（spec §6.5 的實體交叉檢查）：不寫 PENDING、不清 interior"));
                }
                case NOT_LOADED -> {
                    return new Step.Waiting(WaitReason.CONTROLLER_CHUNK_NOT_FULL, "投影 Controller 位置的 chunk 不是 FULL");
                }
                case ABSENT -> { }
            }
        }
        // M10 spec 6.1：這個宇宙的投影尺寸。既有 entry 優先；沒有時讀記憶體裡的艙登記 record（不讀 A 的方塊；registry 不健康時丟出，由呼叫端記 WARN、下一個 tick 再試，
        // 不在壞掉的登記檔上替這個宇宙決定永久的尺寸）。
        var tier = ProjectionTierSource.tier(known.value(), () -> registeredTier(target.chamberUuid()), frame, world);
        // M10 spec 6.4：以本艙這個尺寸的外框範圍，對索引裡各筆的外框範圍檢查衝突。
        var conflict = conflict(index.intersecting(world.getRegistryKey(), ChamberTierGeometry.bounds(frame, tier)), target.chamberUuid(), id);
        if (conflict.isPresent()) {
            return new Step.Sealed(SealedReason.PROJECTION_CONFLICT, new IllegalStateException("目的 volume 已有另一座艙的 COMPLETE 投影（spec §9.2，不覆寫）："
                    + conflict.get()));
        }
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(target.chamberUuid(), id, DimensionRole.OVERWORLD, frame.controllerPos(),
                frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING, Optional.empty(), tier));
        if (!pending.succeeded()) {
            return new Step.Sealed(pending.sealedReason().orElseThrow(), pending.failure().orElseThrow());
        }
        var entry = pending.entry().orElseThrow();
        // 之後一律用寫入結果的 entry 的尺寸（spec 6.1 規則補充：既有 key 時 ledger 回傳原本那一筆）。
        var size = entry.tier();
        if (!entry.equals(segment.registered)) {
            index.confirmed(pending);
            segment.registered = entry;
        }
        var mode = writeMode(pending.status());
        if (!segment.written) {
            // M8 T12A（spec 修訂 R-1 第 1、3 點、D-34）：第一次寫入、而且寫入之前 Controller 不在（ProjectionWriter.arriving，寫入器以同一個判定不檢查玩家），才可能是投影艙
            // 第一次出現。寫之前先等預載範圍的 entity storage：chunk 已 FULL、實體還沒從磁碟讀回時移除會漏掉，之後它們才出現在外殼裡。跨邊界的實體存在中心所在的 chunk，
            // 所以看預載範圍，不只看 volume。重做（Controller 已在）與修復不等（R-1 第 9 點）。
            boolean arriving = ProjectionWriter.arriving(world, frame, mode);
            if (arriving && !ChunkSaveCheckpoint.ready(world, Set.copyOf(PassageTransferPolicy.preloadChunks(frame)))) {
                return new Step.Waiting(WaitReason.ENTITY_STORAGE_NOT_LOADED, "目的世界的 entity storage 尚未完整載入，或伺服器已停止自動存檔（投影第一次出現之前）");
            }
            var first = ProjectionWriter.write(world, frame, mode, size);
            // 寫入之前不在、寫入之後在，就是第一次出現：在判斷寫入結果之前處置，所以「寫完才失敗」也只處置這一次（之後重試看到 Controller 已在，是重做）。不往外丟。
            if (arriving && ProjectionWriter.controllerPresence(world, frame) == ProjectionWriter.ControllerPresence.PRESENT) {
                ProjectionArrival.arrive(target, world, session.killed, size);
            }
            // 電路複製 spec 3.1：PENDING 的第一次寫入成功之後、同一個 tick、第一次出現的處置之後、checkpoint 之前複製出發艙的電路；修復不複製。盡力而為，不往外丟、不封存。
            if (mode == ProjectionWriter.Mode.FIRST_WRITE && first.status() == ProjectionWriter.Status.WRITTEN) {
                copyCircuit(target, session, world, index, size);
            }
            var firstStop = stopped(first);
            if (firstStop != null) return firstStop;
            if (mode == ProjectionWriter.Mode.REPAIR && first.written() == 0) {
                // M9 T12（spec 4.3 第 5 步、[D-42]）：（本艙, 宇宙）接管之後還沒 checkpoint 時，修復寫 0 格也走下面的 checkpoint（被接管者只有 PENDING 時，它寫的方塊可能還沒存下）。
                boolean takenOver = authorities.takeoverUncheckpointed(target.chamberUuid(), id);
                if (!session.uncheckpointed && !takenOver) {
                    // 修復一格都沒有寫，而且這個 session 寫過的方塊都已有 checkpoint：方塊與已完成的投影相同，不需要 checkpoint（F4b-2「偏離」第 2 條）。
                    return new Step.Prepared(mode, 0);
                }
                if (takenOver) {
                    LOGGER.info(LOG_MARKER, "這次修復一格都沒有寫，但這座艙接管這個宇宙的舊外殼之後還沒有原生存檔 checkpoint（[D-42]）：READY 之前仍先做 checkpoint：session={} chamber={}",
                            target.sessionUuid(), target.chamberUuid());
                } else {
                    // F5-1 fix round 1（quality Q-m1）：上一段 PREPARE 寫過的方塊（例如修復之後、checkpoint 之前閘門失效）還沒有 checkpoint 涵蓋：這次修復一格都沒有寫，READY
                    // 之前仍走下面同一條 checkpoint 的流程（每段 PREPARE 只會到這裡一次）。
                    LOGGER.info(LOG_MARKER, "這次修復一格都沒有寫，但這個 session 之前寫過的投影方塊還沒有原生存檔 checkpoint（例如上一段 PREPARE 在 checkpoint 之前中斷）："
                            + "READY 之前仍先做 checkpoint：session={} chamber={}", target.sessionUuid(), target.chamberUuid());
                }
            }
            // 寫了方塊（第一次寫入，或修復寫了任何一格），或之前寫過的方塊還沒有 checkpoint：READY 之前要有原生存檔 checkpoint（F5-1，F4b-2 spec S-M2：修復之後、存檔之前
            // crash 時，修復會遺失而 READY 已提交）。checkpoint 之前與之後的再驗、只在再驗乾淨時存檔，都與第一次寫入相同（不會每個 tick 存檔，F4b-2 Q-I1）。
            segment.written = true;
            segment.writtenCells = first.written();
            session.uncheckpointed = true;
        }
        // 電路複製 spec 3.9、D-7：第一次寫入那一段的 checkpoint 涵蓋外框 11×11×11 的 chunk（tier 7 也一樣），複製的格才和投影一起存下；修復照舊用投影尺寸的外框範圍。
        // 兩者都是預載範圍的子集。
        var chunks = mode == ProjectionWriter.Mode.FIRST_WRITE ? volumeChunks(frame, ChamberTier.ADVANCED) : volumeChunks(frame, size);
        if (!ChunkSaveCheckpoint.ready(world, chunks)) {
            return new Step.Waiting(WaitReason.CHECKPOINT_NOT_READY, "目的 chunks 的原生存檔 checkpoint 未就緒（chunk 或 entity storage 尚未完整載入，或伺服器已停止自動存檔）");
        }
        // checkpoint 之前先再驗（F4b-2 fix round 1，quality Q-I1）：修復了任何一格、或被擋住，都不存檔、下一個 tick 再驗，所以不變量 cell 一直被改動
        // （或有人站在要修復的格上）時不會每個 tick 都做一次 checkpoint（ChunkSaveCheckpoint 的呼叫端契約）。
        var recheck = ProjectionWriter.write(world, frame, ProjectionWriter.Mode.REPAIR, size);
        var recheckStop = stopped(recheck);
        if (recheckStop != null) return recheckStop;
        if (recheck.written() > 0) {
            return repairedBeforeComplete(target, segment, recheck.written());
        }
        try {
            ChunkSaveCheckpoint.save(server, Map.of(world, chunks));
        } catch (RuntimeException failure) {
            return new Step.Sealed(SealedReason.PROJECTION_FAILED, failure);
        }
        // M8 T12A（spec 修訂 R-1 第 4 點第 6 步、D-36）：checkpoint 只存世界，存下來之後才存第一次出現的死者的 playerdata。先取出名單並清空，失敗只記 WARN、不往外丟，
        // 所以不會因為它每個 tick 再做一次全伺服器存檔。不改世界，下面的驗證結論不變。
        ProjectionArrival.savePlayers(server, session, target.sessionUuid());
        var verify = ProjectionWriter.write(world, frame, ProjectionWriter.Mode.REPAIR, size);
        var verifyStop = stopped(verify);
        if (verifyStop != null) return verifyStop;
        if (verify.written() > 0) {
            return repairedBeforeComplete(target, segment, verify.written());
        }
        // checkpoint 存下的就是目前的方塊（之後的再驗沒有改動）：這個 session 寫過的方塊都已有 checkpoint（F5-1 fix round 1，Q-m1）；接管之後的方塊也已存下（M9 T12 [D-42]，清除記號）。
        session.uncheckpointed = false;
        authorities.clearTakeoverUncheckpointed(target.chamberUuid(), id);
        if (mode == ProjectionWriter.Mode.FIRST_WRITE) {
            var complete = authorities.writeProjection(entry.withStatus(ProjectionLedger.Entry.Status.COMPLETE));
            if (!complete.succeeded()) {
                return new Step.Sealed(complete.sealedReason().orElseThrow(), complete.failure().orElseThrow());
            }
            index.confirmed(complete);
            segment.registered = complete.entry().orElseThrow();
        }
        return new Step.Prepared(mode, segment.writtenCells);
    }

    /**
     * 準備完成之後、提交 PASSAGE_READY 之前，目的端的前置條件（M5 spec §10.2；M8 T10 由 {@link CollapseService} 的 {@code ready} 搬移，順序、條件與字句不變）：
     * <ol>
     * <li>預載的 chunk 仍全部 FULL。</li>
     * <li>相關權威（{@link CollapseService#readyAuthorities}）先收斂，仍有尚未確認的寫入時等待（M5 spec §6 收斂共通第 2 點）。</li>
     * <li>投影是 COMPLETE；不在時是已確認的寫入不見了（{@code AUTHORITY_CORRUPT}）。</li>
     * <li>NEW：discovery record 仍在而且 gameplay-eligible。EXISTING：再次通過 §8.1 的重驗（{@link DestinationResolver} 的 EXISTING 分支只讀不寫）。</li>
     * </ol>
     */
    Readiness readiness(CollapseTarget target, ServerWorld world) {
        if (!preload(target.sessionUuid(), world, target.frame())) {
            return new Readiness.Waiting(WaitReason.READY_PRELOAD_NOT_FULL, "PASSAGE_READY 的前置條件：預載目的世界（chunk 還沒全部 FULL）");
        }
        var id = target.destination().id();
        var authorities = CollapseAuthorities.get(server);
        boolean created = target.candidate() instanceof QuantumCandidate.New;
        for (var authority : CollapseService.readyAuthorities(created)) {
            authorities.convergeIfNeeded(authority);
            if (authorities.unconfirmed(authority)) {
                return new Readiness.Waiting(WaitReason.READY_AUTHORITY_UNCONFIRMED, "PASSAGE_READY 的前置條件：" + authority + " 有尚未確認的寫入（收斂之前不提交）");
            }
        }
        var projection = authorities.projection(target.chamberUuid(), id);
        if (!projection.succeeded()) {
            return new Readiness.Sealed(projection.sealedReason().orElseThrow(), projection.failure().orElseThrow());
        }
        if (projection.value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isEmpty()) {
            return new Readiness.Sealed(SealedReason.AUTHORITY_CORRUPT, new IllegalStateException("準備完成之後，projection ledger 沒有這座艙在這個宇宙的 COMPLETE entry"
                    + "（已確認的寫入不見了，spec §6）：" + projection.status()));
        }
        if (!created) {
            return switch (DestinationResolver.forServer(server).resolve(target)) {
                case ResolveResult.Wait wait -> new Readiness.Waiting(WaitReason.EXISTING_REVALIDATION, "PASSAGE_READY 之前 EXISTING 的重驗：" + wait.reason());
                case ResolveResult.Sealed sealed -> new Readiness.Sealed(sealed.reason(), sealed.failure());
                case ResolveResult.Resolved ignored -> new Readiness.Ready();
            };
        }
        var discovered = authorities.discovery(id);
        if (discovered.status() == CollapseAuthorities.Lookup.Status.WAIT) {
            return new Readiness.Waiting(WaitReason.DISCOVERY_UNCONFIRMED, "PASSAGE_READY 的前置條件：discovery 有尚未確認的寫入（收斂之前不提交）");
        }
        if (!discovered.succeeded()) {
            return new Readiness.Sealed(discovered.sealedReason().orElseThrow(), discovered.failure().orElseThrow());
        }
        if (discovered.value().filter(UniverseDiscoveryRecord::gameplayEligible).isEmpty()) {
            return new Readiness.Sealed(SealedReason.AUTHORITY_CORRUPT, new IllegalStateException("NEW 的 discovery record 在 RESOLVE 已確認，PASSAGE_READY 之前卻不在或不是"
                    + " gameplay-eligible（spec §6.4、§10.2）：" + discovered.status()));
        }
        return new Readiness.Ready();
    }

    /** 投影只寫進目標宇宙的主世界（M8 T10：原艙、當站與目的地三個世界有同座標的艙）。不符是呼叫端的錯誤，什麼都還沒寫。 */
    static void requireDestination(CollapseTarget target, RegistryKey<World> world) {
        var expected = UniverseKeys.world(target.destination().id(), DimensionRole.OVERWORLD);
        if (!expected.equals(world)) throw new IllegalArgumentException("投影的目的世界不符：應為 " + expected.getValue() + "，實得 " + world.getValue());
    }

    /**
     * 電路複製（spec 3.1～3.8）：從出發艙（{@link CollapseTarget#sourceWorld}，同 XYZ、同朝向）把複製區的電路寫進剛完成第一次寫入的投影四周（{@link ProjectionCircuitCopier}），
     * {@code tier} 是這次寫入的投影尺寸。盡力而為（D-6）：來源世界不在、來源沒有載入、例外或某一格沒寫成，都只記 WARN，不封存、不等待、不往外丟；WARN 同一個 session 只記一則
     * （{@link SessionProgress#circuitCopyWarned}，spec 3.8），字句固定，原因與明細在例外裡。寫成任何一格時記一則 INFO（新寫幾格、原本就是幾格）。
     */
    private void copyCircuit(CollapseTarget target, SessionProgress session, ServerWorld world, ProjectionProtectionIndex index, ChamberTier tier) {
        var sid = target.sessionUuid();
        ProjectionCircuitCopier.Result result;
        RuntimeException failure;
        try {
            var source = server.getWorld(target.sourceWorld());
            if (source == null) {
                result = new ProjectionCircuitCopier.Result(0, 0, Optional.empty());
                failure = new IllegalStateException("出發艙的世界沒有載入：" + target.sourceWorld().getValue());
            } else {
                result = ProjectionCircuitCopier.copy(source, world, target.frame(), tier, index, target.chamberUuid(), target.destination().id());
                failure = result.failure().orElse(null);
            }
        } catch (RuntimeException unexpected) {
            // copy 本身不往外丟；這裡只防 getWorld 之類的意外，結果照樣不往外丟。
            result = new ProjectionCircuitCopier.Result(0, 0, Optional.empty());
            failure = unexpected;
        }
        if (failure != null && !session.circuitCopyWarned) {
            session.circuitCopyWarned = true;
            LOGGER.warn(LOG_MARKER, "投影艙複製紅石電路沒有完成：不封存、旅程照常，這座投影艙少了這部分電路（電路複製 spec 3.8、D-6；同一個 session 只記這一則）：session={} chamber={}：{}",
                    sid, target.chamberUuid(), FailureText.describe(failure), failure);
        }
        if (result.placed() > 0) {
            LOGGER.info(LOG_MARKER, "投影艙複製了出發艙的紅石電路（電路複製 spec 3.1）：session={} chamber={} 新寫 {} 格、原本就是 {} 格", sid, target.chamberUuid(),
                    result.newlyWritten(), result.alreadyInPlace());
        }
    }

    /**
     * 第一次寫入之後、寫 COMPLETE 之前的再驗修復了 {@code written} 格（F4b-2 fix round 1，quality Q-I1）：不寫 COMPLETE，下一個 tick 再驗，乾淨才做
     * checkpoint。INFO 這一段 PREPARE 只記一次（{@link SegmentProgress#repairLogged}）；這也是等待，併入 §9.1 的 600 ticks WARN。
     */
    private static Step repairedBeforeComplete(CollapseTarget target, SegmentProgress segment, int written) {
        if (!segment.repairLogged) {
            segment.repairLogged = true;
            LOGGER.info(LOG_MARKER, "投影的不變量 cell 在寫入之後被改動，已修復 {} 格；要等再驗沒有改動才做 checkpoint，之後才寫 COMPLETE（修復時不寫）、準備完成"
                    + "（這一段 PREPARE 只記一次）：session={} chamber={}", written, target.sessionUuid(), target.chamberUuid());
        }
        return new Step.Waiting(WaitReason.INVARIANT_UNSTABLE, "投影的不變量 cell 在第一次寫入之後一直被改動（每次再驗都要修復，checkpoint 要等再驗沒有改動才做）");
    }

    /**
     * 寫入器結果的共同處置（{@link #writeStep}，F4b-2 fix round 1，quality Q-M5）：PROCEED 回 null（繼續）；WAIT 是等待、SEAL 以結果帶的 failure 回
     * SEALED(PROJECTION_FAILED)，兩者都由 {@link #project} 直接回傳。
     */
    private static Step stopped(ProjectionWriter.Result result) {
        return switch (writeStep(result.status())) {
            case PROCEED -> null;
            case WAIT -> new Step.Waiting(waitingReason(result), waitingFor(result));
            case SEAL -> new Step.Sealed(SealedReason.PROJECTION_FAILED, result.failure().orElseThrow());
        };
    }

    /**
     * 投影寫入時的等待產生點（M9 T9，spec 2.5：BLOCKED_BY_PLAYER 是 OCCUPIED，NOT_LOADED 是 LOADING）。窮舉 switch（M9 T10 Step 0，T9 審查 M-3）：{@link #writeStep} 只有 WAIT
     * 才走到這裡；多一種等待的寫入狀態時，編譯就會要求在這裡決定它的類別。
     */
    private static WaitReason waitingReason(ProjectionWriter.Result result) {
        return switch (result.status()) {
            case BLOCKED_BY_PLAYER -> WaitReason.WRITER_BLOCKED_BY_PLAYER;
            case NOT_LOADED -> WaitReason.WRITER_NOT_LOADED;
            case WRITTEN, VERIFY_FAILED, WRITE_FAILED -> throw new IllegalStateException("不是等待的投影寫入狀態：" + result.status());
        };
    }

    /** 投影寫入時要等的事（WARN 的字句）。 */
    private static String waitingFor(ProjectionWriter.Result result) {
        return result.status() == ProjectionWriter.Status.BLOCKED_BY_PLAYER ? "玩家的 bbox 與要寫入的投影 cell 相交（不把方塊寫在玩家身上）：" + result.blockingPlayers()
                : "投影 volume 的 chunk 不是都 FULL";
    }

    /** {@link ProjectionWriter.Result} 的下一步（純函式）；{@link WriteStep} 留在 {@link CollapseService}（既有 JUnit 的接點）。 */
    static WriteStep writeStep(ProjectionWriter.Status status) {
        return switch (Objects.requireNonNull(status, "status")) {
            case WRITTEN -> WriteStep.PROCEED;
            case BLOCKED_BY_PLAYER, NOT_LOADED -> WriteStep.WAIT;
            case VERIFY_FAILED, WRITE_FAILED -> WriteStep.SEAL;
        };
    }

    /**
     * 確認之後的 PENDING 寫入結果決定寫法（純函式，spec §9.2）：新 key（{@code WRITTEN}）與既有 PENDING（{@code UNCHANGED}）照第一次寫入；既有 COMPLETE
     * （{@code ALREADY_COMPLETE}）只修復。其他狀態沒有確認，是 caller 錯誤。
     */
    static ProjectionWriter.Mode writeMode(CollapseAuthorities.WriteResult.Status status) {
        return switch (Objects.requireNonNull(status, "status")) {
            case WRITTEN, UNCHANGED -> ProjectionWriter.Mode.FIRST_WRITE;
            case ALREADY_COMPLETE -> ProjectionWriter.Mode.REPAIR;
            case UNCONFIRMED, WRITE_FAILED, CORRUPT, UNREADABLE -> throw new IllegalArgumentException("沒有確認的 PENDING 不能決定寫法：" + status);
        };
    }

    /** §9.2 的衝突（純函式）：相交的已登記投影中，另一座艙（或另一個宇宙）的 COMPLETE；本艙在這個宇宙的 entry（PENDING 或 COMPLETE）與 PENDING 都不算。 */
    static Optional<ProjectionLedger.Entry> conflict(List<ProjectionLedger.Entry> intersecting, UUID chamber, UniverseId universe) {
        return intersecting.stream().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                && !(entry.chamberUuid().equals(chamber) && entry.universeId().equals(universe))).findFirst();
    }

    /** 投影的 7×7×7 涵蓋的 chunk（tier 7 的 {@link #volumeChunks(ChamberFrame, ChamberTier)}；{@code CollapseService.volumeChunks} 與 JUnit 的接點）。 */
    static Set<ChunkPos> volumeChunks(ChamberFrame frame) {
        return volumeChunks(frame, ChamberTier.STANDARD);
    }

    /**
     * 投影依尺寸的外框範圍涵蓋的 chunk（原生存檔 checkpoint 的相關 chunks；M10 spec 6.5）。是 {@link PassageTransferPolicy#preloadChunks} 的子集：預載是本體 bbox 外擴 3 格，
     * 外框範圍是外擴 2 格。
     */
    static Set<ChunkPos> volumeChunks(ChamberFrame frame, ChamberTier tier) {
        var bounds = ChamberTierGeometry.bounds(frame, tier);
        var chunks = new LinkedHashSet<ChunkPos>();
        for (int x = bounds.getMinX() >> 4; x <= bounds.getMaxX() >> 4; x++)
            for (int z = bounds.getMinZ() >> 4; z <= bounds.getMaxZ() >> 4; z++) chunks.add(new ChunkPos(x, z));
        return Set.copyOf(chunks);
    }

    /**
     * 這座艙在艙登記檔的等級（M10 spec 6.1 第 2 點，前例 {@code TakeoverJudgment.root}）：record 存在（含已拆除）時是它的等級，不存在時為空。登記檔不健康時丟出
     * （開服時已擋下，執行期間不會發生）。
     */
    private Optional<ChamberTier> registeredTier(UUID chamber) {
        var state = ChamberRegistryState.get(server);
        state.requireHealthy();
        return Optional.ofNullable(state.registry().records().get(chamber)).map(record -> record.tier());
    }

    /** 一個 session 在目的世界持有的預載 ticket：世界與 ticket 涵蓋的 chunk（{@link PassageTransferPolicy#preloadChunks}）。 */
    private record DestinationTicket(ServerWorld world, List<ChunkPos> chunks) { }
}
