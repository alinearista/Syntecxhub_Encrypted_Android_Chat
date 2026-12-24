package com.syntecxhub.securechat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Cross-component test: real AES-GCM ciphertext travels through the Python relay. */
public class RelayCryptoTest {
    static String field(String json,String key) {
        Matcher match=Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if(!match.find()) throw new AssertionError("Missing "+key);
        return match.group(1);
    }
    public static void main(String[] args) throws Exception {
        String room=Crypto.randomRoom(), id=UUID.randomUUID().toString();
        char[] pass="temporary integration test only".toCharArray();
        byte[] alice=Crypto.deriveKey(pass,room), bob=Crypto.deriveKey(pass,room);
        String plaintext="{\"sender\":\"Alice\",\"body\":\"integration secret message\",\"time\":1700000000000}";
        Crypto.Box sealed=Crypto.encrypt(alice,room,id,plaintext);
        String envelope="{\"id\":\""+id+"\",\"nonce\":\""+sealed.nonce+"\",\"ciphertext\":\""+sealed.ciphertext+"\"}";
        URI uri=URI.create(args[0]+"/rooms/"+room+"/messages");
        HttpClient sender=HttpClient.newHttpClient(), receiver=HttpClient.newHttpClient();
        HttpResponse<String> sent=sender.send(HttpRequest.newBuilder(uri).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(envelope)).build(),HttpResponse.BodyHandlers.ofString());
        if(sent.statusCode()!=201) throw new AssertionError("Relay rejected ciphertext");
        HttpResponse<String> received=receiver.send(HttpRequest.newBuilder(URI.create(uri+"?after=0")).GET().build(),
            HttpResponse.BodyHandlers.ofString());
        if(received.statusCode()!=200 || received.body().contains("integration secret message"))
            throw new AssertionError("Unexpected relay response");
        String recovered=Crypto.decrypt(bob,room,field(received.body(),"id"),
             new Crypto.Box(field(received.body(),"nonce"),field(received.body(),"ciphertext")));
        if(!plaintext.equals(recovered)) throw new AssertionError("Decryption mismatch");
        System.out.println("PASS: encrypted end-to-end exchange through real relay (JVM clients)");
    }
}
