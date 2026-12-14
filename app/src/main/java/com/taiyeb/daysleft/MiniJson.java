package com.taiyeb.daysleft;

import java.util.*;

/** A tiny JSON reader (objects -> Map, arrays -> List, numbers -> Double, strings, booleans, null) so the pure-Java host tests need no library. */
final class MiniJson {
    private final String s;
    private int p;
    private MiniJson(String s) { this.s = s; }

    static Object parse(String s) {
        try { MiniJson j = new MiniJson(s); j.ws(); Object v = j.value(); return v; } catch (RuntimeException e) { return null; }
    }

    @SuppressWarnings("unchecked") static Map<String, Object> obj(Object o) { return o instanceof Map ? (Map<String, Object>) o : null; }
    @SuppressWarnings("unchecked") static List<Object> arr(Object o) { return o instanceof List ? (List<Object>) o : null; }
    static String str(Object o) { return o instanceof String ? (String) o : ""; }
    static double num(Object o) { return o instanceof Double ? (Double) o : 0; }
    /** Follows keys (Map) and indexes (Integer) through nested values; null when something is missing. */
    static Object at(Object o, Object... path) {
        for (Object k : path) {
            if (o == null) return null;
            if (k instanceof Integer) { List<Object> a = arr(o); if (a == null || (Integer) k >= a.size()) return null; o = a.get((Integer) k); }
            else { Map<String, Object> m = obj(o); if (m == null) return null; o = m.get((String) k); }
        }
        return o;
    }

    private void ws() { while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++; }

    private Object value() {
        ws();
        char c = s.charAt(p);
        if (c == '{') {
            p++; Map<String, Object> m = new LinkedHashMap<>(); ws();
            if (s.charAt(p) == '}') { p++; return m; }
            while (true) { ws(); String k = string(); ws(); expect(':'); m.put(k, value()); ws(); if (s.charAt(p) == ',') { p++; continue; } expect('}'); return m; }
        }
        if (c == '[') {
            p++; List<Object> a = new ArrayList<>(); ws();
            if (s.charAt(p) == ']') { p++; return a; }
            while (true) { a.add(value()); ws(); if (s.charAt(p) == ',') { p++; continue; } expect(']'); return a; }
        }
        if (c == '"') return string();
        if (s.startsWith("true", p)) { p += 4; return Boolean.TRUE; }
        if (s.startsWith("false", p)) { p += 5; return Boolean.FALSE; }
        if (s.startsWith("null", p)) { p += 4; return null; }
        int q = p;
        while (p < s.length() && "+-0123456789.eE".indexOf(s.charAt(p)) >= 0) p++;
        if (q == p) throw new IllegalStateException("bad json at " + p);
        return Double.parseDouble(s.substring(q, p));
    }

    private void expect(char c) { if (s.charAt(p) != c) throw new IllegalStateException("expected " + c + " at " + p); p++; }

    private String string() {
        expect('"');
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = s.charAt(p++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            char e = s.charAt(p++);
            switch (e) {
                case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break; case 'f': b.append('\f'); break;
                case 'u': b.append((char) Integer.parseInt(s.substring(p, p + 4), 16)); p += 4; break;
                default: b.append(e);
            }
        }
    }

    /** The JSON value that starts at the first '{' or '[' after `marker` in a page (brace matching that respects strings), or null. */
    static Object after(String page, String marker) {
        int i = page.indexOf(marker);
        if (i < 0) return null;
        i += marker.length();
        while (i < page.length() && page.charAt(i) != '{' && page.charAt(i) != '[') { if (page.charAt(i) == ';' || i > page.length()) return null; i++; }
        if (i >= page.length()) return null;
        int depth = 0; boolean str = false;
        for (int j = i; j < page.length(); j++) {
            char c = page.charAt(j);
            if (str) { if (c == '\\') j++; else if (c == '"') str = false; continue; }
            if (c == '"') str = true;
            else if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') { if (--depth == 0) return parse(page.substring(i, j + 1)); }
        }
        return null;
    }
}
