# YpMulti 0.7.0

A Fabric scripting environment for Minecraft Java Edition 26.2. YpMulti is **not** a standalone mod loader.

## v0.7.0 — Minecraft server API bridge

The first server-side Minecraft API bridge is connected to Emer.

### Server events
- `player_join(player)`
- `player_leave(player)`
- `player_death(player)`

### Player object
- `player.name`
- `player.uuid`
- `player.health`
- `player.max_health`
- `player.send_message(text)` / `player.メッセージ送信(text)`

### Global functions
- `broadcast(text)` / `全体通知(text)`

Example:
```emer
MOD "ExampleMod" {
    イベント player_join(player) {
        player.send_message("ようこそ、" + player.name + "！");
        broadcast(player.name + " が参加しました！");
    }

    イベント player_leave(player) {
        broadcast(player.name + " が退出しました。");
    }

    イベント player_death(player) {
        broadcast(player.name + " が倒れました。");
    }
}
```

## Script-mod metadata

Script mods live in `config/multilang/mods/<folder>/`, with `mod.json` and the Emer entrypoint. Required dependencies are validated and loaded before dependents. Version constraints support `*`, exact versions, `>`, `>=`, `<`, `<=`, and `^`.

## Security notes

The exposed player object is an allowlist; it does not expose raw Minecraft objects or Java reflection. However, Emer itself is **not a hardened sandbox**. Script execution and registered host APIs run inside the Minecraft process. Only install scripts you trust. `broadcast` is available during server event callbacks; it is not available during early startup callbacks without a server context.

## Current limitations

- This bridge currently covers dedicated/integrated server events only.
- Client-side events and client APIs are not implemented.
- Metadata side flags are validated but do not yet control runtime loading.
- Dependencies are ordered and checked, but there is no public library-sharing API.
- JavaScript, Java and Kotlin script engines are not implemented.
- Gradle build is verified; in-game testing has not yet been performed.

## Build

Requires JDK 25 and Gradle 9.5.1.
```bash
gradle wrapper --gradle-version 9.5.1
./gradlew build
```


## v0.7.0 additions

- `/ypmulti reload` reloads script mods while the server is running (permission level 2).
- Script runtime registry can be cleared and rebuilt without restarting Minecraft.
- New lifecycle events: `script_loaded`, `server_start`, `server_stop`, and `scripts_reloaded`.
- Reload reports the number of successfully loaded script mods.
- Player join/leave/death events and the v0.7.0 allowlisted player API remain available.

### Reload example

```emer
イベント server_start() {
    broadcast("YpMulti server started!")
}

イベント scripts_reloaded() {
    broadcast("YpMulti scripts reloaded!")
}
```

Run `/ypmulti reload` as an operator (permission level 2). The command is server-side.
Reloading re-executes each script entrypoint, so scripts should avoid repeating external
side effects during initialization. The current version does not provide a full unload
callback or rollback if a script has already performed external actions.

**Build status:** source ZIP only; this release has not been compiled or tested in Minecraft.
