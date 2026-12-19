package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberLamp;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;

/**
 * M9 T8（spec 3.3、V09）：出發被拒提示的 GameTest 共用步驟，原艙（default 的 {@code M2CorridorGameTests}）與投影艙（{@code M7ExploreDepartureGameTests}）都用。
 * 一座艙的觀察對象是 {@link Watch}：艙內參與者的 actionbar 以 {@link M5GameTestSupport#hud} 讀（M9 的 key 在 {@code m9Overlays}）、比較器、燈號與協調器的去重紀錄
 * （以反射讀 {@code StartRejectionNotices.INSTANCE.entries}，只讀）。key 寫成字面，RED 階段 production 還沒有這些 key 也能編譯。
 * <p>共用的順序（各案依需要取用）：
 * <ol>
 * <li>呼叫端造出原因、讀掉舊封包，觸發第一次被拒（上電或關門），以 {@link Watch#requireEach} 斷言每位參與者恰一則。</li>
 * <li>{@link #dedupe}：之後 199 ticks 內每個 tick 都沒有 M9 提示（第 199 tick 另外強制刷新一次），第 200 tick 強制刷新再各恰一則；比較器始終 7、燈號 2。</li>
 * <li>{@link #categoryChange}：疊上另一個排在前面的原因，下一次刷新立即送新類別；拿掉之後回到原本的類別，也立即送。</li>
 * <li>{@link #resolved}：解除原因、強制刷新：不送提示、紀錄清除（呼叫端另斷言出發成功）。</li>
 * </ol>
 */
final class M9StartRejectionSupport {
    static final String PREFIX = "message.quantumchamber.m9.start_rejected.";
    static final String PARTICIPANT_BUSY = PREFIX + "participant_busy";
    static final String PLATFORM_UNSUPPORTED = PREFIX + "platform_unsupported";
    static final String DATA_UNAVAILABLE = PREFIX + "data_unavailable";
    static final String CORRIDOR_FULL = PREFIX + "corridor_full";
    static final String JOURNAL_UNAVAILABLE = PREFIX + "journal_unavailable";
    /** Controller 在 READY 時的艙體字句的 key（「條件已齊，等待啟動。」；[D-27] 之後，同一 tick 出發被拒時不送）。 */
    static final String READY_TEXT = "message.quantumchamber.controller.ready";

    private M9StartRejectionSupport() {}

    /**
     * 一座艙的觀察對象。{@code step} 包住每個排程的 callback（失敗時走該案的收尾：default 是 {@link #defaultStep}，投影艙是 {@code HomeEntry::step}）。
     */
    record Watch(TestContext c, ServerWorld world, ChamberFrame frame, List<ConnectedGameTestPlayer> participants, Function<Runnable, Runnable> step) {
        /** 讀掉每位參與者目前收到的封包。 */
        void drain() { participants.forEach(M5GameTestSupport::hud); }

        /** 強制刷新這座 Controller 一次（與排程刻、neighbor update 同一個入口）。 */
        void refresh() { ChamberControllerBlock.refreshState(world, frame.controllerPos()); }

        int comparator() { return M7HomePassageSupport.comparator(world, frame); }

        int lamp() { return world.getBlockState(frame.controllerPos()).get(ChamberControllerBlock.LAMP); }

        /** 比較器 7、燈號 2（spec V09「比較器始終 7（燈號 2）」）。 */
        void requireReady(String where) {
            int comparator = comparator(), lamp = lamp();
            if (comparator != 7 || lamp != ChamberLamp.READY)
                throw new GameTestException("M9_REJECT_NOT_READY（" + where + "）：出發被拒時比較器 7、燈號 2：comparator=" + comparator + " lamp=" + lamp);
        }

        /** 每位參與者自上次讀取之後的 M9 提示恰為 {@code key} 一則。 */
        void requireEach(String key, String where) {
            for (var connection : participants) {
                var hud = M5GameTestSupport.hud(connection);
                if (!hud.m9Overlays().equals(List.of(key)))
                    throw new GameTestException("M9_REJECT_PROMPT_WRONG（" + where + "）：參與者 " + connection.player().getName().getString() + " 要恰好收到一則 " + key
                            + "：m9=" + hud.m9Overlays() + " 其他=" + hud.overlays());
            }
        }

