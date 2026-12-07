package dev.yupie.ypmulti;

import dev.yupie.ypmulti.language.emer.EmerEngine;
import dev.yupie.ypmulti.language.javascript.JavaScriptEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.server.MinecraftServer;

/** Discovers, validates, orders and loads Emer script-mods. */
final class ScriptModManager {
    private ScriptModManager() {}

    static void discoverAndLoad() {
        discoverAndLoad(null);
    }

    static int reload(MinecraftServer server) {
        ScriptModRuntime.clear();
        discoverAndLoad(server);
        ScriptModRuntime.fire("scripts_reloaded", server);
        return ScriptModRuntime.count();
    }

    private static void discoverAndLoad(MinecraftServer server) {
        Path root = ScriptModDirectories.getModsDirectory();
        if (root == null || !Files.isDirectory(root)) {
            YpMulti.LOGGER.warn("Script mods directory is unavailable; skipping loading.");
            return;
        }
        List<Path> folders;
        try (Stream<Path> entries = Files.list(root)) {
            folders = entries.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
        } catch (IOException e) {
            YpMulti.LOGGER.error("Could not scan script-mod folders.", e);
            return;
        }

        List<ScriptModMetadata> discovered = new ArrayList<>();
        Map<String, Path> paths = new HashMap<>();
        Set<String> duplicateIds = new HashSet<>();
        for (Path folder : folders) {
            String folderName = folder.getFileName().toString();
            if (folderName.startsWith(".") || folderName.contains("..")) continue;
            try {
                ScriptModMetadata metadata = ScriptModMetadata.read(folder);
                if (duplicateIds.contains(metadata.id()) || paths.containsKey(metadata.id())) {
                    YpMulti.LOGGER.error("Duplicate script-mod id '{}' (folder '{}').", metadata.id(), folderName);
                    duplicateIds.add(metadata.id());
                    paths.remove(metadata.id());
                    discovered.removeIf(existing -> existing.id().equals(metadata.id()));
                    continue;
                }
                paths.put(metadata.id(), folder);
                discovered.add(metadata);
            } catch (Exception e) {
                YpMulti.LOGGER.error("Invalid script mod '{}': {}", folderName, e.getMessage());
            }
        }

        discovered.removeIf(metadata -> duplicateIds.contains(metadata.id()));
        List<ScriptModMetadata> ordered = ScriptModDependencyResolver.resolve(discovered);
        Set<String> loaded = new HashSet<>();
        for (ScriptModMetadata metadata : ordered) {
            boolean requiredLoaded = metadata.dependencies().keySet().stream().allMatch(loaded::contains);
            if (!requiredLoaded) {
                YpMulti.LOGGER.warn("Skipping '{}' because a required dependency did not load.", metadata.id());
                continue;
            }
            try {
                load(paths.get(metadata.id()), metadata, server);
                loaded.add(metadata.id());
            } catch (Exception e) {
                YpMulti.LOGGER.error("Failed to load script mod '{}': {}", metadata.id(), e.getMessage());
                YpMulti.LOGGER.debug("Script-mod loading exception", e);
            }
        }
    }

    private static void load(Path folder, ScriptModMetadata metadata, MinecraftServer server) throws IOException {
        List<EmerEngine.Engine> emerEngines = new ArrayList<>();
        List<JavaScriptEngine> jsEngines = new ArrayList<>();

        EmerEngine.Engine emerEngine = null;
        JavaScriptEngine jsEngine = null;
        Path emerPath = null;
        Path jsPath = null;

        if (metadata.emerEntrypoint() != null) {
            emerPath = metadata.resolveEntrypoint(folder);
            if (!Files.isRegularFile(emerPath))
                throw new IllegalArgumentException("Emer entrypoint does not exist: " + metadata.emerEntrypoint());
            emerEngine = EmerEngine.create(line ->
                    YpMulti.LOGGER.info("[ScriptMod:{}] {}", metadata.id(), line));
            MinecraftApi.install(emerEngine);
        }

        if (metadata.jsEntrypoint() != null) {
            jsPath = metadata.resolveJsEntrypoint(folder);
            if (!Files.isRegularFile(jsPath))
                throw new IllegalArgumentException("JavaScript entrypoint does not exist: " + metadata.jsEntrypoint());
            jsEngine = new JavaScriptEngine(line ->
                    YpMulti.LOGGER.info("[ScriptMod:{}:JS] {}", metadata.id(), line));
        }

        final EmerEngine.Engine emerRef = emerEngine;
        final JavaScriptEngine jsRef = jsEngine;
        if (emerRef != null && jsRef != null) {
            emerRef.setJavaScriptBridge(code -> jsRef.execute("<embedded-js>", code));
            jsRef.setEmerBridge(code -> emerRef.execute("<embedded-emer>", code));
        }

        if (emerEngine != null) {
            emerEngine.execute(emerPath.toString(), Files.readString(emerPath, StandardCharsets.UTF_8));
            emerEngines.add(emerEngine);
        }
        if (jsEngine != null) {
            jsEngine.execute(jsPath.toString(), Files.readString(jsPath, StandardCharsets.UTF_8));
            jsEngines.add(jsEngine);
        }

        ScriptModRuntime.register(metadata.id(), (eventName, args) -> {
            for (EmerEngine.Engine engine : emerEngines) engine.fireEvent(eventName, args);
            for (JavaScriptEngine engine : jsEngines) engine.fireEvent(eventName, args);
        });
        if (server != null) ScriptModRuntime.fireOne(metadata.id(), "script_loaded", server);
        YpMulti.LOGGER.info("Loaded script mod '{}' v{} ({})", metadata.name(), metadata.version(), metadata.id());
    }
}
