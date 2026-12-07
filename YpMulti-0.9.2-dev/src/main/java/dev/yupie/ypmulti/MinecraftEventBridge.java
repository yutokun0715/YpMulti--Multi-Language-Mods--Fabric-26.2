package dev.yupie.ypmulti;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import static net.minecraft.commands.Commands.literal;

/** Connects Fabric lifecycle, player and command events to YpMulti. */
final class MinecraftEventBridge {
    private MinecraftEventBridge() {}

    static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                ScriptModRuntime.fire("player_join", server, new MinecraftApi.PlayerObject(handler.player)));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                ScriptModRuntime.fire("player_leave", server, new MinecraftApi.PlayerObject(handler.player)));

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (entity instanceof ServerPlayer player) {
                ScriptModRuntime.fire("player_death", player.level().getServer(),
                        new MinecraftApi.PlayerObject(player));
            }
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ScriptModRuntime.fire("script_loaded", server);
            ScriptModRuntime.fire("server_start", server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server ->
                ScriptModRuntime.fire("server_stop", server));

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(literal("ypmulti")
                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        .then(literal("reload").executes(context -> {
                            int loaded = ScriptModManager.reload(context.getSource().getServer());
                            context.getSource().sendSuccess(
                                    () -> Component.literal("YpMulti: reloaded " + loaded + " script mod(s)."),
                                    true);
                            return 1;
                        }))));

        YpMulti.LOGGER.info("YpMulti Minecraft event and command bridges registered.");
    }
}
