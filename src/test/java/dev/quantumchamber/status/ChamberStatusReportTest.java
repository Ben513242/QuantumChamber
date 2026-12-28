package dev.quantumchamber.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.StartRejection;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Blocker;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.ChamberStatusSnapshot.Kind;
import dev.quantumchamber.status.ChamberStatusSnapshot.Lamp;
import dev.quantumchamber.status.ChamberStatusSnapshot.LastPower;
import dev.quantumchamber.status.ChamberStatusSnapshot.Place;
import dev.quantumchamber.status.ChamberStatusSnapshot.Root;
import dev.quantumchamber.status.ChamberStatusSnapshot.Structure;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.text.PlainTextContent;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.junit.jupiter.api.Test;

/**
 * G1 C1（spec 9.1 V01、V02）：組報告是純函式，這裡只看輸出的 key 與參數，不比對中文。
 * 「key」一律去掉 {@code message.quantumchamber.status.} 前綴；字面字串（宇宙代號）寫成 {@code 'U03}，數字寫成數字字串。
 */
class ChamberStatusReportTest {
    private static final String PREFIX = "message.quantumchamber.status.";

    // ---------- V01：原艙 ----------

    @Test
    void v01_origin_canDepart_noOccupants_listsEnterStep() {
        var lines = compose(origin().occupants(0));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.can"), heads(lines));
        assertEquals(List.of("size.standard", "place.home_world"), argTokens(lines.get(1)));
        assertEquals(List.of("powered.yes", "enabled.yes", "structure.complete"), argTokens(lines.get(2)));
        assertEquals(List.of("lamp.idle", "3"), argTokens(lines.get(3)));
        assertEquals(List.of("step.enter"), argTokens(lines.get(4)));
    }

    @Test
    void v01_origin_canDepart_someWithoutEffect_andDoorOpen_listsCountAndCloseStep() {
        var lines = compose(origin().occupants(3).withoutEffect(2).doorOpen(true));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.can"), heads(lines));
        assertEquals(List.of("step.effect", "2", "separator.reason", "step.close"), argTokens(lines.get(4)));
    }

    /** 1.8.1 S1：人太多時關了門也會被拒，不能只說差關門；剛好 25 人不算多。 */
    @Test
    void v01_tooManyPeople_listsHowManyMustLeave() {
        assertEquals(List.of("step.crew", "2", "separator.reason", "step.close"), argTokens(last(compose(origin().occupants(27).doorOpen(true)))));
        assertEquals(List.of("step.close"), argTokens(last(compose(origin().occupants(25).doorOpen(true)))));
    }

    @Test
    void v01_origin_canDepart_onlyDoorOpen_listsCloseStep() {
        var lines = compose(origin().occupants(2).doorOpen(true));
        assertEquals(List.of("step.close"), argTokens(last(lines)));
    }

    @Test
    void v01_origin_allConditionsMet_departsWithinAboutOneSecond() {
        var lines = compose(origin().occupants(2).withoutEffect(0).doorOpen(false));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.soon"), heads(lines));
    }

    @Test
    void v01_origin_advancedSize_usesAdvancedSizeKey() {
        var lines = compose(origin().size(ChamberTier.ADVANCED));
        assertEquals(List.of("size.advanced", "place.home_world"), argTokens(lines.get(1)));
    }

