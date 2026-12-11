package com.daylist.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

public final class LineApi {
    public static final class Result {
        public final boolean accepted;
        public final boolean retryable;
        public final String message;

        Result(boolean accepted, boolean retryable, String message) {
            this.accepted = accepted;
            this.retryable = retryable;
            this.message = message;
        }
    }

    static final class Response {
        final int status;
        final String body;
        final String acceptedRequest;

        Response(int status, String body, String acceptedRequest) {
            this.status = status;
            this.body = body;
            this.acceptedRequest = acceptedRequest == null ? "" : acceptedRequest;
        }
    }

    interface Transport {
        Response request(String method, String path, String token, String body, String retryKey) throws Exception;
    }

    static Transport transport = LineApi::https;

    private LineApi() {
    }

    public static Result verify(LineSettings.Config config) {
        try {
            config.validate();
            Response bot = transport.request("GET", "/v2/bot/info", config.token, "", "");
            if (bot.status != 200) return classify(bot);
            Response user = transport.request("GET", "/v2/bot/profile/" + config.userId, config.token, "", "");
            if (user.status != 200) return new Result(false, false, "請確認 User ID，並先將這個官方帳號加入 LINE 好友。");
            return new Result(true, false, "已確認官方帳號：" + new JSONObject(bot.body).optString("displayName", "LINE 帳號") + "。請按儲存套用。");
        } catch (IllegalArgumentException exception) {
            return new Result(false, false, exception.getMessage());
        } catch (Exception exception) {
            return new Result(false, true, "暫時無法連線 LINE，請確認手機網路。");
        }
    }

    public static Result push(LineSettings.Config config, String text, String retryKey) {
        try {
            config.validate();
            JSONObject message = new JSONObject().put("type", "text").put("text", text);
            JSONObject payload = new JSONObject().put("to", config.userId).put("messages", new JSONArray().put(message));
            Response response = transport.request("POST", "/v2/bot/message/push", config.token, payload.toString(), retryKey);
            if (response.status == 200 || response.status == 409 && !response.acceptedRequest.isEmpty()) {
                return new Result(true, false, "LINE 已接受傳送請求，請到 LINE 查看訊息。");
            }
            return classify(response);
        } catch (IllegalArgumentException exception) {
            return new Result(false, false, exception.getMessage());
        } catch (Exception exception) {
            return new Result(false, true, "手機網路暫時無法傳送 LINE，將稍後重試。");
        }
    }

    public static String message(Task task) {
        return "🔔 日常清單提醒\n" + task.title + "\n開始："
                + task.startAt().format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"))
                + "\n提前：" + task.lineMinutes + " 分鐘"
                + (task.note.isEmpty() ? "" : "\n\n" + task.note);
    }

    static String targetHash(String userId) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(userId.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder();
            for (byte value : hash) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return result.toString();
        } catch (java.security.NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }

    private static Result classify(Response response) {
        if (response.status == 401) return new Result(false, false, "LINE Token 無效或已失效，請重新設定。");
        if (response.status == 400 || response.status == 404) return new Result(false, false, "LINE 接收者或訊息設定有誤，請檢查連線資料。");
        if (response.status == 403) return new Result(false, false, "此 LINE 官方帳號目前無法推播訊息。");
        if (response.status == 429) {
            boolean quota = response.body.toLowerCase(java.util.Locale.ROOT).contains("monthly");
            return new Result(false, !quota, quota ? "LINE 本月訊息額度已用完。" : "LINE 傳送頻率受限，將稍後重試。");
        }
        return new Result(false, response.status >= 500, "LINE 尚未接受訊息，狀態碼 " + response.status + "。");
    }

    private static Response https(String method, String path, String token, String body, String retryKey) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL("https://api.line.me" + path).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(7000);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        if (!retryKey.isEmpty()) connection.setRequestProperty("X-Line-Retry-Key", retryKey);
        try {
            if (method.equals("POST")) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (java.io.OutputStream stream = connection.getOutputStream()) { stream.write(bytes); }
            }
            int status = connection.getResponseCode();
            InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            if (input != null) {
                try (InputStream stream = input) {
                    byte[] buffer = new byte[2048];
                    int count;
                    while ((count = stream.read(buffer)) >= 0 && result.size() < 16384) result.write(buffer, 0, count);
                }
            }
            return new Response(status, result.toString(StandardCharsets.UTF_8.name()), connection.getHeaderField("x-line-accepted-request-id"));
        } finally {
            connection.disconnect();
        }
    }
}
