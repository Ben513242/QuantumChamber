package dev.quantumchamber.candidate;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import dev.quantumchamber.collapse.CollapseLogCapture;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.DoorKey.DoorWallSide;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 1.4.0 W2（spec W2 第 1、2、4、5 點）：宇宙的全服上限。達到上限時不再出現新宇宙的候選門；沒有上限時和 1.3.3 逐筆相同
 * （固定樣本由 {@code CandidateResolverTest} 核對）。兩種走廊各自的提交在 {@code CandidateLedgerServiceTest} 與 {@code M7ExploreCandidateTest}。
 */
class UniverseLimitTest {
    private static final SourceFamilyRef HOME = new SourceFamilyRef.Vanilla(World.OVERWORLD, DimensionRole.OVERWORLD);

    @TempDir Path root;

    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    /** 達到上限而且有可去的宇宙：沒有新宇宙門；原本就是「留在這裡」與「已存在」的門不變，改成已存在的門平均抽。 */
    @Test void fullTurnsOnlyNewDoorsIntoEvenlyDrawnExistingOnes() throws Exception {
        var entropy = entropy(); var policy = policy(entropy, 3);
        var pool = java.util.stream.LongStream.rangeClosed(1, 4).mapToObj(i -> CandidateResolverTest.record(UniverseId.of(new UUID(9, i)), i - 1, true)).toList();
        var resolver = new CandidateResolver(entropy, CandidateResolverTest.builtinRegistry(), () -> { throw new AssertionError("達到上限之後不取設定 lease"); });
        var derivation = new CandidateDerivation(entropy); var drawn = new HashMap<UniverseId, Integer>(); int converted = 0;
        for (long station = 0; station < 4000; station++) {
            var key = key(station); int bucket = derivation.bucket(key, 2);
            var full = resolver.resolve(key, policy, pool, UniverseLimitTest::noSource, true);
            if (bucket < 25) { assertEquals(resolver.resolve(key, policy, pool, UniverseLimitTest::noSource), full, "原本不是新宇宙的門不變"); continue; }
            converted++;
            drawn.merge(assertInstanceOf(QuantumCandidate.Existing.class, full, () -> "新宇宙的門要改成已存在的宇宙：" + key).universeId(), 1, Integer::sum);
        }
        assertTrue(converted > 2700, "前提：大約 75% 是新宇宙的門，實際 " + converted);
        assertEquals(4, drawn.size(), "每個可去的宇宙都抽得到");
        int even = converted / 4;
        drawn.forEach((id, count) -> assertTrue(Math.abs(count - even) < even / 5, () -> "平均抽：" + drawn));
    }

    /** 達到上限而且沒有可去的宇宙：每一扇都是「留在這裡」。M4 的舊 policy 相同。 */
    @Test void fullWithNowhereToGoStaysHere() throws Exception {
        var entropy = entropy();
        var resolver = new CandidateResolver(entropy);
        for (var policy : List.of(policy(entropy, -1), CandidateResolverTest.policy(entropy.entropyFingerprint(), -1, HOME))) {
            for (long station = 0; station < 400; station++) {
                assertInstanceOf(QuantumCandidate.Source.class, resolver.resolve(key(station), policy, List.of(), UniverseLimitTest::noSource, true));
            }
        }
    }

    /** 候選識別只由門推導：同一扇門改成已存在或留在這裡，識別都相同。 */
    @Test void candidateIdentityDoesNotDependOnTheLimit() throws Exception {
        var entropy = entropy(); var policy = CandidateResolverTest.policy(entropy.entropyFingerprint(), 0, HOME);
        var pool = List.of(CandidateResolverTest.record(UniverseId.of(new UUID(9, 1)), 0, true)); var resolver = new CandidateResolver(entropy);
        for (long station = 0; station < 200; station++) {
            var open = resolver.resolve(key(station), policy, pool).candidateId();
            assertEquals(open, resolver.resolve(key(station), policy, pool, UniverseLimitTest::noSource, true).candidateId());
            assertEquals(open, resolver.resolve(key(station), policy, List.of(), UniverseLimitTest::noSource, true).candidateId());
        }
    }

    /** 0 是不限制，而且完全不讀目錄；其他值到了那個數目（或調低之後已超過）才算達到。 */
    @Test void zeroNeverReadsAndOthersCompareWithTheCount() {
        assertFalse(UniverseLimit.reached(0, () -> { throw new AssertionError("上限 0 不讀目錄"); }));
        assertFalse(UniverseLimit.reached(1, () -> 0));
        assertTrue(UniverseLimit.reached(1, () -> 1));
        assertFalse(UniverseLimit.reached(3, () -> 2));
        assertTrue(UniverseLimit.reached(3, () -> 3));
        assertTrue(UniverseLimit.reached(3, () -> 7), "調低上限不刪宇宙，只是不再增加");
    }

