package dev.quantumchamber.mixin;

import net.minecraft.server.command.CommandOutput;
import net.minecraft.server.command.ServerCommandSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** G2 spec 3.5「只限玩家本人」：Yarn 1.21 的 {@code ServerCommandSource} 沒有公開的 {@code getOutput()}，只有 private 欄位 {@code output}。比對的是身分（{@code ==}）。 */
@Mixin(ServerCommandSource.class)
public interface ServerCommandSourceAccessor {
    @Accessor("output") CommandOutput quantumchamber$output();
}
