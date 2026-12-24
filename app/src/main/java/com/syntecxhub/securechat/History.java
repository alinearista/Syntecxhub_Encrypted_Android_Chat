package com.syntecxhub.securechat;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

/** Local history contains encrypted envelopes only. */
final class History extends SQLiteOpenHelper {
    History(Context context) { super(context, "cipherroom.db", null, 1); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (room TEXT NOT NULL, id TEXT NOT NULL, sequence INTEGER NOT NULL," +
           " nonce TEXT NOT NULL, ciphertext TEXT NOT NULL, PRIMARY KEY(room,id))");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("No migration available.");
    }
    void store(String room, Envelope e) {
        ContentValues values = new ContentValues();
        values.put("room",room); values.put("id",e.id); values.put("sequence",e.sequence);
        values.put("nonce",e.nonce); values.put("ciphertext",e.ciphertext);
        getWritableDatabase().insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }
    List<Envelope> list(String room) {
        List<Envelope> result = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("messages", new String[]{"id","nonce","ciphertext","sequence"},
                "room=?", new String[]{room}, null,null,"sequence ASC, id ASC")) {
            while (c.moveToNext()) result.add(new Envelope(c.getString(0),c.getString(1),c.getString(2),c.getLong(3)));
        }
        return result;
    }
    void clear(String room) { getWritableDatabase().delete("messages","room=?",new String[]{room}); }
}
