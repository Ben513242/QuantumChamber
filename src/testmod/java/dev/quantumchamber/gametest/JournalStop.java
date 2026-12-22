package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.CandidateEntropyState;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.persistence.SessionRecoveryState;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTestException;
import net.minecraft.util.WorldSavePath;

/**
 * 1.4.0 W4：讓旅程紀錄走到「確定要重開伺服器才會恢復」。走的是正式路徑：一次寫出之後讀不回來（留下未確認的寫入），下一次寫出核對磁碟又讀不到。
 * 測試不能真的重開，所以 {@link #close} 直接把 journal 還原成可寫並寫出一次。
 */
final class JournalStop implements AutoCloseable {
    private final MinecraftServer server;
    private final SessionRecoveryState journal;
    private final Object readback;
    private boolean closed;

    private JournalStop(MinecraftServer server) {
        this.server = server;
        journal = SessionRecoveryState.get(server);
        readback = M4CandidateTestAccess.get(journal, "readback");
    }

    static JournalStop stop(MinecraftServer server, M2CorridorGameTests.TestHooks hooks) {
        var stop = new JournalStop(server);
        hooks.add(stop::close);
        stop.requireNewFormat();
        stop.unreadable(2);
        for (int i = 0; i < 2; i++) {
            stop.journal.markDirty();
            try {
                stop.journal.flush(server);
                throw new GameTestException("W4_FIXTURE：讀不回來的寫出應該失敗");
            } catch (GameTestException wrong) { throw wrong; }
            catch (RuntimeException expected) { /* 第一次留下 pending，第二次判定要重開 */ }
        }
        M4CandidateTestAccess.set(stop.journal, "readback", stop.readback);
        if (M4CandidateTestAccess.get(stop.journal, "pending") == null || !Boolean.TRUE.equals(M4CandidateTestAccess.get(stop.journal, "pendingRestartRequired")))
            throw new GameTestException("W4_FIXTURE：旅程紀錄應該已停止寫入");
        return stop;
    }

    /**
     * 只有下一次寫出讀不回來，之後的讀取照常：紀錄現在還正常，那一次寫出之後才留下未確認的寫入，再下一次寫出核對磁碟時確定要重開。
     */
    static JournalStop onNextWrite(MinecraftServer server, M2CorridorGameTests.TestHooks hooks) {
        var stop = new JournalStop(server);
        hooks.add(stop::close);
        stop.requireNewFormat();
        stop.unreadable(1);
        return stop;
    }

    /**
     * 前提：紀錄檔已寫成 schema 5 以上。只有新格式的寫出讀不回來時才留下未確認的寫入；全新的存檔（單獨跑這一批）還沒有任何旅程，會寫舊格式，所以先寫一次新格式的空紀錄。
     * 次序照正式出發：先有候選的兩個檔，才寫新格式；少了檔，出發會因為資料不完整被拒，不是因為紀錄停寫。
     */
    private void requireNewFormat() {
        if (Boolean.TRUE.equals(M4CandidateTestAccess.get(journal, "schemaFiveEvidence"))) return;
        try {
            var root = server.getSavePath(WorldSavePath.ROOT);
            var discovery = UniverseDiscoveryState.loadOrCreate(root);
            CandidateEntropyState.loadOrCreate(root, !discovery.records().isEmpty());
            M4CandidateTestAccess.set(journal, "schemaFiveEvidence", true);
            journal.markDirty();
            journal.flush(server);
        } catch (IOException | RuntimeException failure) { throw new IllegalStateException("W4_FIXTURE：備妥前提失敗：旅程紀錄寫不成新格式", failure); }
    }

    private void unreadable(int times) {
        try {
            var type = Class.forName("dev.quantumchamber.persistence.SessionRecoveryState$JournalReadback");
            int[] left = {times};
            M4CandidateTestAccess.set(journal, "readback", Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
                if (left[0]-- > 0) throw new IOException("W4 GameTest 受控：正式檔讀不回來");
                method.setAccessible(true);
                try { return method.invoke(readback, args); }
                catch (InvocationTargetException failure) { throw failure.getCause(); }
            }));
        } catch (ClassNotFoundException missing) { throw new IllegalStateException(missing); }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        M4CandidateTestAccess.set(journal, "readback", readback);
        M4CandidateTestAccess.set(journal, "pending", null);
        M4CandidateTestAccess.set(journal, "pendingRestartRequired", false);
        journal.markDirty();
        journal.flush(server);
    }
}
