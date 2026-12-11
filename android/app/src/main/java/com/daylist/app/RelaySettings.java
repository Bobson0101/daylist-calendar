package com.daylist.app;

import android.content.Context;
import android.util.Base64;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

public final class RelaySettings {
    public static final String DEFAULT_URL = "https://daylist-relay.example.invalid";
    public static final class Config {
        public final String url;
        public final String deviceSecret;
        public final String bindingId;

        public Config(String url, String deviceSecret, String bindingId) {
            this.url = normalize(url);
            this.deviceSecret = deviceSecret == null ? "" : deviceSecret;
            this.bindingId = bindingId == null ? "" : bindingId;
        }

        public Config bound(String id) { return new Config(url, deviceSecret, id); }

        public void validate() {
            if (url.isEmpty() || !deviceSecret.matches("[A-Za-z0-9_-]{43,100}")) throw new IllegalArgumentException("請先設定綁定服務網址。");
        }
    }

    private RelaySettings() { }

    static String normalize(String value) {
        String cleaned = value == null ? "" : value.trim().replaceAll("/+$", "");
        if (cleaned.isEmpty()) return "";
        try {
            URI uri = new URI(cleaned);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || host.indexOf('.') < 0
                    || host.matches("[0-9.]+") || host.equalsIgnoreCase("localhost") || host.endsWith(".local") || host.endsWith(".internal")
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || !uri.getPath().isEmpty() || uri.getPort() != -1 && uri.getPort() != 443) throw new Exception();
            return cleaned;
        } catch (Exception exception) { throw new IllegalArgumentException("請填完整的 HTTPS 服務網址，例如 https://你的服務.workers.dev，不含路徑。"); }
    }

    public static Config prepare(Context context, String url) {
        Config current = load(context);
        String normalized = normalize(url);
        if (normalized.isEmpty()) throw new IllegalArgumentException("請輸入管理者提供的服務網址。");
        if (!current.bindingId.isEmpty() && !current.url.equals(normalized)) throw new IllegalStateException("請先解除現有綁定，再更換服務網址。");
        if (current.url.equals(normalized) && !current.deviceSecret.isEmpty()) return current;
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        Config created = new Config(normalized, Base64.encodeToString(random, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING), "");
        save(context, created);
        return created;
    }

    public static Config load(Context context) {
        String saved = context.getSharedPreferences("relay_private", Context.MODE_PRIVATE).getString("connection", "");
        if (saved.isEmpty()) return new Config("", "", "");
        try {
            JSONObject envelope = new JSONObject(saved);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, LineSettings.keyProvider.get(), new GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)));
            JSONObject data = new JSONObject(new String(cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP)), StandardCharsets.UTF_8));
            return new Config(data.getString("url"), data.getString("device_secret"), data.optString("binding_id", ""));
        } catch (Exception exception) { throw new IllegalStateException("綁定資料無法讀取，請重新綁定。", exception); }
    }

    public static void save(Context context, Config config) {
        config.validate();
        try {
            JSONObject data = new JSONObject().put("url", config.url).put("device_secret", config.deviceSecret).put("binding_id", config.bindingId);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, LineSettings.keyProvider.get());
            JSONObject envelope = new JSONObject().put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .put("data", Base64.encodeToString(cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP));
            if (!context.getSharedPreferences("relay_private", Context.MODE_PRIVATE).edit().putString("connection", envelope.toString()).commit()) throw new Exception();
        } catch (Exception exception) { throw new IllegalStateException("綁定資料無法安全儲存，請稍後再試。", exception); }
    }

    public static boolean configured(Context context) {
        try { Config config = load(context); config.validate(); return !config.bindingId.isEmpty(); }
        catch (RuntimeException exception) { return false; }
    }

    public static void clear(Context context) {
        context.getSharedPreferences("relay_private", Context.MODE_PRIVATE).edit().clear().apply();
    }
}
