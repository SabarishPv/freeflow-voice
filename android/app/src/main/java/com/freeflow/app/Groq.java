package com.freeflow.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Minimal Groq client on HttpURLConnection (no OkHttp, keeps the APK small). */
final class Groq {
    private static final String BASE = "https://api.groq.com/openai/v1/";

    static final class GroqException extends IOException {
        GroqException(String m) { super(m); }
    }

    static String transcribe(String key, String model, byte[] wav, String language, String prompt) throws IOException {
        String boundary = "ff" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream(wav.length + 1024);
        writeFile(body, boundary, "file", "audio.wav", "audio/wav", wav);
        writeField(body, boundary, "model", model);
        writeField(body, boundary, "response_format", "json");
        writeField(body, boundary, "temperature", "0");
        if (language != null && !language.equals("auto")) writeField(body, boundary, "language", language);
        if (prompt != null && !prompt.isEmpty()) writeField(body, boundary, "prompt", prompt.length() > 800 ? prompt.substring(0, 800) : prompt);
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        byte[] bytes = body.toByteArray();
        body.reset();
        try {
            JSONObject j = new JSONObject(request("audio/transcriptions", key,
                    "multipart/form-data; boundary=" + boundary, bytes, 60000));
            return j.optString("text", "").trim();
        } catch (org.json.JSONException e) {
            throw new GroqException("Bad STT response");
        } finally {
            java.util.Arrays.fill(bytes, (byte) 0); // wipe the audio copy
        }
    }

    static String chat(String key, String model, String system, String user) throws IOException {
        try {
            JSONObject req = new JSONObject()
                    .put("model", model)
                    .put("temperature", 0)
                    .put("max_tokens", 2048)
                    .put("messages", new JSONArray()
                            .put(new JSONObject().put("role", "system").put("content", system))
                            .put(new JSONObject().put("role", "user").put("content", user)));
            String res = request("chat/completions", key, "application/json",
                    req.toString().getBytes(StandardCharsets.UTF_8), 30000);
            String out = new JSONObject(res).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").optString("content", "");
            return out.replaceAll("(?s)<think>.*?</think>", "").trim();
        } catch (org.json.JSONException e) {
            throw new GroqException("Bad LLM response");
        }
    }

    static List<String> models(String key) throws IOException {
        try {
            JSONArray data = new JSONObject(request("models", key, null, null, 15000)).getJSONArray("data");
            List<String> ids = new ArrayList<>();
            for (int i = 0; i < data.length(); i++) ids.add(data.getJSONObject(i).getString("id"));
            Collections.sort(ids);
            return ids;
        } catch (org.json.JSONException e) {
            throw new GroqException("Bad models response");
        }
    }

    private static String request(String path, String key, String contentType, byte[] body, int timeout) throws IOException {
        if (key == null || key.isEmpty()) throw new GroqException("Add your Groq API key in the FreeFlow app");
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(timeout);
        c.setRequestProperty("Authorization", "Bearer " + key);
        if (body != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", contentType);
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream os = c.getOutputStream()) { os.write(body); }
        }
        int code = c.getResponseCode();
        String text = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        if (code != 200) throw new GroqException("Groq " + code + ": " + errorMessage(text));
        return text;
    }

    private static String errorMessage(String body) {
        try { return new JSONObject(body).getJSONObject("error").getString("message"); }
        catch (Exception e) { return body.length() > 200 ? body.substring(0, 200) : body; }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    private static void writeField(ByteArrayOutputStream o, String b, String name, String value) throws IOException {
        o.write(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8));
    }

    private static void writeFile(ByteArrayOutputStream o, String b, String name, String file, String mime, byte[] data) throws IOException {
        o.write(("--" + b + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + file
                + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        o.write(data);
        o.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }
}
