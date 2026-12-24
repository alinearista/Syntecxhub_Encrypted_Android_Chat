package com.syntecxhub.securechat;
import org.json.JSONObject;

final class Envelope {
    final String id, nonce, ciphertext;
    final long sequence;
    Envelope(String id, String nonce, String ciphertext, long sequence) {
        this.id = id; this.nonce = nonce; this.ciphertext = ciphertext; this.sequence = sequence;
    }
    JSONObject json() throws Exception {
        return new JSONObject().put("id", id).put("nonce", nonce).put("ciphertext", ciphertext);
    }
    static Envelope parse(JSONObject value) throws Exception {
        return new Envelope(value.getString("id"), value.getString("nonce"),
                value.getString("ciphertext"), value.getLong("sequence"));
    }
}