        /** 每位參與者自上次讀取之後都沒有 M9 提示。 */
        void requireNone(String where) {
            for (var connection : participants) {
                var hud = M5GameTestSupport.hud(connection);
                if (!hud.m9Overlays().isEmpty())
                    throw new GameTestException("M9_REJECT_PROMPT_UNEXPECTED（" + where + "）：參與者 " + connection.player().getName().getString() + " 不應收到 M9 提示："
                            + hud.m9Overlays());
            }
        }

        /** 協調器對這座 Controller 還有去重紀錄（反射讀 {@code StartRejectionNotices.INSTANCE.entries}，只讀）。 */
        boolean recorded() {
            var notices = M4CandidateTestAccess.get(classNamed("dev.quantumchamber.chamber.StartRejectionNotices"), "INSTANCE");
            var entries = (Map<?, ?>) M4CandidateTestAccess.get(notices, "entries");
            var key = world.getRegistryKey();
            var pos = frame.controllerPos();
            for (var recorded : entries.keySet()) {
                if (key.equals(M4CandidateTestAccess.get(recorded, "world")) && pos.equals(M4CandidateTestAccess.get(recorded, "pos"))) return true;
            }
            return false;
        }

        /** 排在第 {@code tick} 個 test tick（以 {@link #step} 包住）。 */
        void at(long tick, Runnable body) { c.runAtTick(tick, step.apply(body)); }
    }

    private static Class<?> classNamed(String name) {
        try { return Class.forName(name); }
        catch (ClassNotFoundException missing) { throw new IllegalStateException(missing); }
    }

    /**
     * 第一次被拒的提示已在這個 tick 送出之後呼叫：之後 199 ticks 內每個 tick 都沒有 M9 提示，比較器 7、燈號 2；第 199 tick 另外強制刷新一次，仍不送；第 200 tick 強制刷新，
     * 每位參與者恰收到一則 {@code key}（那個 tick 的排程刷新若先送了，強制刷新不再送，合起來仍是一則）。之後執行 {@code then}（在第 200 tick 的 callback 裡）。
     */
    static void dedupe(Watch w, String key, String label, Runnable then) {
        quiet(w, w.c().getTick() + 1, w.world().getServer().getTicks(), false, key, label, then);
    }

    /**
     * {@link #dedupe} 的逐 tick 監看：每個 callback 只排下一個 tick（不一次排 200 個：原版 {@code GameTestState} 在逐一執行排程時，同一輪大量新增會讓 hash map 重排，
     * 正在執行的那一個可能被再執行一次）。距上一則的 server tick 數由 callback 當下讀，不靠 test tick 推算。{@code saw199} 記第 199 tick 的分支已執行：
     * elapsed 跳號（例如由 198 直接到 200）時第 200 tick 的分支丟出，不悄悄略過 199 的檢查（T8 審查 M-5）。
     */
    private static void quiet(Watch w, long tick, int sent, boolean saw199, String key, String label, Runnable then) {
        w.at(tick, () -> {
            int elapsed = w.world().getServer().getTicks() - sent;
            if (elapsed < 199) {
                w.requireNone(label + "（上一則之後第 " + elapsed + " tick）");
                w.requireReady(label + "（上一則之後第 " + elapsed + " tick）");
                quiet(w, tick + 1, sent, false, key, label, then);
            } else if (elapsed == 199) {
                w.requireNone(label + "（第 199 tick，刷新之前）");
                w.refresh();
                w.requireNone(label + "（第 199 tick 的刷新）");
                w.requireReady(label + "（第 199 tick）");
                quiet(w, tick + 1, sent, true, key, label, then);
            } else if (elapsed == 200) {
                if (!saw199) throw new GameTestException("M9_REJECT_TICK_DRIFT（" + label + "）：逐 tick 監看跳過了第 199 tick（直接到第 200 tick）");
                w.refresh();
                w.requireEach(key, label + "（第 200 tick 的刷新）");
                w.requireReady(label + "（第 200 tick）");
                then.run();
            } else {
                throw new GameTestException("M9_REJECT_TICK_DRIFT（" + label + "）：逐 tick 監看跳過了第 199、200 tick：距上一則 " + elapsed);
            }
        });
    }

    /**
     * 類別改變（spec 3.3「類別和上一則不同」）：{@code install} 疊上一個排在前面的原因，強制刷新：每位參與者立即收到一則 {@code changed}（距上一則不到 200 ticks）；
     * {@code remove} 拿掉它、強制刷新：回到 {@code key}，也立即送一則。比較器始終 7、燈號 2。
     */
    static void categoryChange(Watch w, String key, String changed, Runnable install, Runnable remove, String label) {
        w.drain();
        install.run();
        w.refresh();
        w.requireEach(changed, label + "（類別改成 " + changed + "）");
        w.requireReady(label + "（類別改變）");
        remove.run();
        w.refresh();
        w.requireEach(key, label + "（類別改回 " + key + "）");
        w.requireReady(label + "（類別改回）");
    }

