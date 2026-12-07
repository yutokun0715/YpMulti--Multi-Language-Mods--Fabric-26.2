package dev.yupie.ypmulti;

import java.util.*;

/** Validates script-mod dependency constraints and returns dependency-first load order. */
final class ScriptModDependencyResolver {
    private ScriptModDependencyResolver() {}

    static List<ScriptModMetadata> resolve(Collection<ScriptModMetadata> input) {
        Map<String, ScriptModMetadata> byId = new LinkedHashMap<>();
        for (ScriptModMetadata mod : input) {
            ScriptModMetadata old = byId.putIfAbsent(mod.id(), mod);
            if (old != null) throw new IllegalArgumentException("Duplicate script-mod id: " + mod.id());
        }

        Set<String> invalid = new LinkedHashSet<>();
        for (ScriptModMetadata mod : byId.values()) {
            for (var dep : mod.dependencies().entrySet()) {
                ScriptModMetadata target = byId.get(dep.getKey());
                if (target == null) {
                    invalid.add(mod.id());
                    YpMulti.LOGGER.error("Script mod '{}' requires missing dependency '{}'.", mod.id(), dep.getKey());
                } else if (!matches(target.version(), dep.getValue())) {
                    invalid.add(mod.id());
                    YpMulti.LOGGER.error("Script mod '{}' requires {} {}, but found {}.",
                            mod.id(), dep.getKey(), dep.getValue(), target.version());
                }
            }
            for (var dep : mod.optionalDependencies().entrySet()) {
                ScriptModMetadata target = byId.get(dep.getKey());
                if (target != null && !matches(target.version(), dep.getValue())) {
                    invalid.add(mod.id());
                    YpMulti.LOGGER.error("Optional dependency version mismatch for '{}' -> '{}'.",
                            mod.id(), dep.getKey());
                }
            }
        }

        // Invalidity propagates through required dependencies.
        boolean changed;
        do {
            changed = false;
            for (ScriptModMetadata mod : byId.values()) {
                if (!invalid.contains(mod.id()) &&
                        mod.dependencies().keySet().stream().anyMatch(invalid::contains)) {
                    invalid.add(mod.id());
                    changed = true;
                    YpMulti.LOGGER.error("Skipping '{}' because a required dependency is invalid.", mod.id());
                }
            }
        } while (changed);

        List<ScriptModMetadata> ordered = new ArrayList<>();
        Map<String, Integer> state = new HashMap<>(); // 1 = visiting, 2 = complete
        Deque<String> stack = new ArrayDeque<>();
        Set<String> cyclic = new HashSet<>();
        for (ScriptModMetadata mod : byId.values()) {
            if (!invalid.contains(mod.id())) visit(mod, byId, invalid, state, stack, cyclic, ordered);
        }

        if (!cyclic.isEmpty()) {
            invalid.addAll(cyclic);
            YpMulti.LOGGER.error("Dependency cycle detected; affected mods will not load: {}", cyclic);
            // Remove any cycle participants and anything requiring them.
            do {
                changed = false;
                for (ScriptModMetadata mod : byId.values()) {
                    if (!invalid.contains(mod.id()) &&
                            mod.dependencies().keySet().stream().anyMatch(invalid::contains)) {
                        invalid.add(mod.id()); changed = true;
                    }
                }
            } while (changed);
            ordered.clear();
            state.clear();
            for (ScriptModMetadata mod : byId.values())
                if (!invalid.contains(mod.id())) visit(mod, byId, invalid, state, new ArrayDeque<>(), new HashSet<>(), ordered);
        }

        for (String id : invalid) YpMulti.LOGGER.warn("Script mod '{}' will be skipped.", id);
        return List.copyOf(ordered);
    }

    private static void visit(ScriptModMetadata mod, Map<String, ScriptModMetadata> all,
                              Set<String> invalid, Map<String,Integer> state,
                              Deque<String> stack, Set<String> cyclic,
                              List<ScriptModMetadata> output) {
        if (invalid.contains(mod.id()) || state.getOrDefault(mod.id(), 0) == 2) return;
        if (state.getOrDefault(mod.id(), 0) == 1) {
            boolean inCycle = false;
            for (String id : stack) {
                if (id.equals(mod.id())) inCycle = true;
                if (inCycle) cyclic.add(id);
            }
            cyclic.add(mod.id());
            return;
        }
        state.put(mod.id(), 1);
        stack.addLast(mod.id());
        for (String depId : mod.dependencies().keySet()) {
            ScriptModMetadata dep = all.get(depId);
            if (dep != null) visit(dep, all, invalid, state, stack, cyclic, output);
        }
        stack.removeLast();
        state.put(mod.id(), 2);
        if (!cyclic.contains(mod.id())) output.add(mod);
    }

    static boolean matches(String version, String constraint) {
        Version actual = Version.parse(version);
        if (constraint == null || constraint.isBlank() || constraint.equals("*")) return true;
        for (String part : constraint.split("\\s+")) {
            if (part.isBlank()) continue;
            String op;
            if (part.startsWith(">=") || part.startsWith("<=")) op = part.substring(0,2);
            else if (part.startsWith(">") || part.startsWith("<") || part.startsWith("^")) op = part.substring(0,1);
            else op = "=";
            String expectedText = op.equals("=") ? part : part.substring(op.length());
            int cmp = actual.compareTo(Version.parse(expectedText));
            boolean ok = switch (op) {
                case "=" -> cmp == 0;
                case ">" -> cmp > 0;
                case ">=" -> cmp >= 0;
                case "<" -> cmp < 0;
                case "<=" -> cmp <= 0;
                case "^" -> {
                    Version expected = Version.parse(expectedText);
                    yield cmp >= 0 && actual.major == expected.major;
                }
                default -> false;
            };
            if (!ok) return false;
        }
        return true;
    }

    private record Version(int major, int minor, int patch) implements Comparable<Version> {
        static Version parse(String text) {
            String clean = text.trim();
            if (clean.startsWith("v")) clean = clean.substring(1);
            String[] parts = clean.split("\\.", -1);
            try {
                int major = Integer.parseInt(parts[0]);
                int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                int patch = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
                if (parts.length > 3) throw new NumberFormatException();
                return new Version(major, minor, patch);
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("Invalid version or constraint: " + text);
            }
        }
        @Override public int compareTo(Version other) {
            int c = Integer.compare(major, other.major);
            if (c == 0) c = Integer.compare(minor, other.minor);
            if (c == 0) c = Integer.compare(patch, other.patch);
            return c;
        }
    }
}
