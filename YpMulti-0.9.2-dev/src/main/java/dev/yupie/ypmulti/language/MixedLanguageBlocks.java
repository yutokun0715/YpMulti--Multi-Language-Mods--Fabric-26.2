package dev.yupie.ypmulti.language;

/** Extracts cross-language blocks without interpreting braces inside strings or comments. */
public final class MixedLanguageBlocks {
    private MixedLanguageBlocks() {}

    public static String replace(String source, String keyword, String functionName) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (c == '"' || c == '\'') {
                int end = quotedEnd(source, i, c);
                out.append(source, i, end);
                i = end;
                continue;
            }
            if (c == '/' && i + 1 < source.length() && source.charAt(i + 1) == '/') {
                int end = source.indexOf('\n', i);
                if (end < 0) end = source.length();
                out.append(source, i, end);
                i = end;
                continue;
            }
            if (c == '/' && i + 1 < source.length() && source.charAt(i + 1) == '*') {
                int end = source.indexOf("*/", i + 2);
                end = end < 0 ? source.length() : end + 2;
                out.append(source, i, end);
                i = end;
                continue;
            }
            if (Character.isJavaIdentifierStart(c) || c > 127) {
                int start = i++;
                while (i < source.length() &&
                        (Character.isJavaIdentifierPart(source.charAt(i)) || source.charAt(i) > 127)) i++;
                String word = source.substring(start, i);
                int brace = i;
                while (brace < source.length() && Character.isWhitespace(source.charAt(brace))) brace++;
                if (word.equals(keyword) && brace < source.length() && source.charAt(brace) == '{') {
                    int end = balancedEnd(source, brace);
                    if (end > 0) {
                        String body = source.substring(brace + 1, end - 1);
                        out.append(functionName).append("(\"").append(escape(body)).append("\");");
                        i = end;
                        continue;
                    }
                }
                out.append(word);
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    private static int quotedEnd(String s, int start, char quote) {
        int i = start + 1;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '\\' && i < s.length()) i++;
            else if (c == quote) break;
        }
        return i;
    }

    private static int balancedEnd(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length();) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') { i = quotedEnd(s, i, c); continue; }
            if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                int n = s.indexOf('\n', i); i = n < 0 ? s.length() : n + 1; continue;
            }
            if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                int n = s.indexOf("*/", i + 2); i = n < 0 ? s.length() : n + 2; continue;
            }
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i + 1;
            i++;
        }
        return -1;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", "\\r").replace("\n", "\\n");
    }
}
