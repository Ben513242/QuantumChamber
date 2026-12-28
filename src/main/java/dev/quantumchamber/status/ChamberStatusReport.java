package dev.quantumchamber.status;

import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Blocker;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.ChamberStatusSnapshot.Kind;
import dev.quantumchamber.status.ChamberStatusSnapshot.Lamp;
import dev.quantumchamber.status.ChamberStatusSnapshot.LastPower;
import dev.quantumchamber.status.ChamberStatusSnapshot.Place;
import dev.quantumchamber.status.ChamberStatusSnapshot.Root;
import dev.quantumchamber.status.ChamberStatusSnapshot.Structure;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

/**
 * G1 spec 4：把 {@link ChamberStatusSnapshot} 組成聊天欄的報告行。純函式，不讀世界、不送訊息；字句全是 {@code message.quantumchamber.status.*} 的 translatable key。
 * <p>行的順序：標題、這座、供電、燈號、原艙（只有投影艙）、出發、下一步（只在「還不行」）、註記（0～1 行）。
 * 認不出的艙只有標題、這座、供電、燈號；走廊入口艙只有一行。
 */
public final class ChamberStatusReport {
    private static final String PREFIX = "message.quantumchamber.status.";
    /** spec 4.3 乙：「還不行」最多列幾個原因。 */
    static final int MAX_REASONS = 3;

    private ChamberStatusReport() {}

    public static List<Text> compose(ChamberStatusSnapshot s) {
        if (s.kind() == Kind.CORRIDOR_ENTRANCE) {
            return List.of(t("corridor"));
        }
        var lines = new ArrayList<Text>();
        lines.add(t("title"));
        lines.add(thisLine(s));
        lines.add(powerLine(s));
        lines.add(lampLine(s));
        if (s.kind() == Kind.UNRECOGNIZED) {
            return List.copyOf(lines);
        }
        if (s.kind() == Kind.PROJECTION) {
            s.root().ifPresent(root -> lines.add(rootLine(root)));
        }
        var departure = departure(s);
        lines.add(departure.line());
        departure.next().ifPresent(lines::add);
        note(s, departure).ifPresent(lines::add);
        return List.copyOf(lines);
    }

    // ---- 這座、供電、燈號 ----

    private static Text thisLine(ChamberStatusSnapshot s) {
        return switch (s.kind()) {
            case ORIGIN -> s.size().isPresent()
                    ? t("this.origin", sizeText(s), placeText(s.place()))
                    : t("this.origin_unsized", placeText(s.place()));
            case ORIGIN_UNREGISTERED -> t("this.origin_unregistered", placeText(s.place()));
            case PROJECTION -> {
                // 讀得到宇宙代號就寫代號，否則寫「平行宇宙」（spec 4.2 第 2 點）
                Text where = s.universeCode().<Text>map(Text::literal).orElseGet(() -> placeText(Place.UNIVERSE));
                yield s.size().isPresent() ? t("this.projection", sizeText(s), where) : t("this.projection_unsized", where);
            }
            case UNRECOGNIZED -> t("this.unrecognized");
            case CORRIDOR_ENTRANCE -> t("corridor");
        };
    }

    private static Text sizeText(ChamberStatusSnapshot s) {
        return switch (s.size().orElseThrow()) {
            case STANDARD -> t("size.standard");
            case ADVANCED -> t("size.advanced");
        };
    }

    private static Text placeText(Place place) {
        return switch (place) {
            case HOME_WORLD -> t("place.home_world");
            case NETHER -> t("place.nether");
            case END -> t("place.end");
            case UNIVERSE -> t("place.universe");
        };
    }

    private static Text powerLine(ChamberStatusSnapshot s) {
        var powered = t(s.powered() ? "powered.yes" : "powered.no");
        var structure = structureText(s);
        // 啟用欄只有已登記、身分相符的原艙才有值（spec 4.2 第 3 點）
        if (s.kind() == Kind.ORIGIN && s.enabled().isPresent()) {
            return t("power.origin", powered, t(s.enabled().get() ? "enabled.yes" : "enabled.no"), structure);
        }
        return t("power.other", powered, structure);
    }

    private static Text structureText(ChamberStatusSnapshot s) {
        return switch (s.structure()) {
            case COMPLETE -> t("structure.complete");
            case INCOMPLETE -> t("structure.incomplete", faultsText(s));
            case UNKNOWN -> t("structure.unknown");
        };
    }

