package dev.quantumchamber.status;

import static net.minecraft.server.command.CommandManager.literal;

import com.mojang.brigadier.CommandDispatcher;
import dev.quantumchamber.mixin.ServerCommandSourceAccessor;
import java.util.Optional;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/**
 * {@code /quantumchamber status}（G1 spec 3.1）：查看準星指著的量子艙控制器。
 * <ul>
 * <li>permission level 0，掛在既有的 {@code /quantumchamber} 之下（Brigadier 把同名節點併在一起，不影響 {@code journal}，事實 §6）。</li>
 * <li>只限玩家本人：判斷和 {@code journal} 相同（來源實體是玩家，而且輸出對象就是同一位玩家，{@link ServerCommandSourceAccessor}）；{@code /execute as}、主控台、指令方塊都被拒，
 *     回本任務自己的字句。</li>
 * <li>目標用玩家本身的眼睛與視線（{@link StatusRaycast}）；旁觀者和沒看著控制器回同一句（D-12）。</li>
 * <li>報告經 {@link ChamberStatusService#report}（{@code sendMessage}，不受 {@code sendCommandFeedback} 影響）；錯誤用 {@code sendError}。不節流（spec 3.3）。</li>
 * </ul>
 */
final class StatusCommands {
    static final String ERROR_TARGET = "message.quantumchamber.status.error.target";
    static final String ERROR_OWNER = "message.quantumchamber.status.error.owner";

    private StatusCommands() { }

    static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("quantumchamber").then(literal("status").executes(context -> status(context.getSource()))));
    }

    private static int status(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player == null || ((ServerCommandSourceAccessor) source).quantumchamber$output() != player) {
            source.sendError(Text.translatable(ERROR_OWNER));
            return 0;
        }
        // D-12：旁觀者不能查看（原版也不讓旁觀者碰方塊），不做 raycast
        var target = player.isSpectator() ? Optional.<BlockPos>empty() : StatusRaycast.controller(player);
        if (target.isEmpty()) {
            source.sendError(Text.translatable(ERROR_TARGET));
            return 0;
        }
        ChamberStatusService.report(player, player.getServerWorld(), target.get());
        return 1;
    }
}
