package com.syntecxhub.securechat;

import java.net.HttpURLConnection;
import java.net.URL;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class RelayClient {
    private final String base;
    RelayClient(String base) { this.base = base.replaceAll("/+$", ""); }
    private JSONObject request(String path, JSONObject body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(base + path).openConnection();
        connection.setConnectTimeout(5000); connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (body != null) {
                connection.setRequestMethod("POST"); connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("Relay HTTP " + status);
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int n;
                while ((n = in.read(buffer)) != -1) {
                    out.write(buffer,0,n);
                    if (out.size() > 5_000_000) throw new IOException("Relay response too large");
                }
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally { connection.disconnect(); }
    }
    void check() throws Exception { if (!request("/health", null).optBoolean("ok")) throw new IOException("Invalid relay."); }
    Envelope send(String room, Envelope e) throws Exception {
        JSONObject response = request("/rooms/" + room + "/messages",e.json());
        return new Envelope(e.id,e.nonce,e.ciphertext,response.getLong("sequence"));
    }
    List<Envelope> receive(String room, long after) throws Exception {
        JSONArray messages = request("/rooms/" + room + "/messages?after=" + after,null).getJSONArray("messages");
        List<Envelope> list = new ArrayList<>();
        for (int i=0;i<messages.length();i++) list.add(Envelope.parse(messages.getJSONObject(i)));
        return list;
    }
}