    /** 缺項依宣告順序（外殼、艙門、艙門混用）用頓號接起來。 */
    private static Text faultsText(ChamberStatusSnapshot s) {
        var parts = new ArrayList<Text>();
        for (var fault : s.faults()) {
            parts.add(t(switch (fault) {
                case SHELL -> "fault.shell";
                case BULKHEAD -> "fault.bulkhead";
                case MIXED -> "fault.mixed";
            }));
        }
        return join(parts, "separator.list");
    }

    private static Text lampLine(ChamberStatusSnapshot s) {
        return t("lamp", t(lampKey(s.lamp())), s.comparator());
    }

    private static String lampKey(Lamp lamp) {
        return switch (lamp) {
            case OFF -> "lamp.off";
            case IDLE -> "lamp.idle";
            case READY -> "lamp.ready";
            case TRIP -> "lamp.trip";
            case PASSAGE -> "lamp.passage";
            case DEAD -> "lamp.dead";
        };
    }

    // ---- 原艙行（投影艙） ----

    private static Text rootLine(Root root) {
        return switch (root) {
            case Root.Checked checked -> t(switch (checked.status()) {
                case READY -> "root.ready";
                case LOW -> "root.low";
                case DISABLED -> "root.disabled";
                case INVALID_STRUCTURE -> "root.invalid";
                case DESTROYED -> "root.destroyed";
                case IDENTITY_MISMATCH -> "root.identity";
                case UNKNOWN -> "root.unknown";
            });
            case Root.Unloaded unloaded -> t("root.unloaded",
                    t(lastPowerKey(unloaded.lastPower())),
                    t(unloaded.enabled() ? "last.enabled" : "last.disabled"));
            case Root.Unknown unknown -> t("root.unknown");
        };
    }

    private static String lastPowerKey(LastPower power) {
        return switch (power) {
            case POWERED -> "last.powered";
            case OFF -> "last.off";
            case RETURNING -> "last.returning";
            case UNKNOWN -> "last.unknown";
        };
    }

    // ---- 出發行（spec 4.3 甲乙丙丁） ----

    /** 出發行、可有可無的「下一步」行，以及這一行是不是已經寫了「會先檢查原艙」（註記就不重複）。 */
    private record Departure(Text line, Optional<Text> next, boolean mentionsRootCheck) {
        static Departure of(Text line) {
            return new Departure(line, Optional.empty(), false);
        }
    }

    private static Departure departure(ChamberStatusSnapshot s) {
        // 甲：整行取代，不再看其他原因
        switch (s.activity()) {
            case SEALED: return Departure.of(t("depart.sealed"));
            case PASSAGE: return Departure.of(t("depart.passage"));
            case TRIP: return Departure.of(t("depart.trip"));
            case WAITING: return Departure.of(t("depart.waiting"));
            case OTHER_END_BUSY: return Departure.of(t("depart.busy"));
            case NONE: break;
        }
        // 地獄與終界的艙（1.8.1 S2）、地形不支援（1.8.0 S2）時艙體照樣就緒，但不會出發，所以往下列出原因，不寫「條件都齊」
        if (s.ready() && !s.blockers().contains(Blocker.DIMENSION) && !s.blockers().contains(Blocker.WORLD_UNSUPPORTED)) {
            return Departure.of(s.lastRejection()
                    .map(rejection -> t("depart.ready_notice", Text.translatable(rejection.key())))
                    .orElseGet(() -> t("depart.ready")));
        }
        // 丁：本體有區塊沒載入，甲以外都判斷不了
        if (s.structure() == Structure.UNKNOWN) {
            return Departure.of(t("depart.unknown"));
        }
        // 乙：還不行。依 Blocker 宣告順序最多列 3 個，「下一步」對第一個
        if (!s.blockers().isEmpty()) {
            var reasons = new ArrayList<Text>();
            for (var blocker : s.blockers()) {
                if (reasons.size() == MAX_REASONS) {
                    break;
                }
                reasons.add(reasonText(blocker, s));
            }
            var first = s.blockers().iterator().next();
            return new Departure(t("depart.blocked", join(reasons, "separator.reason")), Optional.of(t("next", adviceText(first, s))), false);
        }
        // 丙：可以出發，後面接還差的步驟
        var steps = new ArrayList<Text>();
        if (s.occupants() == 0) {
            steps.add(t("step.enter"));
        } else if (s.withoutEffect() > 0) {
            steps.add(t("step.effect", s.withoutEffect()));
        }
        // 1.8.1 S1：人太多時關了門也會被拒，不能只說差關門
        if (s.occupants() > ChamberOccupantService.MAX_CREW) {
            steps.add(t("step.crew", s.occupants() - ChamberOccupantService.MAX_CREW));
        }
        if (s.doorOpen()) {
            steps.add(t("step.close"));
        }
        if (!steps.isEmpty()) {
            return Departure.of(t("depart.can", join(steps, "separator.reason")));
        }
        if (rootUnloaded(s)) {
            return new Departure(t("depart.soon_root"), Optional.empty(), true);
        }
        return Departure.of(t("depart.soon"));
    }

