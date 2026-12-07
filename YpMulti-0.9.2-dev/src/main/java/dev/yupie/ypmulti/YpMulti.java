package dev.yupie.ypmulti;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class YpMulti implements ModInitializer {
    public static final String MOD_ID = "ypmulti";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("Starting YpMulti {}...", BuildInfo.VERSION);
        ScriptModDirectories.initialize();
        MinecraftEventBridge.register();
        ScriptModManager.discoverAndLoad();
        LOGGER.info("YpMulti initialized.");
    }
}
