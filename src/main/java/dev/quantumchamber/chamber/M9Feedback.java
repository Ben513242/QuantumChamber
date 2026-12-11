package dev.quantumchamber.chamber;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 的 actionbar 提示（spec 第 10 節、plan [P-6]）：key 一律是 {@value #PREFIX} 開頭的 translatable，不帶參數、UUID 或 schema（兩份 locale 同 key，JUnit
 * {@code M9LangTest} 與 {@code M7HomeFeedbackTest} 核）。送出集中在 {@link #actionbar}：玩家是 null 或送出丟出時不做事（只記 DEBUG），提示不影響流程（比照
 * {@code M7HomeFeedback.actionbar}）。{@code M7HomeFeedback} 與它的 key 不動。
 * <p>T6 先有放置與生存挖掘被拒的三則（spec 6.1.7、[D-37]、[D-40]、[D-44]）；等待、逾時與出發被拒的提示由之後的 task 加。
 */
public final class M9Feedback {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** M9 提示的 key 前首碼。 */
    public static final String PREFIX = "message.quantumchamber.m9.";

    private M9Feedback() {}

    /** M9 的提示（spec 第 10 節的 key）。 */
    public enum Message {
        /** 平行宇宙或走廊裡放合金、艙門、控制器（[D-37]）。 */
        PLACE_REFUSED("place_refused"),
        /** 原版維度裡開始挖、或挖完（閘門 3 照字面，任何維度）合金、艙門、控制器而定義不成立（spec 6.1.7 閘門 2、3，[D-40]）。 */
        MINE_REFUSED("mine_refused"),
        /** 平行宇宙或走廊裡開始挖合金、艙門、控制器（spec 6.1.7 閘門 2，[D-44]）。 */
        MINE_REFUSED_PROJECTION("mine_refused_projection");

        private final String key;

        Message(String suffix) { this.key = PREFIX + suffix; }

        /** 這則提示的 translatable key。 */
        public String key() { return key; }
    }

    /** 對 {@code player} 送一則 actionbar。玩家是 null 或送出丟出時不做事（只記 DEBUG）。 */
    public static void actionbar(PlayerEntity player, Message message) {
        if (player == null) return;
        try { player.sendMessage(Text.translatable(message.key()), true); }
        catch (RuntimeException failure) { LOGGER.debug("M9 提示沒有送出（{}）：{}", message, failure.toString()); }
    }
}
