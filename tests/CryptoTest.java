package com.syntecxhub.securechat;

import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

public class CryptoTest {
    static int tests;
    static void check(boolean result, String label) {
        if(!result) throw new AssertionError(label);
        tests++; System.out.println("PASS: "+label);
    }
    interface Action { void run() throws Exception; }
    static void rejects(Action action, String label) throws Exception {
        try { action.run(); } catch(java.security.GeneralSecurityException | IllegalArgumentException expected) {
            check(true,label);return;
        }
        throw new AssertionError("Accepted invalid data: "+label);
    }
    public static void main(String[] args) throws Exception {
        String room="test_room_code_123456", id=UUID.randomUUID().toString();
        char[] secret="local test passphrase only".toCharArray();
        byte[] key=Crypto.deriveKey(secret,room);
        byte[] peer=Crypto.deriveKey(secret,room);
        byte[] wrong=Crypto.deriveKey("another test passphrase".toCharArray(),room);
        byte[] otherRoom=Crypto.deriveKey(secret,"other_room_code_12345");
        check(key.length==32,"256-bit key");
        check(Arrays.equals(key,peer),"two participants derive same key");
        check(!Arrays.equals(key,wrong),"distinct passphrase");
        check(!Arrays.equals(key,otherRoom),"room-separated key");
        String plain="Hello, encrypted chat! ñ 😀";
        Crypto.Box box=Crypto.encrypt(key,room,id,plain);
        check(plain.equals(Crypto.decrypt(peer,room,id,box)),"UTF-8 round trip across peers");
        check(!box.ciphertext.contains(plain),"opaque encoded output");
        Crypto.Box second=Crypto.encrypt(key,room,id,plain);
        check(!box.nonce.equals(second.nonce) && !box.ciphertext.equals(second.ciphertext),"fresh nonce and ciphertext");
        byte[] touched=Base64.getDecoder().decode(box.ciphertext);touched[0]^=1;
        Crypto.Box tampered=new Crypto.Box(box.nonce,Base64.getEncoder().encodeToString(touched));
        rejects(()->Crypto.decrypt(key,room,id,tampered),"tamper detection");
        rejects(()->Crypto.decrypt(wrong,room,id,box),"wrong passphrase rejected");
        rejects(()->Crypto.decrypt(key,room,UUID.randomUUID().toString(),box),"message ID authenticated");
        rejects(()->Crypto.decrypt(key,"other_room_code_12345",id,box),"room authenticated");
        rejects(()->Crypto.deriveKey("short".toCharArray(),room),"short passphrase rejected");
        check(Crypto.randomRoom().matches("[A-Za-z0-9_-]{16,64}"),"generated room format");
        Arrays.fill(secret,'\0'); Arrays.fill(key,(byte)0); Arrays.fill(peer,(byte)0);
        Arrays.fill(wrong,(byte)0); Arrays.fill(otherRoom,(byte)0);
        System.out.println(tests+" checks passed.");
    }
}
