package dev.yupie.ypmulti;

import dev.yupie.ypmulti.language.emer.EmerEngine;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.MinecraftServer;

/** Holds loaded Emer runtimes and dispatches events to each script mod. */
final class ScriptModRuntime {
    private static final List<LoadedScript> LOADED = new CopyOnWriteArrayList<>();
    private ScriptModRuntime() {}

    static void register(String id, EmerEngine.Engine engine) {
        LOADED.add(new LoadedScript(id, engine));
    }

    static void clear() {
        LOADED.clear();
    }

    static int count() {
        return LOADED.size();
    }

    static void fire(String eventName, MinecraftServer server, Object... args) {
        for (LoadedScript script : LOADED) fireOne(script, eventName, server, args);
    }

    static void fireOne(String id, String eventName, MinecraftServer server, Object... args) {
        for (LoadedScript script : LOADED) {
            if (script.id().equals(id)) {
                fireOne(script, eventName, server, args);
                return;
            }
        }
    }

    private static void fireOne(LoadedScript script, String eventName,
                                MinecraftServer server, Object... args) {
        try {
            MinecraftApi.withServer(server, () -> script.engine().fireEvent(eventName, args));
        } catch (Throwable error) {
            YpMulti.LOGGER.error("Script '{}' failed during event '{}': {}",
                    script.id(), eventName, error.getMessage(), error);
        }
    }

    private record LoadedScript(String id, EmerEngine.Engine engine) {}
}
