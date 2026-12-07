package dev.yupie.ypmulti;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

record ScriptModMetadata(
        String id, String name, String version, List<String> authors,
        List<String> languages, String emerEntrypoint, String jsEntrypoint,
        Map<String, String> dependencies, Map<String, String> optionalDependencies,
        boolean clientSide, boolean serverSide,
        boolean clientAndServerSide, boolean clientAndServerSideAllow) {

    static ScriptModMetadata read(Path modFolder) throws IOException {
        Path file = modFolder.resolve("mod.json").normalize();
        if (!file.startsWith(modFolder.normalize()) || !Files.isRegularFile(file))
            throw new IllegalArgumentException("mod.json is missing or outside the mod folder");

        JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
        if (!parsed.isJsonObject()) throw new IllegalArgumentException("mod.json root must be an object");
        JsonObject json = parsed.getAsJsonObject();

        String id = requiredString(json, "id");
        if (!id.matches("[a-z0-9][a-z0-9_-]{1,63}"))
            throw new IllegalArgumentException("id must be 2-64 lowercase letters, digits, '_' or '-'");
        String name = requiredString(json, "name");
        String version = requiredString(json, "version");
        List<String> authors = stringArray(json, "authors", false);
        List<String> languages = stringArray(json, "language", true);

        JsonObject entrypoints = requiredObject(json, "entrypoints");
        String emerEntrypoint = optionalString(entrypoints, "emer");
        String jsEntrypoint = optionalString(entrypoints, "js");
        if (emerEntrypoint == null && jsEntrypoint == null)
            throw new IllegalArgumentException("At least one entrypoint ('emer' or 'js') is required");

        Map<String,String> dependencies = stringMap(json, "dependencies");
        Map<String,String> optional = stringMap(json, "optional-dependencies");

        boolean client = requiredBoolean(json, "client-side");
        boolean server = requiredBoolean(json, "server-side");
        boolean both = requiredBoolean(json, "client-and-server-side");
        boolean either = requiredBoolean(json, "client-and-server-side-allow");
        int enabled = (client?1:0)+(server?1:0)+(both?1:0)+(either?1:0);
        if (enabled != 1) throw new IllegalArgumentException("Exactly one side flag must be true");

        if (emerEntrypoint != null && !languages.contains("emer"))
            throw new IllegalArgumentException("entrypoints.emer requires 'emer' in language");
        if (jsEntrypoint != null && !languages.contains("js"))
            throw new IllegalArgumentException("entrypoints.js requires 'js' in language");
        return new ScriptModMetadata(id,name,version,authors,languages,emerEntrypoint,jsEntrypoint,
                dependencies,optional,client,server,both,either);
    }

    private static String optionalString(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null) return null;
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString() || e.getAsString().isBlank())
            throw new IllegalArgumentException("'" + key + "' must be a non-empty string");
        return e.getAsString();
    }

    Path resolveEntrypoint(Path folder) {
        if (emerEntrypoint == null) throw new IllegalStateException("No Emer entrypoint configured");
        return resolvePath(folder, emerEntrypoint);
    }
    Path resolveJsEntrypoint(Path folder) {
        if (jsEntrypoint == null) throw new IllegalStateException("No JavaScript entrypoint configured");
        return resolvePath(folder, jsEntrypoint);
    }
    private Path resolvePath(Path folder, String entrypoint) {
        Path resolved = folder.resolve(entrypoint).normalize();
        if (!resolved.startsWith(folder.normalize()))
            throw new IllegalArgumentException("Entrypoint escapes the script-mod folder");
        return resolved;
    }

    private static String requiredString(JsonObject o,String key) {
        JsonElement e=o.get(key);
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isString()||e.getAsString().isBlank())
            throw new IllegalArgumentException("'" + key + "' must be a non-empty string");
        return e.getAsString();
    }
    private static boolean requiredBoolean(JsonObject o,String key) {
        JsonElement e=o.get(key);
        if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isBoolean())
            throw new IllegalArgumentException("'" + key + "' must be true or false");
        return e.getAsBoolean();
    }
    private static JsonObject requiredObject(JsonObject o,String key) {
        JsonElement e=o.get(key);
        if(e==null||!e.isJsonObject())throw new IllegalArgumentException("'" + key + "' must be an object");
        return e.getAsJsonObject();
    }
    private static List<String> stringArray(JsonObject o,String key,boolean required) {
        JsonElement e=o.get(key);
        if(e==null){if(required)throw new IllegalArgumentException("'" + key + "' is required");return List.of();}
        if(!e.isJsonArray())throw new IllegalArgumentException("'" + key + "' must be an array");
        List<String> result=new ArrayList<>();
        for(JsonElement item:e.getAsJsonArray()){
            if(!item.isJsonPrimitive()||!item.getAsJsonPrimitive().isString()||item.getAsString().isBlank())
                throw new IllegalArgumentException("'" + key + "' must contain only non-empty strings");
            result.add(item.getAsString());
        }
        return List.copyOf(result);
    }
    private static Map<String,String> stringMap(JsonObject o,String key) {
        JsonElement e=o.get(key);
        if(e==null)return Map.of();
        if(!e.isJsonObject())throw new IllegalArgumentException("'" + key + "' must be an object");
        Map<String,String> result=new LinkedHashMap<>();
        for(var entry:e.getAsJsonObject().entrySet()){
            if(!entry.getValue().isJsonPrimitive()||!entry.getValue().getAsJsonPrimitive().isString())
                throw new IllegalArgumentException("Dependency versions must be strings: "+entry.getKey());
            result.put(entry.getKey(),entry.getValue().getAsString());
        }
        return Map.copyOf(result);
    }
}
