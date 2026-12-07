package dev.yupie.ypmulti.language.javascript;

import dev.yupie.ypmulti.MinecraftApi;
import java.util.*;
import java.util.function.Consumer;
import org.mozilla.javascript.*;
import dev.yupie.ypmulti.language.MixedLanguageBlocks;

/**
 * Experimental JavaScript runtime.
 * Exposes a deliberately small API and Rhino safe standard objects.
 */
public final class JavaScriptEngine {
    private final Consumer<String> output;
    private final Map<String, List<Handler>> handlers = new HashMap<>();
    private final Scriptable scope;
    private java.util.function.Consumer<String> emerBridge = code -> { throw new IllegalStateException("Emer bridge is unavailable"); };

    public JavaScriptEngine(Consumer<String> output) {
        this.output = output == null ? s -> {} : output;
        Context cx = Context.enter();
        try {
            scope = cx.initSafeStandardObjects();

            Scriptable console = cx.newObject(scope);
            for (String level : List.of("log", "info", "warn", "error")) {
                ScriptableObject.putProperty(console, level, nativeFunction(args -> {
                    String message = String.join(" ", Arrays.stream(args).map(Context::toString).toList());
                    this.output.accept("[" + level.toUpperCase(Locale.ROOT) + "] " + message);
                    return Undefined.instance;
                }));
            }
            ScriptableObject.putProperty(scope, "console", console);
            ScriptableObject.putProperty(scope, "__yp_run_emer", nativeFunction(args -> {
                emerBridge.accept(args.length == 0 ? "" : Context.toString(args[0]));
                return Undefined.instance;
            }));
            ScriptableObject.putProperty(scope, "broadcast", nativeFunction(args -> {
                String message = args.length == 0 ? "" : Context.toString(args[0]);
                MinecraftApi.broadcastFromScript(message);
                return Undefined.instance;
            }));
            ScriptableObject.putProperty(scope, "on", nativeFunction(args -> {
                addHandler(args, false);
                return Undefined.instance;
            }));
            ScriptableObject.putProperty(scope, "once", nativeFunction(args -> {
                addHandler(args, true);
                return Undefined.instance;
            }));
            ScriptableObject.putProperty(scope, "off", nativeFunction(args -> {
                if (args.length < 2 || !(args[1] instanceof Function fn))
                    throw new IllegalArgumentException("off(eventName, callback) expected");
                String eventName = Context.toString(args[0]);
                List<Handler> list = handlers.get(eventName);
                if (list != null) {
                    list.removeIf(handler -> handler.callback().equals(fn));
                    if (list.isEmpty()) handlers.remove(eventName);
                }
                return Undefined.instance;
            }));
        } finally {
            Context.exit();
        }
    }

    private void addHandler(Object[] args, boolean once) {
        if (args.length < 2 || !(args[1] instanceof Function fn))
            throw new IllegalArgumentException("on/once(eventName, function) expected");
        handlers.computeIfAbsent(Context.toString(args[0]), k -> new ArrayList<>())
                .add(new Handler(fn, once));
    }

    public void setEmerBridge(java.util.function.Consumer<String> bridge) { this.emerBridge = Objects.requireNonNull(bridge); }

    public void execute(String sourceName, String source) {
        Context cx = Context.enter();
        try {
            cx.setOptimizationLevel(-1);
            cx.evaluateString(scope, MixedLanguageBlocks.replace(source, "emer", "__yp_run_emer"), sourceName, 1, null);
        } finally {
            Context.exit();
        }
    }

    public void fireEvent(String eventName, Object... args) {
        List<Handler> registered = handlers.get(eventName);
        if (registered == null || registered.isEmpty()) return;

        Context cx = Context.enter();
        try {
            cx.setOptimizationLevel(-1);
            // Snapshot protects dispatch from on()/off() calls inside callbacks.
            for (Handler handler : List.copyOf(registered)) {
                if (handler.once()) {
                    List<Handler> current = handlers.get(eventName);
                    if (current != null) {
                        current.remove(handler);
                        if (current.isEmpty()) handlers.remove(eventName);
                    }
                }
                Object[] converted = new Object[args.length];
                for (int i = 0; i < args.length; i++) {
                    converted[i] = args[i] instanceof MinecraftApi.PlayerObject player
                            ? playerFacade(cx, player) : args[i];
                }
                handler.callback().call(cx, scope, scope, converted);
            }
        } finally {
            Context.exit();
        }
    }

    private Scriptable playerFacade(Context cx, MinecraftApi.PlayerObject player) {
        Scriptable object = cx.newObject(scope);
        ScriptableObject.defineProperty(object, "name", player.name(), ScriptableObject.READONLY);
        ScriptableObject.defineProperty(object, "uuid", player.uuid(), ScriptableObject.READONLY);
        ScriptableObject.defineProperty(object, "health", player.health(), ScriptableObject.READONLY);
        ScriptableObject.defineProperty(object, "max_health", player.maxHealth(), ScriptableObject.READONLY);
        Function sendMessage = nativeFunction(args -> {
            player.sendMessage(args.length == 0 ? "" : Context.toString(args[0]));
            return Undefined.instance;
        });
        ScriptableObject.defineProperty(object, "send_message", sendMessage, ScriptableObject.READONLY);
        ScriptableObject.defineProperty(object, "sendMessage", sendMessage, ScriptableObject.READONLY);
        return object;
    }

    private record Handler(Function callback, boolean once) {}

    private interface NativeBody {
        Object call(Object[] args);
    }

    private Function nativeFunction(NativeBody body) {
        return new BaseFunction() {
            @Override
            public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
                return body.call(args);
            }
        };
    }
}