    @Test
    void v01_origin_unpowered_blockedWithUnpoweredAdvice() {
        var lines = compose(origin().powered(false).lamp(Lamp.OFF, 0).blockers(Blocker.UNPOWERED));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.blocked", "next"), heads(lines));
        assertEquals(List.of("powered.no", "enabled.yes", "structure.complete"), argTokens(lines.get(2)));
        assertEquals(List.of("lamp.off", "0"), argTokens(lines.get(3)));
        assertEquals(List.of("reason.unpowered"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.unpowered"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_disabled_blockedWithDisabledAdvice() {
        var lines = compose(origin().enabled(false).lamp(Lamp.OFF, 0).blockers(Blocker.DISABLED));
        assertEquals(List.of("powered.yes", "enabled.no", "structure.complete"), argTokens(lines.get(2)));
        assertEquals(List.of("reason.disabled"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.disabled"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_structureIncomplete_shell_usesStructureAdvice() {
        var lines = compose(origin().incomplete(Fault.SHELL).blockers(Blocker.STRUCTURE));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.blocked", "next"), heads(lines));
        assertEquals(List.of("powered.yes", "enabled.yes", "structure.incomplete", "fault.shell"), argTokens(lines.get(2)));
        assertEquals(List.of("reason.structure", "fault.shell"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.structure"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_structureIncomplete_bulkhead_usesStructureAdvice() {
        var lines = compose(origin().incomplete(Fault.BULKHEAD).blockers(Blocker.STRUCTURE));
        assertEquals(List.of("reason.structure", "fault.bulkhead"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.structure"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_structureIncomplete_mixedDoors_usesAdminAdviceNotStructure() {
        var lines = compose(origin().incomplete(Fault.MIXED).blockers(Blocker.STRUCTURE));
        assertEquals(List.of("reason.structure", "fault.mixed"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.mixed"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_notRegistered_usesUnregisteredLineAndPowerWithoutEnabled() {
        var lines = compose(origin().kind(Kind.ORIGIN_UNREGISTERED).noSize().noEnabled().powered(false).lamp(Lamp.OFF, 0)
                .blockers(Blocker.UNPOWERED));
        assertEquals(List.of("title", "this.origin_unregistered", "power.other", "lamp", "depart.blocked", "next"), heads(lines));
        assertEquals(List.of("place.home_world"), argTokens(lines.get(1)));
        assertEquals(List.of("powered.no", "structure.complete"), argTokens(lines.get(2)));
    }

    @Test
    void v01_origin_overlap_usesOverlapReasonAndAdvice() {
        var lines = compose(origin().kind(Kind.ORIGIN_UNREGISTERED).noSize().noEnabled().blockers(Blocker.OVERLAP));
        assertEquals(List.of("reason.overlap"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.overlap"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_identityMismatch_hasNoSizeAndNoEnabled_andAsksAdmin() {
        var lines = compose(origin().noSize().noEnabled().blockers(Blocker.IDENTITY));
        assertEquals(List.of("title", "this.origin_unsized", "power.other", "lamp", "depart.blocked", "next"), heads(lines),
                "讀碼勘誤 14：身分不符沒有可用的大小");
        assertEquals(List.of("place.home_world"), argTokens(lines.get(1)));
        assertEquals(List.of("powered.yes", "structure.complete"), argTokens(lines.get(2)));
        assertEquals(List.of("reason.identity"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.admin"), argTokens(lines.get(5)));
    }

    @Test
    void v01_origin_registryUnreadable_asksAdmin() {
        var lines = compose(origin().blockers(Blocker.REGISTRY));
        assertEquals(List.of("reason.registry"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.admin"), argTokens(lines.get(5)));
    }

    /** 1.8.0 S2：地形不支援時，其他條件都齊也要說不行；艙體就緒（喝了藥、關了門，出發被拒）時也一樣，不能寫「條件都齊」。 */
    @Test
    void v01_origin_worldUnsupported_isBlockedEvenWhenTheChamberIsReady() {
        for (var snap : List.of(origin(), origin().ready(true).lamp(Lamp.READY, 7), origin().ready(true).lamp(Lamp.READY, 7).rejection(StartRejection.WORLD_UNSUPPORTED))) {
            var lines = compose(snap.blockers(Blocker.WORLD_UNSUPPORTED));
            assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.blocked", "next"), heads(lines));
            assertEquals(List.of("reason.world_unsupported"), argTokens(lines.get(4)));
            assertEquals(List.of("advice.world_unsupported"), argTokens(lines.get(5)));
        }
    }

    /** 1.8.0 S2：還沒蓋好的艙也先說地形不支援，玩家才不會補完結構、接好電才發現出發不了。 */
    @Test
    void v02_worldUnsupported_isListedBeforeWhatThePlayerCouldFix() {
        var lines = compose(origin().incomplete(Fault.SHELL).powered(false).enabled(false)
                .blockers(Blocker.STRUCTURE, Blocker.UNPOWERED, Blocker.DISABLED, Blocker.WORLD_UNSUPPORTED));
        assertEquals(List.of("reason.world_unsupported", "separator.reason", "reason.structure", "fault.shell", "separator.reason", "reason.unpowered"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.world_unsupported"), argTokens(lines.get(5)));
    }

    /** 1.8.1 S2：地獄與終界的艙不能出發；艙體就緒時也不能寫「條件都齊」。 */
    @Test
    void v01_origin_inNetherOrEnd_isBlockedEvenWhenTheChamberIsReady() {
        for (var place : List.of(Place.NETHER, Place.END)) {
            for (var snap : List.of(origin(), origin().ready(true).lamp(Lamp.READY, 7), origin().ready(true).lamp(Lamp.READY, 7).rejection(StartRejection.DIMENSION_UNSUPPORTED))) {
                var lines = compose(snap.place(place).blockers(Blocker.DIMENSION));
                assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.blocked", "next"), heads(lines), place.name());
                assertEquals(List.of("size.standard", place == Place.NETHER ? "place.nether" : "place.end"), argTokens(lines.get(1)));
                assertEquals(List.of("reason.dimension"), argTokens(lines.get(4)));
                assertEquals(List.of("advice.dimension"), argTokens(lines.get(5)));
            }
        }
    }

    /** 1.8.1 S2：還沒登記、還沒接電的艙也先說維度不對，玩家才不會蓋完才發現出發不了。 */
    @Test
    void v02_wrongDimension_isListedBeforeWhatThePlayerCouldFix() {
        var lines = compose(origin().kind(Kind.ORIGIN_UNREGISTERED).noSize().noEnabled().place(Place.NETHER).powered(false).blockers(Blocker.UNPOWERED, Blocker.DIMENSION));
        assertEquals(List.of("reason.dimension", "separator.reason", "reason.unpowered"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.dimension"), argTokens(lines.get(5)));
    }

    // ---------- V01：投影艙 ----------

    @Test
    void v01_projection_normal_showsSizeAndUniverseCodeAndRootLine() {
        var lines = compose(projection());
        assertEquals(List.of("title", "this.projection", "power.other", "lamp", "root.ready", "depart.soon"), heads(lines));
        assertEquals(List.of("size.standard", "'U03"), argTokens(lines.get(1)));
        assertEquals(List.of("powered.yes", "structure.complete"), argTokens(lines.get(2)));
    }

    @Test
    void v01_projection_universeCodeUnreadable_fallsBackToGenericPlace() {
        var lines = compose(projection().noUniverseCode());
        assertEquals(List.of("size.standard", "place.universe"), argTokens(lines.get(1)));
    }

    @Test
    void v01_projection_noSize_usesUnsizedLine() {
        var withCode = compose(projection().noSize());
        assertEquals("this.projection_unsized", head(withCode.get(1)), "讀碼勘誤 14：同一位置有兩筆投影紀錄、讀不到等級");
        assertEquals(List.of("'U03"), argTokens(withCode.get(1)));
        var withoutCode = compose(projection().noSize().noUniverseCode());
        assertEquals(List.of("place.universe"), argTokens(withoutCode.get(1)));
    }

    @Test
    void v01_projection_advanced_usesAdvancedSize() {
        assertEquals(List.of("size.advanced", "'U03"), argTokens(compose(projection().size(ChamberTier.ADVANCED)).get(1)));
    }

    @Test
    void v01_projection_rootCheckedResults_eachHasItsOwnRootLine() {
        var expected = new java.util.EnumMap<RootStatus, String>(RootStatus.class);
        expected.put(RootStatus.READY, "root.ready");
        expected.put(RootStatus.LOW, "root.low");
        expected.put(RootStatus.DISABLED, "root.disabled");
        expected.put(RootStatus.INVALID_STRUCTURE, "root.invalid");
        expected.put(RootStatus.DESTROYED, "root.destroyed");
        expected.put(RootStatus.IDENTITY_MISMATCH, "root.identity");
        expected.put(RootStatus.UNKNOWN, "root.unknown");
        assertEquals(RootStatus.values().length, expected.size(), "RootStatus 有新值時這裡要補");
        for (var status : RootStatus.values()) {
            var lines = compose(projection().root(new Root.Checked(status)));
            assertEquals(expected.get(status), head(lines.get(4)), "checkRoot 結果 " + status);
            assertTrue(argTokens(lines.get(4)).isEmpty(), status.name());
        }
    }

    @Test
    void v01_projection_rootNotLoaded_showsLastRecordForEachPower_andNote() {
        var powerKeys = List.of(LastPower.POWERED, LastPower.OFF, LastPower.RETURNING, LastPower.UNKNOWN);
        var powerExpected = List.of("last.powered", "last.off", "last.returning", "last.unknown");
        for (int i = 0; i < powerKeys.size(); i++) {
            for (var enabled : List.of(true, false)) {
                var lines = compose(projection().occupants(2).doorOpen(true).root(new Root.Unloaded(powerKeys.get(i), enabled)));
                assertEquals("root.unloaded", head(lines.get(4)));
                assertEquals(List.of(powerExpected.get(i), enabled ? "last.enabled" : "last.disabled"), argTokens(lines.get(4)));
                assertEquals(List.of("title", "this.projection", "power.other", "lamp", "root.unloaded", "depart.can", "note.root_check"),
                        heads(lines), "原艙沒載入：註記在最後");
            }
        }
    }

    @Test
    void v01_projection_rootNotLoaded_andEverythingElseReady_saysCheckRootFirst_withoutExtraNote() {
        var lines = compose(projection().root(new Root.Unloaded(LastPower.POWERED, true)));
        assertEquals(List.of("title", "this.projection", "power.other", "lamp", "root.unloaded", "depart.soon_root"), heads(lines),
                "丙的 soon_root 已經寫了檢查原艙，不另加註記");
    }

    @Test
    void v01_projection_rootNotLoaded_andBlocked_stillAddsNote() {
        var lines = compose(projection().powered(false).blockers(Blocker.UNPOWERED).root(new Root.Unloaded(LastPower.OFF, true)));
        assertEquals(List.of("title", "this.projection", "power.other", "lamp", "root.unloaded", "depart.blocked", "next", "note.root_check"),
                heads(lines));
    }

    /** 使用者 2026-12-18 裁示：「出發」行是旅程中、通道開著、已封存、另一端忙碌時，原艙沒載入也不加註記（同一個快照只換 activity 為 NONE 時有註記，見上兩案）。 */
    @Test
    void v01_projection_rootNotLoaded_wholeLineActivity_hasNoNote() {
        var expected = List.of(
                new Object[] {Activity.TRIP, "depart.trip"},
                new Object[] {Activity.WAITING, "depart.waiting"},
                new Object[] {Activity.OTHER_END_BUSY, "depart.busy"},
                new Object[] {Activity.PASSAGE, "depart.passage"},
                new Object[] {Activity.SEALED, "depart.sealed"});
        for (var row : expected) {
            var lines = compose(projection().occupants(2).doorOpen(true).root(new Root.Unloaded(LastPower.POWERED, true)).activity((Activity) row[0]));
            assertEquals(List.of("title", "this.projection", "power.other", "lamp", "root.unloaded", (String) row[1]), heads(lines), row[0].toString());
        }
    }

    @Test
    void v01_projection_rootUnknown_andNoRootAtAll() {
        assertEquals("root.unknown", head(compose(projection().root(new Root.Unknown())).get(4)));
        var none = compose(projection().noRoot());
        assertEquals(List.of("title", "this.projection", "power.other", "lamp", "depart.soon"), heads(none), "沒有 root 就沒有原艙那一行");
    }

    @Test
    void v01_projection_deadChamber_saysOriginRemovedAndAdvisesRebuild() {
        var lines = compose(projection().lamp(Lamp.DEAD, 0).root(new Root.Checked(RootStatus.DESTROYED)).blockers(Blocker.DEAD));
        assertEquals(List.of("title", "this.projection", "power.other", "lamp", "root.destroyed", "depart.blocked", "next"), heads(lines));
        assertEquals(List.of("lamp.dead", "0"), argTokens(lines.get(3)));
        assertEquals(List.of("reason.dead"), argTokens(lines.get(5)));
        assertEquals(List.of("advice.dead"), argTokens(lines.get(6)));
    }

    @Test
    void v01_projection_identityUnverified_asksAdmin() {
        var lines = compose(projection().root(new Root.Unknown()).blockers(Blocker.ENTRY_UNVERIFIED));
        assertEquals(List.of("root.unknown"), List.of(head(lines.get(4))));
        assertEquals(List.of("reason.entry_unverified"), argTokens(lines.get(5)));
        assertEquals(List.of("advice.admin"), argTokens(lines.get(6)));
    }

    @Test
    void v01_projection_rootBlockers_eachHasItsReasonAndAdvice() {
        var reasons = List.of(Blocker.ROOT_UNPOWERED, Blocker.ROOT_DISABLED, Blocker.ROOT_INVALID, Blocker.ROOT_IDENTITY);
        var reasonKeys = List.of("reason.root_unpowered", "reason.root_disabled", "reason.root_invalid", "reason.root_identity");
        var adviceKeys = List.of("advice.root_unpowered", "advice.root_disabled", "advice.root_invalid", "advice.admin");
        for (int i = 0; i < reasons.size(); i++) {
            var lines = compose(projection().blockers(reasons.get(i)));
            assertEquals(List.of(reasonKeys.get(i)), argTokens(lines.get(lines.size() - 2)), reasons.get(i).name());
            assertEquals(List.of(adviceKeys.get(i)), argTokens(last(lines)), reasons.get(i).name());
        }
    }

    @Test
    void v01_projection_structureIncomplete_alwaysAsksAdmin_evenWithMixedDoors() {
        for (var faults : List.of(Set.of(Fault.SHELL), Set.of(Fault.BULKHEAD), Set.of(Fault.MIXED), Set.of(Fault.SHELL, Fault.MIXED))) {
            var lines = compose(projection().incomplete(faults.toArray(Fault[]::new)).blockers(Blocker.STRUCTURE));
            assertEquals(List.of("advice.projection_structure"), argTokens(last(lines)), faults.toString());
        }
    }

    // ---------- V01：整行取代 ----------

    @Test
    void v01_wholeLine_tripOtherEndBusyPassageSealed_replaceDepartureLine_withoutNext() {
        var expected = List.of(
                new Object[] {Activity.TRIP, "depart.trip"},
                new Object[] {Activity.WAITING, "depart.waiting"},
                new Object[] {Activity.OTHER_END_BUSY, "depart.busy"},
                new Object[] {Activity.PASSAGE, "depart.passage"},
                new Object[] {Activity.SEALED, "depart.sealed"});
        for (var row : expected) {
            var lines = compose(origin().activity((Activity) row[0]));
            assertEquals(List.of("title", "this.origin", "power.origin", "lamp", (String) row[1]), heads(lines), row[0].toString());
            assertTrue(argTokens(last(lines)).isEmpty());
        }
    }

    @Test
    void v01_ready_withoutRejection_saysDeparting() {
        var lines = compose(origin().ready(true).lamp(Lamp.READY, 7));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.ready"), heads(lines));
        assertEquals(List.of("lamp.ready", "7"), argTokens(lines.get(3)));
    }

    @Test
    void v01_ready_withRejection_showsLatestNoticeKeyAsNestedText() {
        var lines = compose(origin().ready(true).lamp(Lamp.READY, 7).rejection(StartRejection.ROOT_UNPOWERED));
        assertEquals("depart.ready_notice", head(last(lines)));
        var arg = (Text) content(last(lines)).getArgs()[0];
        assertEquals(StartRejection.ROOT_UNPOWERED.key(), content(arg).getKey(), "參數是被拒類別本身的 translatable key，不是 status 前綴");
    }

    // ---------- V01：其他 ----------

    @Test
    void v01_manualDoorCycle_threeKinds_haveOwnReasonAndAdvice() {
        var plain = compose(origin().blockers(Blocker.REARM));
        assertEquals(List.of("reason.rearm"), argTokens(plain.get(4)));
        assertEquals(List.of("advice.rearm"), argTokens(plain.get(5)));
        var projectionRetry = compose(projection().blockers(Blocker.ENTRY_RETRY));
        assertEquals(List.of("reason.entry_retry"), argTokens(projectionRetry.get(5)));
        assertEquals(List.of("advice.entry_retry"), argTokens(projectionRetry.get(6)));
        var originRetry = compose(origin().blockers(Blocker.ORIGIN_RETRY));
        assertEquals(List.of("reason.origin_retry"), argTokens(originRetry.get(4)));
        assertEquals(List.of("advice.origin_retry"), argTokens(originRetry.get(5)));
    }

    @Test
    void v01_doorTransactionFault_hasReasonAndAdvice() {
        var lines = compose(origin().blockers(Blocker.DOOR_FAULT));
        assertEquals(List.of("reason.door_fault"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.door_fault"), argTokens(lines.get(5)));
    }

    @Test
    void v01_structureUnknown_departureCannotBeDetermined_withoutNext() {
        var lines = compose(origin().structure(Structure.UNKNOWN).blockers(Blocker.UNPOWERED).occupants(0));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.unknown"), heads(lines));
        assertEquals(List.of("powered.yes", "enabled.yes", "structure.unknown"), argTokens(lines.get(2)));
    }

    @Test
    void v01_corridorEntrance_isASingleLine() {
        var lines = compose(origin().kind(Kind.CORRIDOR_ENTRANCE).blockers(Blocker.UNPOWERED).activity(Activity.TRIP));
        assertEquals(List.of("corridor"), heads(lines));
    }

    @Test
    void v01_unrecognized_showsTitleThisPowerLampOnly() {
        var lines = compose(projection().kind(Kind.UNRECOGNIZED).noSize().noUniverseCode().noRoot().blockers(Blocker.ENTRY_UNVERIFIED));
        assertEquals(List.of("title", "this.unrecognized", "power.other", "lamp"), heads(lines));
    }

    @Test
    void v01_rootIsIgnoredOutsideProjection() {
        var lines = compose(origin().root(new Root.Unloaded(LastPower.POWERED, true)));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.soon"), heads(lines), "原艙不顯示原艙行，也沒有「原艙沒載入」註記");
    }

    // ---------- V02：順序與優先 ----------

    @Test
    void v02_fourOrMoreReasons_listsFirstThreeInTableOrder_andAdviceTargetsTheFirst() {
        // 表的順序是 STRUCTURE(5)、UNPOWERED(7)、DISABLED(8)、DOOR_FAULT(10)、REARM(11)；故意用相反順序放進去
        var lines = compose(origin().incomplete(Fault.SHELL).powered(false).enabled(false)
                .blockers(Blocker.REARM, Blocker.DOOR_FAULT, Blocker.DISABLED, Blocker.UNPOWERED, Blocker.STRUCTURE));
        assertEquals(List.of("title", "this.origin", "power.origin", "lamp", "depart.blocked", "next"), heads(lines));
        assertEquals(List.of("reason.structure", "fault.shell", "separator.reason", "reason.unpowered", "separator.reason", "reason.disabled"),
                argTokens(lines.get(4)), "只列前 3 個");
        assertEquals(List.of("advice.structure"), argTokens(lines.get(5)), "下一步對第一個原因");
    }

    @Test
    void v02_exactlyThreeAndTwoReasons_areAllListed() {
        var three = compose(origin().blockers(Blocker.UNPOWERED, Blocker.DISABLED, Blocker.DOOR_FAULT));
        assertEquals(List.of("reason.unpowered", "separator.reason", "reason.disabled", "separator.reason", "reason.door_fault"), argTokens(three.get(4)));
        var two = compose(origin().blockers(Blocker.DISABLED, Blocker.UNPOWERED));
        assertEquals(List.of("reason.unpowered", "separator.reason", "reason.disabled"), argTokens(two.get(4)));
        assertEquals(List.of("advice.unpowered"), argTokens(two.get(5)));
    }

    @Test
    void v02_firstReasonDecidesAdvice_evenWhenLaterReasonsHaveDifferentAdvice() {
        var lines = compose(origin().blockers(Blocker.REGISTRY, Blocker.UNPOWERED));
        assertEquals(List.of("reason.registry", "separator.reason", "reason.unpowered"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.admin"), argTokens(lines.get(5)));
    }

    @Test
    void v02_onlyMissingEnterEffectAndClose_isCanDepartNotBlocked() {
        var lines = compose(origin().occupants(3).withoutEffect(3).doorOpen(true));
        assertEquals("depart.can", head(last(lines)));
        assertEquals(List.of("step.effect", "3", "separator.reason", "step.close"), argTokens(last(lines)));
        assertTrue(heads(lines).stream().noneMatch(k -> k.equals("next") || k.equals("depart.blocked")));
    }

    @Test
    void v02_wholeLineGroup_ignoresReasonsStructureUnknownAndSteps() {
        for (var activity : List.of(Activity.TRIP, Activity.WAITING, Activity.OTHER_END_BUSY, Activity.PASSAGE, Activity.SEALED)) {
            var lines = compose(origin().activity(activity).structure(Structure.UNKNOWN).occupants(0).doorOpen(true)
                    .blockers(Blocker.UNPOWERED, Blocker.DISABLED, Blocker.REARM, Blocker.DOOR_FAULT));
            assertEquals(5, lines.size(), activity.name());
            assertTrue(head(last(lines)).startsWith("depart."), activity.name());
            assertTrue(heads(lines).stream().noneMatch("next"::equals), activity.name());
        }
        var ready = compose(origin().ready(true).blockers(Blocker.UNPOWERED).occupants(0).doorOpen(true));
        assertEquals("depart.ready", head(last(ready)), "就緒也是整行取代");
    }

    @Test
    void v02_activityBeatsReady() {
        assertEquals("depart.trip", head(last(compose(origin().ready(true).activity(Activity.TRIP)))));
    }

    @Test
    void v02_structureUnknown_ignoresReasonsAndSteps() {
        var lines = compose(origin().structure(Structure.UNKNOWN).occupants(0).doorOpen(true)
                .blockers(Blocker.REGISTRY, Blocker.UNPOWERED, Blocker.DISABLED, Blocker.DOOR_FAULT));
        assertEquals("depart.unknown", head(last(lines)));
        assertEquals(5, lines.size(), "沒有下一步");
    }

    @Test
    void v02_mixedDoorsWithShellMissing_adviceIsMixedNotStructure() {
        var lines = compose(origin().incomplete(Fault.SHELL, Fault.MIXED).blockers(Blocker.STRUCTURE));
        assertEquals(List.of("powered.yes", "enabled.yes", "structure.incomplete", "fault.shell", "separator.list", "fault.mixed"), argTokens(lines.get(2)));
        assertEquals(List.of("reason.structure", "fault.shell", "separator.list", "fault.mixed"), argTokens(lines.get(4)));
        assertEquals(List.of("advice.mixed"), argTokens(lines.get(5)), "讀碼勘誤 2b");
    }

    @Test
    void v02_faultsAreListedInDeclarationOrder_whateverTheInsertionOrder() {
        var lines = compose(origin().incomplete(Fault.MIXED, Fault.BULKHEAD, Fault.SHELL).blockers(Blocker.STRUCTURE));
        assertEquals(List.of("reason.structure", "fault.shell", "separator.list", "fault.bulkhead", "separator.list", "fault.mixed"), argTokens(lines.get(4)));
    }

    @Test
    void snapshotRejectsIncompleteStructureWithoutAnyFault() {
        assertThrows(IllegalArgumentException.class, () -> origin().structure(Structure.INCOMPLETE).build(),
                "INCOMPLETE 但 faults 是空集合：讀取端的 bug，要丟例外而不是顯示「不完整（）」");
        // 反向不擋：COMPLETE、UNKNOWN 帶著 faults 仍可建構
        origin().structure(Structure.COMPLETE).faults(Fault.SHELL).build();
        origin().structure(Structure.UNKNOWN).faults(Fault.MIXED).build();
    }

    @Test
    void reportNeverExceedsEightLines() {
        var lines = compose(projection().place(Place.UNIVERSE).root(new Root.Unloaded(LastPower.OFF, false)).powered(false)
                .blockers(Blocker.UNPOWERED));
        assertEquals(8, lines.size());
        for (var kind : Kind.values()) {
            assertTrue(compose(origin().kind(kind)).size() <= 8, kind.name());
        }
    }

    // ---------- 用到的 key 都在兩份 lang 檔 ----------

    @Test
    void everyKeyTheReportCanProduceExistsInBothLanguages_andEveryStatusKeyIsReachable() throws Exception {
        var used = new TreeSet<String>();
        for (var snapshot : sweep()) {
            for (var line : ChamberStatusReport.compose(snapshot.build())) {
                collectKeys(line, used);
            }
        }
        // 1.7.0 S1：「指定的宇宙」那一行不經快照，由 ChosenUniverseLine 接在最後。
        used.add(ChosenUniverseLine.PREFIX + "ready");
        for (var reason : dev.quantumchamber.chosen.ChosenDoor.Reason.values()) used.add(ChosenUniverseLine.PREFIX + ChosenUniverseLine.key(reason));
        var zh = lang("zh_tw");
        var en = lang("en_us");
        for (var key : used) {
            assertTrue(zh.has(key), "zh_tw 缺 compose 用到的 key：" + key);
            assertTrue(en.has(key), "en_us 缺 compose 用到的 key：" + key);
        }
        // 反向：status 前綴的 key（錯誤訊息除外）都要有某種快照產得出來，否則是死 key 或漏了某個分支
        var unreachable = new TreeSet<String>();
        for (var key : zh.keySet()) {
            if (key.startsWith(PREFIX) && !key.startsWith(PREFIX + "error.") && !used.contains(key)) {
                unreachable.add(key);
            }
        }
        assertTrue(unreachable.isEmpty(), "這些 status key 沒有任何快照會產出：" + unreachable);
    }

    /** 逐維度掃：每個列舉值至少出現一次，同一個維度內在原艙、投影艙各做一次。 */
    private static List<Snap> sweep() {
        var out = new ArrayList<Snap>();
        for (var base : List.of(origin(), projection())) {
            for (var kind : Kind.values()) out.add(base.copy().kind(kind));
            for (var place : Place.values()) out.add(base.copy().place(place));
            out.add(base.copy().structure(Structure.COMPLETE));
            out.add(base.copy().structure(Structure.UNKNOWN));
            out.add(base.copy().incomplete(Fault.SHELL));
            for (var lamp : Lamp.values()) out.add(base.copy().lamp(lamp, 0));
            for (var activity : Activity.values()) out.add(base.copy().activity(activity));
            for (var tier : ChamberTier.values()) out.add(base.copy().size(tier));
            out.add(base.copy().noSize());
            out.add(base.copy().noEnabled());
            out.add(base.copy().noUniverseCode());
            out.add(base.copy().powered(false).enabled(false));
            out.add(base.copy().ready(true));
            for (var rejection : StartRejection.values()) out.add(base.copy().ready(true).rejection(rejection));
            for (var status : RootStatus.values()) out.add(base.copy().root(new Root.Checked(status)));
            for (var power : LastPower.values()) {
                out.add(base.copy().root(new Root.Unloaded(power, true)));
                out.add(base.copy().root(new Root.Unloaded(power, false)));
            }
            out.add(base.copy().root(new Root.Unknown()));
            out.add(base.copy().root(new Root.Unloaded(LastPower.POWERED, true)));
            for (var steps : List.of(new int[] {0, 0}, new int[] {2, 0}, new int[] {2, 1}, new int[] {26, 0})) {
                out.add(base.copy().occupants(steps[0]).withoutEffect(steps[1]));
                out.add(base.copy().occupants(steps[0]).withoutEffect(steps[1]).doorOpen(true));
            }
            for (var blocker : Blocker.values()) {
                for (var faults : List.of(Set.of(Fault.SHELL), Set.of(Fault.BULKHEAD), Set.of(Fault.MIXED), Set.of(Fault.SHELL, Fault.MIXED))) {
                    out.add(base.copy().incomplete(faults.toArray(Fault[]::new)).blockers(blocker));
                }
            }
        }
        // 註記要出得來
        out.add(projection().root(new Root.Unloaded(LastPower.OFF, true)).doorOpen(true));
        return out;
    }

    // ---------- 測試用的小工具 ----------

    private static List<Text> compose(Snap snap) {
        return ChamberStatusReport.compose(snap.build());
    }

    private static Snap origin() {
        return new Snap();
    }

    private static Snap projection() {
        return new Snap().kind(Kind.PROJECTION).place(Place.UNIVERSE).universeCode("U03").noEnabled().root(new Root.Checked(RootStatus.READY));
    }

    private static Text last(List<Text> lines) {
        return lines.get(lines.size() - 1);
    }

    private static TranslatableTextContent content(Text text) {
        return assertInstanceOf(TranslatableTextContent.class, text.getContent(), "這一行要是 translatable：" + text);
    }

    private static String shortKey(String key) {
        return key.startsWith(PREFIX) ? key.substring(PREFIX.length()) : key;
    }

    private static String head(Text line) {
        return shortKey(content(line).getKey());
    }

    private static List<String> heads(List<Text> lines) {
        return lines.stream().map(ChamberStatusReportTest::head).toList();
    }

    /** 這一行的參數攤平成 token：key（去前綴）、字面字串（'開頭）、數字；巢狀 Text 與接在後面的 sibling 依序展開。 */
    private static List<String> argTokens(Text line) {
        var out = new ArrayList<String>();
        for (var arg : content(line).getArgs()) {
            addTokens(arg, out);
        }
        return out;
    }

    private static void addTokens(Object value, List<String> out) {
        if (!(value instanceof Text text)) {
            out.add(String.valueOf(value));
            return;
        }
        if (text.getContent() instanceof TranslatableTextContent translatable) {
            out.add(shortKey(translatable.getKey()));
            for (var arg : translatable.getArgs()) {
                addTokens(arg, out);
            }
        } else if (text.getContent() instanceof PlainTextContent plain && !plain.string().isEmpty()) {
            out.add("'" + plain.string());
        }
        for (var sibling : text.getSiblings()) {
            addTokens(sibling, out);
        }
    }

    private static void collectKeys(Text text, Set<String> out) {
        if (text.getContent() instanceof TranslatableTextContent translatable) {
            out.add(translatable.getKey());
            for (var arg : translatable.getArgs()) {
                if (arg instanceof Text nested) {
                    collectKeys(nested, out);
                }
            }
        }
        for (var sibling : text.getSiblings()) {
            collectKeys(sibling, out);
        }
    }

    private static JsonObject lang(String name) throws Exception {
        try (var stream = ChamberStatusReportTest.class.getResourceAsStream("/assets/quantumchamber/lang/" + name + ".json")) {
            assertNotNull(stream, "語言檔不在 classpath：" + name);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /** 預設是「原本世界、7×7×7、有電、已啟用、結構完整、待機、艙內 2 人都有效果、門關著、沒有原因」的原艙，等於 depart.soon。 */
    private static final class Snap {
        private Kind kind = Kind.ORIGIN;
        private Optional<ChamberTier> size = Optional.of(ChamberTier.STANDARD);
        private Place place = Place.HOME_WORLD;
        private Optional<String> universeCode = Optional.empty();
        private boolean powered = true;
        private Optional<Boolean> enabled = Optional.of(true);
        private Structure structure = Structure.COMPLETE;
        private Set<Fault> faults = Set.of();
        private Lamp lamp = Lamp.IDLE;
        private int comparator = 3;
        private Optional<Root> root = Optional.empty();
        private Activity activity = Activity.NONE;
        private boolean ready = false;
        private Optional<StartRejection> rejection = Optional.empty();
        private Set<Blocker> blockers = Set.of();
        private int occupants = 2;
        private int withoutEffect = 0;
        private boolean doorOpen = false;

        Snap copy() {
            var copy = new Snap();
            copy.kind = kind; copy.size = size; copy.place = place; copy.universeCode = universeCode; copy.powered = powered;
            copy.enabled = enabled; copy.structure = structure; copy.faults = faults; copy.lamp = lamp; copy.comparator = comparator;
            copy.root = root; copy.activity = activity; copy.ready = ready; copy.rejection = rejection; copy.blockers = blockers;
            copy.occupants = occupants; copy.withoutEffect = withoutEffect; copy.doorOpen = doorOpen;
            return copy;
        }

        Snap kind(Kind value) { kind = value; return this; }
        Snap size(ChamberTier value) { size = Optional.of(value); return this; }
        Snap noSize() { size = Optional.empty(); return this; }
        Snap place(Place value) { place = value; return this; }
        Snap universeCode(String value) { universeCode = Optional.of(value); return this; }
        Snap noUniverseCode() { universeCode = Optional.empty(); return this; }
        Snap powered(boolean value) { powered = value; return this; }
        Snap enabled(boolean value) { enabled = Optional.of(value); return this; }
        Snap noEnabled() { enabled = Optional.empty(); return this; }
        Snap structure(Structure value) { structure = value; return this; }
        Snap incomplete(Fault... value) {
            structure = Structure.INCOMPLETE;
            faults = new LinkedHashSet<>(List.of(value));
            return this;
        }
        Snap faults(Fault... value) { faults = new LinkedHashSet<>(List.of(value)); return this; }
        Snap lamp(Lamp value, int comparatorValue) { lamp = value; comparator = comparatorValue; return this; }
        Snap root(Root value) { root = Optional.of(value); return this; }
        Snap noRoot() { root = Optional.empty(); return this; }
        Snap activity(Activity value) { activity = value; return this; }
        Snap ready(boolean value) { ready = value; return this; }
        Snap rejection(StartRejection value) { rejection = Optional.of(value); return this; }
        Snap blockers(Blocker... value) { blockers = new LinkedHashSet<>(List.of(value)); return this; }
        Snap occupants(int value) { occupants = value; return this; }
        Snap withoutEffect(int value) { withoutEffect = value; return this; }
        Snap doorOpen(boolean value) { doorOpen = value; return this; }

        ChamberStatusSnapshot build() {
            return new ChamberStatusSnapshot(kind, size, place, universeCode, powered, enabled, structure, faults, lamp, comparator,
                    root, activity, ready, rejection, blockers, occupants, withoutEffect, doorOpen);
        }
    }
}
