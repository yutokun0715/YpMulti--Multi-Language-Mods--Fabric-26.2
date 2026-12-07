# Language runtime modules

- `emer/EmerEngine.java`: Emer lexer, parser and interpreter.
- Minecraft server bridge: `player_join`, `player_leave`, `player_death`, lifecycle events, player properties and messaging, and `broadcast`.
- Emer 0.8.0: variables, functions, conditions, while/for loops, break/continue, arrays, indexing, compound assignment, and built-in conversion/array helpers.
- JavaScript and Kotlin adapters are planned, not implemented.
- Client-side Minecraft events and APIs are planned.

## Language roadmap

1. Keep the Minecraft API contract language-neutral.
2. Add a JavaScript adapter and `.js` entrypoint in a later release.
3. Add a Kotlin adapter after deciding whether scripts are compiled, interpreted, or run through a dedicated runtime.
4. Keep optional language runtimes separate so servers do not need to install every engine.


## JavaScript (experimental first stage)

The first JavaScript bridge uses Rhino. Supported functions: `print`, `on`, and `broadcast`. Player event objects expose `name`, `uuid`, `health`, `max_health`, and `send_message`. Node.js modules, filesystem/network access, and direct Java access are not provided.


## JavaScript event listeners (experimental)

- `on(eventName, callback)`: register a repeating listener.
- `once(eventName, callback)`: register a listener removed before its first invocation.
- `off(eventName, callback)`: unregister matching callback(s).
- Player facade provides both `send_message(text)` and `sendMessage(text)`.

The runtime exposes Rhino safe standard objects only. It does not expose Node.js,
filesystem, network, or direct Java access. This is an API restriction, not a
hardened security sandbox.


## Mixed-language blocks (experimental)

- In Emer: `js { console.log("..."); }`
- In JavaScript: `emer { 表示("..."); }`

Both languages must be enabled in the same script mod metadata. Embedded blocks
execute in the already-created counterpart engine. JavaScript logging is through
`console.log`, `console.info`, `console.warn`, and `console.error`.
