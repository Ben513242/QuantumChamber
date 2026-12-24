package dev.quantumchamber.chamber;

import java.util.Objects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M7 T7-2（T7 設計稿 8.1、報告 D2；spec §11 :320–323、plan :383）：回程的在地提示。原因（{@link Reason}）→ translatable key 是純函式（{@link #key}），
 * 另有送出 actionbar 與到達 title 的小工具。chamber 不 import collapse：原艙檢查結果（RootStatus）與結案原因（CloseReason）→ {@link Reason} 的對應寫在 session manager
 * 與回程終局 owner。訊息一律是不帶參數的 translatable key（不印 UUID、schema、token 或 SID），兩份 locale（zh_tw、en_us）同 key；訊息不是 log。
 */
public final class M7HomeFeedback {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 到達 title 的淡入、停留、淡出（ticks）：比照 M5 的到達提示（原版的預設值），送 title 之前先明確送出，不沿用 client 先前的設定。 */
    public static final int TITLE_FADE_IN = 10, TITLE_STAY = 70, TITLE_FADE_OUT = 20;

    private M7HomeFeedback() {}

    /** 回程的提示原因（設計稿 8.1 的訊息表；{@link #CONTROLLER_PASSAGE} 是報告 D5 的 B Controller 字句）。 */
    public enum Reason {
        /** 點 HOME 門之後，A 的 SELECT_CHECK 票還沒 FULL（「正在檢查原艙…」）。 */
        CHECKING_ROOT,
        /** A 沒有供電（RootStatus.LOW）。 */
        ROOT_UNPOWERED,
        /** A 已停用（RootStatus.DISABLED）。 */
        ROOT_DISABLED,
        /** A 已拆除或身分不符（RootStatus.DESTROYED、IDENTITY_MISMATCH；spec §9.2 :262）。 */
        ROOT_DESTROYED,
        /** A 結構不完整（RootStatus.INVALID_STRUCTURE）。 */
        ROOT_INVALID,
        /** 檢查逾時（200 tick、{@code /reload}、A 結果 UNKNOWN；spec §7 :198）。 */
        CHECK_TIMEOUT,
        /** 同艙其他端已有旅程（spec v1.6 B :465；既有 key）。 */
        CHAMBER_BUSY,
        /** 原艙停止、回家的選擇保留（結案原因 ROOT_*）。 */
        RETURN_STOPPED,
        /** 通道已關閉（沿用 M5 的 key；只給沒有跨越的參與者）。 */
        PASSAGE_CLOSED,
        /** 跨越的傳送沒有完成、仍在 B。 */
        TRANSFER_FAILED,
        /** 已回到原本世界（title；spec §8 :221）。 */
        HOME_ARRIVED,
        /** 新走廊還在生成，HOME 門暫不受理（切片方案交 T7 項 #8）。 */
        CORRIDOR_BUILDING,
        /** 投影艙的身分無法確認（投影未核實、registry 讀不到或原艙身分不符），這次關門構成出發嘗試卻不能出發（M7 spec §6 :190；M8 spec D-26）。 */
        ENTRY_UNVERIFIED,
        /** 原艙已拆除（Dead Chamber），這次關門構成出發嘗試卻不能出發（M8 spec 第 6 節、D-26）。 */
        DEAD_CHAMBER,
        /** B Controller 在 PASSAGE（比較器 15）時的字句（報告 D5）；原艙沿用 M5 的 {@code controller_passage}。 */
        CONTROLLER_PASSAGE,
        /** 選 HOME 門的 checked 寫出沒有確認（例如 journal 的 atomic move 被外部程序拒絕），列保持未選定（T7-4 Step 0；spec §4.2「保持未選定、提示原因」）。 */
        SELECT_FAILED,
        /** HOME 占住期間，點門者以外的人點門（M8 spec 3.3、D-10）。 */
        HOME_SELECTING,
        /** 選一般門的 checked 寫入沒有成立，列保持未選定（M8 spec D-21）。 */
        DOOR_SELECT_FAILED,
        /** 1.4.0 W4：旅程紀錄確定要重開伺服器才會恢復，選門沒有成立；代替「請稍後再點一次」。出發被拒的 {@link StartRejection#JOURNAL_STOPPED} 用同一句。 */
        JOURNAL_STOPPED,
        /** 1.4.0 W5：通道開著時一個 tick 就到了門外很遠，不算走過量子膜（回家、一般投影通道與 M5 通道共用；字句暫定）。 */
        NOT_CROSSED,
        /** 投影艙 Controller 在一般門的通道開啟時的字句（M8 spec 第 10 節、D-16）。 */
        EXPLORE_CONTROLLER_PASSAGE
    }

    /** 點門或關門被拒的原因，送出時加上「被拒絕」的提示音（1.6.0 C4）；等待與結果類的不加。 */
    static boolean refused(Reason reason) {
        return switch (reason) {
            case ROOT_UNPOWERED, ROOT_DISABLED, ROOT_DESTROYED, ROOT_INVALID, CHECK_TIMEOUT, CHAMBER_BUSY, ENTRY_UNVERIFIED, DEAD_CHAMBER, SELECT_FAILED,
                    HOME_SELECTING, DOOR_SELECT_FAILED, JOURNAL_STOPPED -> true;
            case CHECKING_ROOT, RETURN_STOPPED, PASSAGE_CLOSED, TRANSFER_FAILED, HOME_ARRIVED, CORRIDOR_BUILDING, CONTROLLER_PASSAGE, NOT_CROSSED,
                    EXPLORE_CONTROLLER_PASSAGE -> false;
        };
    }

    /** {@code reason} 的 translatable key（純函式）。 */
    public static String key(Reason reason) {
        return switch (Objects.requireNonNull(reason, "reason")) {
            case CHECKING_ROOT -> "message.quantumchamber.m7.checking_root";
            case ROOT_UNPOWERED -> "message.quantumchamber.m7.root_unpowered";
            case ROOT_DISABLED -> "message.quantumchamber.m7.root_disabled";
            case ROOT_DESTROYED -> "message.quantumchamber.m7.root_destroyed";
            case ROOT_INVALID -> "message.quantumchamber.m7.root_invalid";
            case CHECK_TIMEOUT -> "message.quantumchamber.m7.check_timeout";
            case CHAMBER_BUSY -> "message.quantumchamber.m7.chamber_busy";
            case RETURN_STOPPED -> "message.quantumchamber.m7.return_stopped";
            case PASSAGE_CLOSED -> "message.quantumchamber.m5.passage_closed";
            case TRANSFER_FAILED -> "message.quantumchamber.m7.transfer_failed";
            case HOME_ARRIVED -> "title.quantumchamber.m7.home_arrived";
            case CORRIDOR_BUILDING -> "message.quantumchamber.m7.corridor_building";
            case ENTRY_UNVERIFIED -> "message.quantumchamber.m7.entry_unverified";
            case DEAD_CHAMBER -> "message.quantumchamber.m8.dead_chamber";
            case CONTROLLER_PASSAGE -> "message.quantumchamber.m7.controller_passage";
            case SELECT_FAILED -> "message.quantumchamber.m7.select_failed";
            case HOME_SELECTING -> "message.quantumchamber.m8.home_selecting";
            case DOOR_SELECT_FAILED -> "message.quantumchamber.m8.select_failed";
            case JOURNAL_STOPPED -> "message.quantumchamber.journal_stopped";
            case NOT_CROSSED -> "message.quantumchamber.passage_not_crossed";
            case EXPLORE_CONTROLLER_PASSAGE -> "message.quantumchamber.m8.controller_passage";
        };
    }

    /** 不帶參數的 translatable 文字。 */
    public static Text text(Reason reason) {
        return Text.translatable(key(reason));
    }

    /** 報告 D5：Controller 在 PASSAGE（比較器 15）時的字句 key——投影 B 另給 key，原艙沿用 M5 的「原艙維持封鎖」。 */
    public static String controllerPassageKey(ChamberInstanceKind kind) {
        return kind == ChamberInstanceKind.PROJECTION ? key(Reason.CONTROLLER_PASSAGE) : "message.quantumchamber.m5.controller_passage";
    }

    /** 同上；{@code explore} 是這座投影艙目前的旅程是一般門的（只看列的種類，不看通道是否還開著；M8 spec 第 10 節、D-16）。 */
    public static String controllerPassageKey(ChamberInstanceKind kind, boolean explore) {
        return explore && kind == ChamberInstanceKind.PROJECTION ? key(Reason.EXPLORE_CONTROLLER_PASSAGE) : controllerPassageKey(kind);
    }

    /** 對 {@code player} 送一則 actionbar。玩家是 null 或送出丟出時不做事（只記 DEBUG）：提示不影響流程。 */
    public static void actionbar(PlayerEntity player, Reason reason) {
        if (player == null) return;
        try { player.sendMessage(text(reason), true); }
        catch (RuntimeException failure) { LOGGER.debug("回程提示沒有送出（{}）：{}", reason, failure.toString()); }
        if (refused(reason)) TripSounds.REFUSED.play(player);
    }

    /** 對 {@code player} 送一則 title：先送淡入、停留、淡出，再送 title；不送 subtitle、不用 actionbar。玩家是 null 或送出丟出時不做事（只記 DEBUG）。 */
    public static void title(ServerPlayerEntity player, Reason reason) {
        if (player == null) return;
        try {
            player.networkHandler.sendPacket(new TitleFadeS2CPacket(TITLE_FADE_IN, TITLE_STAY, TITLE_FADE_OUT));
            player.networkHandler.sendPacket(new TitleS2CPacket(text(reason)));
        } catch (RuntimeException failure) { LOGGER.debug("回程 title 沒有送出（{}）：{}", reason, failure.toString()); }
    }
}