    /** 解除原因（{@code resolve}）、強制刷新：不送 M9 提示、協調器的紀錄清除（spec V09「解除原因後出發成功，紀錄清除」；出發由呼叫端斷言）。 */
    static void resolved(Watch w, Runnable resolve, String label) {
        resolve.run();
        w.drain();
        w.refresh();
        w.requireNone(label + "（解除原因之後）");
        if (w.recorded()) throw new GameTestException("M9_REJECT_RECORD_NOT_CLEARED（" + label + "）：解除原因、出發受理之後，協調器的去重紀錄要清除");
    }

    /**
     * 經 Controller 關門（[D-27]，spec 3.3、V09 (a)(b)）之後立刻呼叫：艙內每位參與者恰收到一則 {@code key}、沒有其他 actionbar（沒有艙體字句，例如「條件已齊，等待啟動。」）；
     * {@code clicker} 是參與者時他就在其中（由協調器送，onUse 不再送）；不是參與者時，他也恰收到一則 {@code key}（由 onUse 送）、沒有艙體字句。比較器 7、燈號 2。
     */
    static void requireClickPrompts(Watch w, ConnectedGameTestPlayer clicker, boolean participant, String key, String label) {
        for (var connection : w.participants()) {
            var hud = M5GameTestSupport.hud(connection);
            if (!hud.m9Overlays().equals(List.of(key)) || !hud.overlays().isEmpty())
                throw new GameTestException("M9_CLICK_PROMPT_WRONG（" + label + "）：參與者 " + connection.player().getName().getString() + " 恰收到一則 " + key
                        + "、沒有艙體字句：m9=" + hud.m9Overlays() + " 其他=" + hud.overlays());
        }
        if (!participant) {
            var hud = M5GameTestSupport.hud(clicker);
            if (!hud.m9Overlays().equals(List.of(key)) || !hud.overlays().isEmpty())
                throw new GameTestException("M9_CLICK_PROMPT_WRONG（" + label + "）：艙外按 Controller 的人恰收到一則 " + key + "（onUse 送）、沒有「" + READY_TEXT + "」：m9="
                        + hud.m9Overlays() + " 其他=" + hud.overlays());
        }
        w.requireReady(label + "（經 Controller 關門）");
    }

    /** 從 {@code tick} 起每個 test tick 判斷 {@code condition}，成立時執行 {@code then}；{@code limit} 個 tick 內不成立以 {@code marker} 失敗。 */
    static void until(Watch w, long tick, int limit, String marker, BooleanSupplier condition, Runnable then) {
        w.at(tick, () -> {
            if (condition.getAsBoolean()) then.run();
            else if (limit <= 0) throw new GameTestException(marker);
            else until(w, tick + 1, limit - 1, marker, condition, then);
        });
    }

    /**
     * default（原艙）案的 callback 包裝：失敗時先釋放本案的 hook（fault、開關），這座艙還有本艙的 session 時走 {@code NativeEntry} 的正式失敗收尾（收尾之後才丟原錯），
     * 沒有時關掉 fixture、丟出原錯。
     */
    static Function<Runnable, Runnable> defaultStep(TestContext c, M2CorridorGameTests.NativeEntry fixture, M2CorridorGameTests.TestHooks hooks) {
        return body -> () -> {
            try { body.run(); }
            catch (RuntimeException | Error failure) {
                hooks.releaseAfter(failure);
                boolean session;
                try { session = fixture.record() != null; }
                catch (RuntimeException lookup) { failure.addSuppressed(lookup); session = false; }
                if (session && failure instanceof RuntimeException runtime) M2CorridorGameTests.NativeEntry.failAfterCallbackCleanup(c, (int) c.getTick(), runtime);
                try { fixture.close(); }
                catch (RuntimeException close) { failure.addSuppressed(close); }
                throw failure;
            }
        };
    }

    /** 平台略過：這些案例的出發與原生 checkpoint 只在 Windows 驗（plan [P-2]；Linux spec 5.4 維持原樣），其他平台略過。 */
    static void platformSkip(TestContext c, String name) {
        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：{} 的出發與原生 checkpoint 只在 Windows 驗", name);
        c.complete();
    }
}
