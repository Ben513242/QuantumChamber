package dev.quantumchamber.chamber;

import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;

/** M1.2 的 session 邊界；M2 才安裝實際空間服務。 */
public interface ChamberSessionGateway {
    /**
     * COLLAPSE 與 PASSAGE 是 M5 的塌縮狀態（spec §5、§10.7）：COLLAPSING、SEALED 為 COLLAPSE，PASSAGE_READY 為 PASSAGE。
     * 兩者都只由 record（collapse view）推導、不看 runtime，而且都讓該原艙不能開新 session；不走返還流程。
     * BUSY（M7）：同艙另一端的回程（暫占或 HOME 列）占用這座艙；本端不取得門控制權，也不交出量子膜正規化。
     */
    enum Presence { NONE, ARMING, ACTIVE, RETURNING, UNKNOWN, COLLAPSE, PASSAGE, BUSY }
    enum StartResult { ARMED_ONLY, STAGING, STARTED, REJECTED }
    /**
     * M9（spec 5.3、plan [P-6]）：投影 Controller 的端點核對結果。VERIFIED＝{@link #entryVerified} 成立；DEAD＝投影本身已核實、但原艙 A 已拆除（Dead Chamber，M8 spec 第 6 節）；
     * 其餘（讀不到、不確定、身分不符、未核實）一律 UNVERIFIED。
     */
    enum EntryVerdict { VERIFIED, DEAD, UNVERIFIED }

    Presence presence(MinecraftServer server, UUID chamberUuid);
    default Presence localPresence(ServerWorld world, net.minecraft.util.math.BlockPos pos) {
        return world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity be && be.chamberUuid()!=null
                ? presence(world.getServer(),be.chamberUuid()) : Presence.NONE;
    }
    StartResult start(ServerWorld originWorld, ChamberControllerBlockEntity controller, List<UUID> participantUuids);
    boolean returnToOrigin(ServerWorld originWorld, ChamberControllerBlockEntity controller);

    /**
     * M7 spec v1.6 D：這座艙在 journal 只剩已 checked 的永久封存（每一列都是永久原因的 SEALED，而且沒有未確認寫入、roll-forward、隔離、runtime、暫占或走廊 reservation）。
     * 供電協調只在原艙停用而且實際斷電時據此解除保護；讀不到或不確定時一律回 false。
     */
    default boolean permanentlySealedOnly(MinecraftServer server, UUID chamberUuid) { return false; }

    /**
     * M7 T7-1（設計稿 2.2）：這座投影 Controller 是已核實的入口 B（同艙 COMPLETE 投影、原艙已登記，而且是該宇宙目前的 live world）。供電協調的 B 分支據此分辨
     * 未核實（比較器 0）。讀不到、不在原 server thread 或不確定時一律回 false。
     */
    default boolean entryVerified(ServerWorld world, ChamberControllerBlockEntity controller) { return false; }

    /**
     * M9（spec 5.3、plan [P-6]）：這座投影 Controller 的端點核對，一次算出已核實、Dead Chamber 或未核實。供電協調的投影分支每次刷新只呼叫一次，核實、燈號的 Dead 判定與
     * 外觀維護共用這個結果。預設由 {@link #entryVerified} 推得、不會回 DEAD；正式實作以一次 {@code HomeEndpointAuthority} 核對算出三者。讀不到或不確定時一律 UNVERIFIED。
     */
    default EntryVerdict entryStatus(ServerWorld world, ChamberControllerBlockEntity controller) {
        return entryVerified(world, controller) ? EntryVerdict.VERIFIED : EntryVerdict.UNVERIFIED;
    }

    /** M9（spec 5.3）：這座投影 Controller 是 Dead Chamber（投影已核實、原艙已拆除）。只讀 registry，不載入 A。預設等於 {@link #entryStatus} 是 DEAD。 */
    default boolean deadChamber(ServerWorld world, ChamberControllerBlockEntity controller) {
        return entryStatus(world, controller) == EntryVerdict.DEAD;
    }

    /**
     * M8 T10（M8 spec 第 10 節、D-16）：{@code pos} 的投影 Controller 目前的旅程是一般門的（不是回程）。只看列的種類，不看通道是否還開著；只用來選提示的字句。讀不到或不確定時一律回 false。
     */
    default boolean exploreTrip(ServerWorld world, net.minecraft.util.math.BlockPos pos) { return false; }

    /**
     * M7 T7-1（設計稿 2.2、8.2 M-4）：玩家親手把整面門由開切成關之後（門交易已提交、延後刷新之前）的通知；{@code controllerPos} 是這座艙的 Controller。
     * 實作不得影響門交易：呼叫端另以 catch 包住。
     */
    default void onPlayerClosedDoor(ServerWorld world, net.minecraft.util.math.BlockPos controllerPos, net.minecraft.entity.player.PlayerEntity player) { }

    /**
     * M8 T15（人工 smoke H05）：{@code player} 在這個 server tick 親手關門時，{@link #onPlayerClosedDoor} 是否已對他送出在地提示（chamber_busy、dead_chamber、
     * entry_unverified）。{@code ChamberControllerBlock.onUse} 在自己的門切換之後立刻問一次，成立就不再送艙體狀態的字句，提示才不會被蓋掉。讀一次就清掉。
     */
    default boolean consumeClosedDoorNotice(ServerWorld world, net.minecraft.entity.player.PlayerEntity player) { return false; }

    /**
     * M9（spec 3.3、[D-7]）：這座 Controller 最近一次 {@link #start} 回 REJECTED 時記下的原因（{@link StartRejection} 的五類；其餘拒絕點、或不是 REJECTED 時沒有）。
     * 讀一次就清；供電協調器在呼叫 {@code start} 之前與回來之後立刻讀（{@code StartRejectionNotices.observe}）。{@link StartResult} 不改；testmod 以鉤子取代 {@code start} 時回空，不提示。
     */
    default java.util.Optional<StartRejection> consumeStartRejection(ServerWorld world, ChamberControllerBlockEntity controller) { return java.util.Optional.empty(); }

    /** 正常返回代表exact原艙已設未知preset專用旗標；非正式adapter不得假ack。 */
    default void onUnknownSourcePreset(MinecraftServer server, dev.quantumchamber.persistence.SessionRecoveryRecord checked) {
        throw new UnsupportedOperationException("session gateway 未接未知來源preset拒絕通知");
    }
}
