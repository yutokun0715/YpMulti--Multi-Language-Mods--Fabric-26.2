package dev.yupie.ypmulti;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class ScriptModDirectories {
    private static Path modsDirectory;

    private ScriptModDirectories() {}

    static void initialize() {
        Path root = FabricLoader.getInstance().getConfigDir().resolve("multilang");
        try {
            Files.createDirectories(root);
            modsDirectory = Files.createDirectories(root.resolve("mods"));
            Files.createDirectories(root.resolve("libraries"));
            Files.createDirectories(root.resolve("logs"));
            YpMulti.LOGGER.info("YpMulti script mods directory: {}", modsDirectory.toAbsolutePath());
        } catch (IOException exception) {
            YpMulti.LOGGER.error("Could not create YpMulti directories.", exception);
        }
    }

    static Path getModsDirectory() {
        return modsDirectory;
    }
}
