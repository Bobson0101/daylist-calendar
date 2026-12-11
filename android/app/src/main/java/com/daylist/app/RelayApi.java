package com.daylist.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class RelayApi {
    interface Transport {
        LineApi.Response request(String method, RelaySettings.Config config, String path, String body) throws Exception;
    }
    static Transport transport = RelayApi::https;

    private RelayApi() { }

    public static JSONObject call(String method, RelaySettings.Config config, String path, JSONObject body) {
        try {
            config.validate();
            LineApi.Response response = transport.request(method, config, path, body == null ? "" : body.toString());
            JSONObject result = new JSONObject(response.body);
            if (response.status < 200 || response.status >= 300) throw new IllegalStateException(result.optString("message", "服務尚未完成設定，請稍後再試。"));
            return result;
        } catch (RuntimeException exception) { throw exception; }
        catch (Exception exception) { throw new IllegalStateException("無法連線綁定服務，請確認網址、手機網路及管理者是否已啟用。", exception); }
    }

    public static LineApi.Result push(RelaySettings.Config config, String text, String key) {
        try {
            config.validate();
            JSONObject body = new JSONObject().put("binding_id", config.bindingId).put("text", text).put("retry_key", key);
            LineApi.Response response = transport.request("POST", config, "/push", body.toString());
            JSONObject result = new JSONObject(response.body);
            boolean accepted = response.status == 200 && result.optBoolean("accepted", false);
            return new LineApi.Result(accepted, !accepted && result.optBoolean("retryable", response.status >= 500), result.optString("message", "服務尚未接受提醒。"));
        } catch (IllegalArgumentException exception) { return new LineApi.Result(false, false, exception.getMessage()); }
        catch (Exception exception) { return new LineApi.Result(false, true, "綁定服務暫時無法連線，將稍後重試。"); }
    }

    static String target(RelaySettings.Config config) {
        return "relay:" + config.url + ":" + config.bindingId;
    }

    private static LineApi.Response https(String method, RelaySettings.Config config, String path, String body) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(config.url + path).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Authorization", "Bearer " + config.deviceSecret);
        try {
            if (method.equals("POST")) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (java.io.OutputStream output = connection.getOutputStream()) { output.write(bytes); }
            }
            int status = connection.getResponseCode();
            InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (input != null) try (InputStream stream = input) {
                byte[] buffer = new byte[2048]; int count;
                while ((count = stream.read(buffer)) >= 0) {
                    if (output.size() + count > 16384) throw new java.io.IOException("Response too large");
                    output.write(buffer, 0, count);
                }
            }
            return new LineApi.Response(status, output.toString(StandardCharsets.UTF_8.name()), "");
        } finally { connection.disconnect(); }
    }
}
