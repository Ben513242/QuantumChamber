package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomeClosurePhases.JSON;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.LOGGER;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.require;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.writeDurably;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;

/**
 * 僅 testmod（M7 T7-4 RED 腳手架；T7 設計稿 10.1 第 1 列）：Windows 原生 {@code entry} 族的唯一一列 {@code formal-home-trip}。腳手架只登記列名與 runner 入口，
 * 開服時以具名 marker {@code M7_ENTRY_SCAFFOLD} 失敗、正常停服（crash phase 沒有 halt，runner 以 M7_HOME_CRASH_STOPPED 回報）。GREEN 換成正式 A 旅程＋正式回程的 runner。
 */
final class M7HomeEntryPhases {
    static final String ROW = "formal-home-trip";
    static final List<String> NAMES = List.of(ROW);

    private M7HomeEntryPhases() {}

    static final class Run implements M7HomeProbe.Phase {
        private static final Identifier AFTER = Identifier.of("quantumchamber:m7_home_entry_after");
        final M7HomeClosurePhases.Configuration config;
        private final Map<String, Object> proof = new LinkedHashMap<>();
        private final List<String> failures = new ArrayList<>();
        private MinecraftServer server;

        Run(M7HomeClosurePhases.Configuration config) {
            this.config = config;
            require(ROW.equals(config.row()), "M7_HOME_ROW_UNKNOWN：" + config.row());
        }

        @Override public void start() {
            proof.put("producer", "M7HomeProbe");
            proof.put("row", ROW);
            proof.put("phase", config.phase());
            proof.put("failures", failures);
            ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STARTED.register(AFTER, owner -> {
                server = owner;
                failures.add("M7_ENTRY_SCAFFOLD：entry 族的 runner 只有腳手架（RED）");
                owner.stop(false);
            });
            ServerLifecycleEvents.SERVER_STOPPED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STOPPED.register(AFTER, owner -> {
                if (owner != server) return;
                proof.put("status", "FAIL");
                try { writeDurably(config.evidence().resolve("final.json"), JSON.toJson(proof)); }
                catch (IOException failure) { LOGGER.error("M7 entry probe：final receipt 寫不出來", failure); }
                LOGGER.info("M7_HOME_END row={} phase={} status={}", ROW, config.phase(), proof.get("status"));
            });
            LOGGER.info("M7_HOME_BEGIN row={} phase={} startupNonce={}", ROW, config.phase(), config.startupNonce());
        }

        @Override public void reached(String event, UUID session, Object detail) {}
    }
}
