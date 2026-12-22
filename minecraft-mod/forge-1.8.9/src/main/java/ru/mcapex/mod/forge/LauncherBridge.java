package ru.mcapex.mod.forge;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

final class LauncherBridge {
    interface Callback { void done(JsonObject data, String error); }
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "apex-social"); t.setDaemon(true); return t; });
    private static final String PORT = System.getenv("APEX_BRIDGE_PORT");
    private static final String TOKEN = System.getenv("APEX_BRIDGE_TOKEN");
    static boolean available() { return PORT != null && PORT.matches("[0-9]{1,5}") && TOKEN != null && TOKEN.matches("[a-f0-9]{64}"); }
    static void request(final String action, final JsonObject args, final Callback callback) {
        if (!available()) { callback.done(null, ApexI18n.tr("Запустите игру через APEX Client")); return; }
        WORKER.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL("http://127.0.0.1:" + PORT + "/rpc").openConnection(Proxy.NO_PROXY);
                connection.setConnectTimeout(2000); connection.setReadTimeout(12000); connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("POST"); connection.setDoOutput(true);
                connection.setRequestProperty("Authorization", "Bearer " + TOKEN);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JsonObject body = new JsonObject(); body.addProperty("action", action); body.add("args", args == null ? new JsonObject() : args);
                try (OutputStream out = connection.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
                int status = connection.getResponseCode();
                InputStream stream = status == 200 ? connection.getInputStream() : connection.getErrorStream();
                if (stream == null) throw new IOException(ApexI18n.tr("Клиент недоступен"));
                JsonObject data;
                try (Reader reader = new InputStreamReader(new BoundedInputStream(stream), "UTF-8")) { data = new JsonParser().parse(reader).getAsJsonObject(); }
                callback.done(status == 200 ? data : null, status == 200 ? null : value(data, "error", ApexI18n.tr("Ошибка запроса")));
            } catch (Exception e) { callback.done(null, ApexI18n.tr("Нет связи с клиентом")); }
            finally { if (connection != null) connection.disconnect(); }
        });
    }
    static String value(JsonObject obj, String key, String fallback) { JsonElement v = obj == null ? null : obj.get(key); return v == null || !v.isJsonPrimitive() ? fallback : v.getAsString(); }
    static JsonArray array(JsonObject obj, String key) { return obj != null && obj.has(key) && obj.get(key).isJsonArray() ? obj.getAsJsonArray(key) : new JsonArray(); }
    private static class BoundedInputStream extends FilterInputStream {
        private int remaining = 2 * 1024 * 1024;
        BoundedInputStream(InputStream in) { super(in); }
        public int read() throws IOException { if (--remaining < 0) throw new IOException("Response too large"); return super.read(); }
        public int read(byte[] b, int off, int len) throws IOException { if (remaining <= 0) throw new IOException("Response too large"); int n = super.read(b, off, Math.min(len, remaining)); if (n > 0) remaining -= n; return n; }
    }
}