    private static Text reasonText(Blocker blocker, ChamberStatusSnapshot s) {
        return switch (blocker) {
            case REGISTRY -> t("reason.registry");
            case DEAD -> t("reason.dead");
            case IDENTITY -> t("reason.identity");
            case ENTRY_UNVERIFIED -> t("reason.entry_unverified");
            case DIMENSION -> t("reason.dimension");
            case WORLD_UNSUPPORTED -> t("reason.world_unsupported");
            case STRUCTURE -> t("reason.structure", faultsText(s));
            case OVERLAP -> t("reason.overlap");
            case UNPOWERED -> t("reason.unpowered");
            case DISABLED -> t("reason.disabled");
            case ROOT_UNPOWERED -> t("reason.root_unpowered");
            case ROOT_DISABLED -> t("reason.root_disabled");
            case ROOT_INVALID -> t("reason.root_invalid");
            case ROOT_IDENTITY -> t("reason.root_identity");
            case DOOR_FAULT -> t("reason.door_fault");
            case REARM -> t("reason.rearm");
            case ENTRY_RETRY -> t("reason.entry_retry");
            case ORIGIN_RETRY -> t("reason.origin_retry");
        };
    }

    private static Text adviceText(Blocker blocker, ChamberStatusSnapshot s) {
        return t(switch (blocker) {
            case REGISTRY, IDENTITY, ENTRY_UNVERIFIED, ROOT_IDENTITY -> "advice.admin";
            case DEAD -> "advice.dead";
            case DIMENSION -> "advice.dimension";
            case WORLD_UNSUPPORTED -> "advice.world_unsupported";
            case STRUCTURE -> structureAdviceKey(s);
            case OVERLAP -> "advice.overlap";
            case UNPOWERED -> "advice.unpowered";
            case DISABLED -> "advice.disabled";
            case ROOT_UNPOWERED -> "advice.root_unpowered";
            case ROOT_DISABLED -> "advice.root_disabled";
            case ROOT_INVALID -> "advice.root_invalid";
            case DOOR_FAULT -> "advice.door_fault";
            case REARM -> "advice.rearm";
            case ENTRY_RETRY -> "advice.entry_retry";
            case ORIGIN_RETRY -> "advice.origin_retry";
        });
    }

    /** 乙 5 的三種下一步：投影艙；原艙的艙門混用（也包含同時缺外殼，玩家補外殼修不好混用，讀碼勘誤 2b）；原艙缺外殼或艙門。 */
    private static String structureAdviceKey(ChamberStatusSnapshot s) {
        if (s.kind() == Kind.PROJECTION) {
            return "advice.projection_structure";
        }
        return s.faults().contains(Fault.MIXED) ? "advice.mixed" : "advice.structure";
    }

    // ---- 註記 ----

    /** 「出發」行被甲整行取代成旅程中、通道開著、已封存、另一端忙碌（switch 列全，新增 Activity 時編譯會要求決定）。 */
    private static boolean replacedByActivity(ChamberStatusSnapshot s) {
        return switch (s.activity()) {
            case TRIP, WAITING, PASSAGE, SEALED, OTHER_END_BUSY -> true;
            case NONE -> false;
        };
    }

    private static boolean rootUnloaded(ChamberStatusSnapshot s) {
        return s.kind() == Kind.PROJECTION && s.root().filter(Root.Unloaded.class::isInstance).isPresent();
    }

    /**
     * 「原艙沒載入」的註記，只在投影艙；「出發」行是旅程中、通道開著、已封存、另一端忙碌時不加（使用者 2026-12-18 裁示）。
     * 「只有原版主世界」的註記在 1.8.1 S2 改成不能出發的原因（{@code Blocker.DIMENSION}）。
     */
    private static Optional<Text> note(ChamberStatusSnapshot s, Departure departure) {
        return rootUnloaded(s) && !departure.mentionsRootCheck() && !replacedByActivity(s) ? Optional.of(t("note.root_check")) : Optional.empty();
    }

    // ---- 小工具 ----

    private static Text t(String suffix, Object... args) {
        return Text.translatable(PREFIX + suffix, args);
    }

    private static Text join(List<Text> parts, String separatorSuffix) {
        MutableText joined = Text.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                joined.append(t(separatorSuffix));
            }
            joined.append(parts.get(i));
        }
        return joined;
    }
}
