package dev.yupie.ypmulti;

import dev.yupie.ypmulti.language.emer.EmerEngine;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Explicit, allowlisted Minecraft API exposed to Emer scripts. */
public final class MinecraftApi {
    private static final ThreadLocal<MinecraftServer> CURRENT_SERVER = new ThreadLocal<>();
    private MinecraftApi() {}

    static void install(EmerEngine.Engine engine) {
        engine.register("broadcast", args -> {
            MinecraftServer server = requireServer();
            String message = requireText(args, "broadcast");
            server.getPlayerList().broadcastSystemMessage(Component.literal(message), false);
            return null;
        });
        engine.register("全体通知", args -> {
            MinecraftServer server = requireServer();
            String message = requireText(args, "全体通知");
            server.getPlayerList().broadcastSystemMessage(Component.literal(message), false);
            return null;
        });
    }

    static void withServer(MinecraftServer server, Runnable action) {
        MinecraftServer previous = CURRENT_SERVER.get();
        CURRENT_SERVER.set(server);
        try { action.run(); }
        finally {
            if (previous == null) CURRENT_SERVER.remove();
            else CURRENT_SERVER.set(previous);
        }
    }

    public static void broadcastFromScript(String message) {
        MinecraftServer server = requireServer();
        server.getPlayerList().broadcastSystemMessage(Component.literal(message), false);
    }

    private static MinecraftServer requireServer() {
        MinecraftServer server = CURRENT_SERVER.get();
        if (server == null) throw new IllegalStateException("This API is only available during a server event.");
        return server;
    }

    private static String requireText(List<Object> args, String function) {
        if (args.isEmpty() || args.get(0) == null)
            throw new IllegalArgumentException(function + " requires a message argument");
        return String.valueOf(args.get(0));
    }

    public static final class PlayerObject implements EmerEngine.EmerObject {
        private final ServerPlayer player;
        PlayerObject(ServerPlayer player) { this.player = player; }

        public String name() { return player.nameAndId().name(); }
        public String uuid() { return player.getUUID().toString(); }
        public double health() { return player.getHealth(); }
        public double maxHealth() { return player.getMaxHealth(); }
        public void sendMessage(String text) { player.sendSystemMessage(Component.literal(text)); }

        @Override public Object get(String member) {
            return switch (member) {
                case "name" -> player.nameAndId().name();
                case "uuid" -> player.getUUID().toString();
                case "health" -> (double) player.getHealth();
                case "max_health" -> (double) player.getMaxHealth();
                case "メッセージ送信", "send_message" -> (EmerEngine.EmerCallable) args -> {
                    if (args.isEmpty() || args.get(0) == null)
                        throw new IllegalArgumentException("send_message requires a message");
                    player.sendSystemMessage(Component.literal(String.valueOf(args.get(0))));
                    return null;
                };
                default -> throw new IllegalArgumentException("Unknown player API member: " + member);
            };
        }
    }
}
