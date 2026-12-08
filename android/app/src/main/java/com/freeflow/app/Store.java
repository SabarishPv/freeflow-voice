package com.freeflow.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Settings (SharedPreferences), the Groq key (encrypted with Android Keystore) and text-only history. */
final class Store {
    private static final String KEY_ALIAS = "freeflow_groq";
    private static final int MAX_HISTORY = 500;

    private final SharedPreferences p;
    private final File historyFile;

    Store(Context c) {
        p = c.getSharedPreferences("freeflow", Context.MODE_PRIVATE);
        historyFile = new File(c.getFilesDir(), "history.json");
    }

    // ---- simple settings ----
    String sttModel() { return p.getString("stt", "whisper-large-v3-turbo"); }
    String llmModel() { return p.getString("llm", "llama-3.3-70b-versatile"); }
    String language() { return p.getString("lang", "auto"); }
    String style() { return p.getString("style", "auto"); }
    boolean aiCleanup() { return p.getBoolean("ai", true); }
    boolean keepHistory() { return p.getBoolean("hist", true); }

    void put(String k, String v) { p.edit().putString(k, v).apply(); }
    void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }

    boolean onboarded() { return p.getBoolean("onboarded", false); }

    // ---- usage stats (kept even when history is off; numbers only) ----
    long statWords() { return p.getLong("sw", 0); }
    long statSessions() { return p.getLong("ss", 0); }
    double statSeconds() { return p.getFloat("sec", 0f); }
    void recordStats(String text, double seconds) {
        int words = text.trim().isEmpty() ? 0 : text.trim().split("\\s+").length;
        p.edit().putLong("sw", statWords() + words).putLong("ss", statSessions() + 1)
                .putFloat("sec", (float) (statSeconds() + seconds)).apply();
    }

    void setDictionary(List<String> words) { put("dict", String.join("\n", words)); }

    void setSnippets(Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append(" = ").append(e.getValue().replace("\n", "\\n"));
        }
        put("snip", sb.toString());
    }

    /** One term per line. */
    String dictionaryRaw() { return p.getString("dict", ""); }
    List<String> dictionary() {
        List<String> out = new ArrayList<>();
        for (String l : dictionaryRaw().split("\n")) { l = l.trim(); if (!l.isEmpty()) out.add(l); }
        return out;
    }

    /** "trigger = expansion" per line. */
    String snippetsRaw() { return p.getString("snip", ""); }
    Map<String, String> snippets() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String l : snippetsRaw().split("\n")) {
            int i = l.indexOf('=');
            if (i <= 0) continue;
            String k = l.substring(0, i).trim(), v = l.substring(i + 1).trim().replace("\\n", "\n");
            if (!k.isEmpty() && !v.isEmpty()) m.put(k, v);
        }
        return m;
    }

    // ---- Groq API key, encrypted at rest ----
    void setApiKey(String key) {
        if (key == null || key.isEmpty()) { p.edit().remove("k").remove("kiv").apply(); return; }
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, secretKey());
            byte[] enc = c.doFinal(key.getBytes(StandardCharsets.UTF_8));
            p.edit().putString("k", Base64.encodeToString(enc, Base64.NO_WRAP))
                    .putString("kiv", Base64.encodeToString(c.getIV(), Base64.NO_WRAP)).apply();
        } catch (Exception e) {
            throw new RuntimeException("Could not store key", e);
        }
    }

    String apiKey() {
        String enc = p.getString("k", null), iv = p.getString("kiv", null);
        if (enc == null || iv == null) return "";
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(enc, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static SecretKey secretKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return g.generateKey();
    }

    // ---- history (text only, never audio) ----
    synchronized JSONArray history() {
        try {
            if (!historyFile.exists()) return new JSONArray();
            return new JSONArray(new String(Files.readAllBytes(historyFile.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    synchronized void addHistory(String text, String app, double seconds) {
        if (text.isEmpty()) return;
        recordStats(text, seconds);
        if (!keepHistory()) return;
        try {
            JSONArray old = history();
            JSONArray out = new JSONArray();
            out.put(new JSONObject().put("t", System.currentTimeMillis()).put("text", text)
                    .put("app", app == null ? "" : app).put("sec", seconds));
            for (int i = 0; i < old.length() && i < MAX_HISTORY - 1; i++) out.put(old.get(i));
            write(out);
        } catch (Exception ignored) { }
    }

    synchronized void deleteHistory(int index) {
        JSONArray h = history();
        h.remove(index);
        write(h);
    }

    synchronized void clearHistory() { historyFile.delete(); }

    private void write(JSONArray a) {
        File tmp = new File(historyFile.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(a.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { return; }
        tmp.renameTo(historyFile);
    }
}
