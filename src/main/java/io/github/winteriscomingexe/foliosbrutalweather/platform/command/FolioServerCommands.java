package io.github.winteriscomingexe.foliosbrutalweather.platform.command;

import com.mojang.brigadier.Command;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Authoritative server-side /fbw command tree (safe on dedicated servers).
 */
public final class FolioServerCommands {
    private FolioServerCommands() {
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("fbw")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[FBW] " + ModConstants.MOD_NAME + " v" + ModConstants.MOD_VERSION
                                            + " (schema v" + ModConstants.DATA_SCHEMA_VERSION + ") — Phase 0 online."
                            ), false);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("config")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[FBW Server Config] graceDays=" + GameplayConfig.STARTER_GRACE_DAYS.get()
                                                    + ", pauseEmpty=" + GameplayConfig.PAUSE_EMPTY_DIMENSIONS.get()
                                                    + ", terrainDamage=" + GameplayConfig.ALLOW_TERRAIN_DAMAGE.get()
                                                    + ", editBudget=" + GameplayConfig.PER_TICK_EDIT_BUDGET.get()
                                                    + ", telegraphTicks=" + GameplayConfig.STRIKE_TELEGRAPH_TICKS.get()
                                                    + ", blocksSleep=" + GameplayConfig.VIOLENT_PEAK_BLOCKS_SLEEP.get()
                                    ), false);
                                    return Command.SINGLE_SUCCESS;
                                }))
        );
    }
}
