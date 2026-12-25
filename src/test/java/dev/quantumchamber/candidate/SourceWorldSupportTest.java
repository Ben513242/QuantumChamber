package dev.quantumchamber.candidate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.universe.OverworldPreset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 1.8.0 S2：從原艙出發前，什麼情況要因為地形不支援而擋下。防的風險：支援的世界被誤擋，或不支援的世界仍讓整隊進走廊再被送回。 */
class SourceWorldSupportTest {
    @Test void blocksOnlyWhenTheSourceIsUnrecognizedAndNewUniversesAreStillPossible() {
        assertTrue(SourceWorldSupport.blocksDeparture(() -> false, Optional::empty), "認不出來、還沒達到上限：擋下");
        for (var preset : OverworldPreset.values())
            assertFalse(SourceWorldSupport.blocksDeparture(() -> false, () -> Optional.of(preset)), "認得出來的地形照常出發：" + preset);
    }

    @Test void neverBlocksWhenUniversesAreFull() {
        assertFalse(SourceWorldSupport.blocksDeparture(() -> true, Optional::empty), "已達上限：門只通往去過的宇宙，旅程走得完");
        assertFalse(SourceWorldSupport.blocksDeparture(() -> true, () -> { throw new AssertionError("已達上限時不必辨認來源"); }));
    }

    /** {@code /reload} 期間取不到設定：不說「地形不支援」，讓後面的步驟照舊回報旅行資料讀不到；狀態報告也不會因此整份失敗。 */
    @Test void doesNotJudgeWhileSettingsAreUnavailable() {
        assertFalse(SourceWorldSupport.blocksDeparture(() -> false, () -> { throw new IllegalStateException("CONTEXT_UNAVAILABLE"); }));
    }
}