    /** 計入的是開服會載入的宇宙；建立失敗而停用的不算。 */
    @Test void onlyUniversesLoadedAtStartupCount() {
        var catalog = new UniverseRegistryState();
        assertEquals(0, UniverseLimit.loadedAtStartup(catalog.records().values()));
        for (int i = 0; i < 3; i++) catalog.allocateOverworld(new UUID(9, i + 1), i);
        int enabled = (int) catalog.records().values().stream().filter(record -> record.desiredAvailability() == DesiredAvailability.EAGER_ENABLED).count();
        assertEquals(3, enabled, "前提：舊格式的配置一開始就是啟用");
        assertEquals(3, UniverseLimit.loadedAtStartup(catalog.records().values()));
        catalog.changeAvailability(UniverseId.of(new UUID(9, 2)), DesiredAvailability.DISABLED);
        assertEquals(2, UniverseLimit.loadedAtStartup(catalog.records().values()));
    }

    /** 讀不到目錄：當作已達到上限（門照常出現、不放出之後建立不了的新宇宙），不丟例外；同一段失敗只記一則 WARN。 */
    @Test void unreadableCatalogCountsAsFullAndWarnsOnce() {
        try (var logs = new CollapseLogCapture()) {
            var owner = new Object();
            for (int i = 0; i < 5; i++) assertTrue(UniverseLimit.reachedOrUnreadable(owner, 3, () -> { throw new IllegalStateException("受控的目錄損壞"); }));
            assertEquals(1, warns(logs), () -> "同一段失敗只記一則：" + logs.messages(Level.WARN));
            assertFalse(UniverseLimit.reachedOrUnreadable(owner, 3, () -> 1), "讀得到之後照常判斷");
            assertTrue(UniverseLimit.reachedOrUnreadable(owner, 3, () -> { throw new IllegalStateException("受控的目錄損壞"); }));
            assertEquals(2, warns(logs), "恢復之後再失敗，再記一則");
            assertFalse(UniverseLimit.reachedOrUnreadable(owner, 0, () -> { throw new AssertionError("上限 0 不讀目錄"); }));
        }
    }

    /** 遊戲規則：整數、預設 0（不限制）；設定值隨 level.dat 的規則存讀。 */
    @Test void gameRuleDefaultsToUnlimitedAndRoundTrips() {
        assertEquals("quantumchamberMaxUniverses", UniverseLimit.RULE.getName());
        var rules = new GameRules();
        assertEquals(0, rules.getInt(UniverseLimit.RULE));
        rules.get(UniverseLimit.RULE).set(12, null);
        var saved = rules.toNbt();
        assertEquals("12", saved.getString("quantumchamberMaxUniverses"));
        assertEquals(12, new GameRules(new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, saved)).getInt(UniverseLimit.RULE));
    }

    /** 達到上限又沒有別的宇宙可去的提示（使用者 2026-12-23 裁示的字句）。 */
    @Test void nowhereNoticeInBothLanguages() throws Exception {
        for (var text : List.of(List.of("zh_tw", "平行宇宙已達上限，目前沒有別的宇宙可去。"), List.of("en_us", "The parallel universe limit has been reached, and there is no other universe to visit right now."))) {
            try (var stream = UniverseLimitTest.class.getResourceAsStream("/assets/quantumchamber/lang/" + text.get(0) + ".json");
                    var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                assertEquals(text.get(1), JsonParser.parseReader(reader).getAsJsonObject().get("message.quantumchamber.universe_limit_nowhere").getAsString());
            }
        }
    }

    /** 建立世界的「遊戲規則」畫面用這兩個 key 顯示名稱與說明；key 由原版的規則推得。 */
    @Test void gameRuleHasNameAndDescriptionInBothLanguages() throws Exception {
        var name = UniverseLimit.RULE.getTranslationKey();
        for (var language : List.of("zh_tw", "en_us")) {
            try (var stream = UniverseLimitTest.class.getResourceAsStream("/assets/quantumchamber/lang/" + language + ".json");
                    var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                var lang = JsonParser.parseReader(reader).getAsJsonObject();
                for (var key : List.of(name, name + ".description")) {
                    assertTrue(lang.has(key), () -> language + " 缺 " + key);
                    assertFalse(lang.get(key).getAsString().isBlank(), () -> language + " 空字串：" + key);
                }
            }
        }
    }

    private static long warns(CollapseLogCapture logs) { return logs.messages(Level.WARN).stream().filter(message -> message.contains("宇宙數目")).count(); }
    private static SourceGenerationSnapshot noSource() { throw new AssertionError("達到上限之後不取來源設定"); }
    private CandidateEntropyState entropy() throws Exception { return CandidateEntropyStateTest.fixedState(root, CandidateDerivationTest.SECRET); }
    private static CandidatePolicySnapshot policy(CandidateEntropyState entropy, long watermark) {
        return new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, watermark, 4096, entropy.entropyFingerprint(), HOME, 0);
    }
    private static DoorKey key(long station) { return new DoorKey(CandidateDerivationTest.SESSION, station, DoorWallSide.NEGATIVE_LATERAL); }
}
