# YpMulti 0.9.2-dev

A Fabric scripting environment for Minecraft Java Edition 26.2. YpMulti is **not** a standalone mod loader.

## v0.9.2-dev — Mixed Emer/JavaScript blocks

YpMulti 0.9.1-dev builds on the 0.9.0-dev Emer interpreter and experimental JavaScript runtime. The existing 0.7.0 Minecraft server bridge and script-mod folder layout are retained.

### Included Emer features

- Variables: `変数`, `let`, `var`
- Conditions: `もし` / `if`, `そうでなければ` / `else`
- Loops: `while` / `loop` / `繰り返す` / `ループ`, C-style `for` / `反復`
- Loop control: `break` / `抜ける`, `continue` / `続ける`
- Functions: `関数` / `function`, `戻る` / `return`
- Arrays: array literals, indexing, `.length`, indexed assignment
- Compound assignment: `+=`, `-=`, `*=`, `/=`
- Boolean aliases: `真`, `偽`, `かつ`, `または`, `ではない`
- Built-ins: `print`, `表示`, `len`, `長さ`, `to_string`, `文字列`, `to_number`, `数値`, `append`, `配列追加`, `remove_at`, `配列削除`

### Example

```emer
MOD {
    変数 count = 0;
    変数 names = ["Alex", "Steve", "ゆうと"];

    関数 greet(name) {
        表示("Hello, " + name);
    }

    for (変数 i = 0; i < names.length; i += 1) {
        greet(names[i]);
    }

    loop (count < 3) {
        表示("count = " + count);
        count += 1;
    }

    イベント player_join(player) {
        player.send_message("ようこそ、" + player.name + "！");
        broadcast(player.name + " joined!");
    }
}
```

### Array example

```emer
変数 items = ["apple", "bread"];
items[1] = "cake";
配列追加(items, "water");
表示(items[0]);
表示(items.length);
表示(長さ(items));
```

### Loop control example

```emer
for (変数 i = 0; i < 10; i += 1) {
    もし (i == 2) { 続ける; }
    もし (i == 7) { 抜ける; }
    表示(i);
}
```

The interpreter enforces a maximum of 1,000,000 iterations per individual loop execution to reduce accidental infinite loops.

## Minecraft server API

### Server events
- `player_join(player)`
- `player_leave(player)`
- `player_death(player)`
- `script_loaded()`
- `server_start()`
- `server_stop()`
- `scripts_reloaded()`

### Player object
- `player.name`
- `player.uuid`
- `player.health`
- `player.max_health`
- `player.send_message(text)` / `player.メッセージ送信(text)`

### Global functions
- `broadcast(text)` / `全体通知(text)`

### Script-mod layout

Place each script mod in:

`config/multilang/mods/<folder>/`

Each folder needs:
- `mod.json`
- the entrypoint file declared by `entrypoints.emer` (usually `main.emer`)

The loader can read Emer and JavaScript entrypoints when they are declared in `mod.json`. ZIP auto-installation is not supported; extract the script-mod folder into `mods/`.

Run `/ypmulti reload` as an operator (permission level 2) to reload script mods.

## Experimental JavaScript support (early)

A first JavaScript runtime is included using Rhino. Add `"js"` to `language` and set `entrypoints.js` in `mod.json`. The current first-stage API is intentionally small:

```js
print("Script loaded");
function welcome(player) {
    player.sendMessage("Hello " + player.name);
    broadcast(player.name + " joined!");
}
on("player_join", welcome);
once("server_start", function() {
    print("Server started once");
});
// Later, remove the repeating listener:
// off("player_join", welcome);
```

Available now: `print(text)`, `on(eventName, callback)`, `once(eventName, callback)`, `off(eventName, callback)`, `broadcast(text)`, and player fields `name`, `uuid`, `health`, `max_health` plus `send_message(text)` / `sendMessage(text)`. The runtime uses Rhino safe standard objects; Node.js, filesystem, network and direct Java access are not exposed. JavaScript support is experimental and needs full Fabric build and server testing.

## Planned, not implemented

- Kotlin engine / `.kt` entrypoints
- Shared cross-language module API
- Client-side events and APIs

The metadata loader accepts `emer` and `js` when the matching entrypoint is declared. Kotlin remains planned and is not enabled by adding `kotlin` to metadata.

## Security and limitations

- The exposed player object is an allowlist; it does not expose raw Minecraft objects or Java reflection.
- Emer is **not a hardened sandbox**. Scripts and registered host APIs execute inside the Minecraft process. Only install scripts you trust.
- `broadcast` is available during server event callbacks, not during early script initialization without a server context.
- Loops have a 1,000,000-iteration guard. This is a safety stop, not a guarantee against all performance problems.
- Arrays are mutable. Nested arrays are supported as values, but there is no map/object literal syntax yet.
- Client-side events and APIs are not implemented.
- Metadata side flags are validated but do not yet control runtime loading.
- JavaScript remains experimental and has not yet been verified in a full Minecraft server build. Kotlin is not implemented.

## Build

Requires JDK 25 and Gradle 9.5.1.

```bash
gradle build
```

**Status:** development source update for 0.9.1-dev. Full Fabric build and in-game testing are still required before treating it as a release.


## 0.9.2-dev: mixed-language blocks

A script mod may embed JavaScript inside Emer and Emer inside JavaScript:

```emer
MOD {
    js {
        console.log("JavaScript inside Emer");
    }
}
```

```js
console.log("JavaScript entrypoint");
emer {
    表示("Emer inside JavaScript");
}
```

JavaScript output uses `console.log`, `console.info`, `console.warn`, and
`console.error`. The old global `print()` helper is removed from JavaScript.
Cross-language blocks require both `emer` and `js` entrypoints to be declared
for the same script mod. Embedded code executes in the corresponding entrypoint
runtime, so event handlers registered inside a block remain active.

This is experimental source-level block embedding; validate the full Fabric
build and Minecraft event behavior before using it on a live server.
