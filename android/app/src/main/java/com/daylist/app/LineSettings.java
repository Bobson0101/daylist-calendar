package com.daylist.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

public final class LineSettings {
    private static final String PREFERENCES = "line_private";
    private static final String ALIAS = "daylist_line_connection";

    interface KeyProvider {
        SecretKey get() throws Exception;
    }

    static KeyProvider keyProvider = LineSettings::androidKey;

    public static final class Config {
        public final String token;
        public final String userId;

        public Config(String token, String userId) {
            this.token = token == null ? "" : token.trim();
            this.userId = userId == null ? "" : userId.trim();
        }

        public void validate() {
            if (token.length() < 20 || token.length() > 4096 || token.chars().anyMatch(c -> c <= 32 || c == 127)) {
                throw new IllegalArgumentException("請輸入完整的 Channel access token，不要加上 Bearer。");
            }
            if (!userId.matches("U[0-9a-fA-F]{32}")) {
                throw new IllegalArgumentException("接收者 User ID 應為 U 開頭加上 32 個英數字，不是 @ 官方帳號 ID。");
            }
        }
    }

    private LineSettings() {
    }

    public static Config load(Context context) {
        String saved = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString("connection", "");
        if (saved.isEmpty()) return new Config("", "");
        try {
            JSONObject envelope = new JSONObject(saved);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keyProvider.get(), new GCMParameterSpec(128,
                    Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)));
            JSONObject data = new JSONObject(new String(cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP)), StandardCharsets.UTF_8));
            return new Config(data.getString("token"), data.getString("user_id"));
        } catch (Exception exception) {
            throw new IllegalStateException("LINE 連線資料無法讀取，請重新輸入設定。", exception);
        }
    }

    public static boolean configured(Context context) {
        try {
            load(context).validate();
            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    public static void save(Context context, Config config) {
        config.validate();
        try {
            JSONObject data = new JSONObject().put("token", config.token).put("user_id", config.userId);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keyProvider.get());
            byte[] encrypted = cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
            JSONObject envelope = new JSONObject().put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP));
            if (!context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putString("connection", envelope.toString()).commit()) {
                throw new IllegalStateException("LINE 設定未能儲存，請再試一次。");
            }
        } catch (Exception exception) {
            throw new IllegalStateException("LINE 設定未能安全儲存，請再試一次。", exception);
        }
    }

    public static void clear(Context context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().clear().apply();
    }

    private static SecretKey androidKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
