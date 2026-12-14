package com.naxai.morphclassic;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class NaxMemoryDatabase extends SQLiteOpenHelper {
    private static final String DB_NAME = "nax_memory.db";
    private static final String KEY_ALIAS = "nax.memory.aes.v1";
    public static final class MemoryItem {
        public final String id, content;
        public final long createdAt;
        MemoryItem(String id, String content, long createdAt) {
            this.id=id; this.content=content; this.createdAt=createdAt;
        }
    }
    public NaxMemoryDatabase(Context context) { super(context, DB_NAME, null, 1); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE memories (id TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX memories_created_at_idx ON memories(created_at DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Keep old encrypted records; add explicit migrations when the schema changes.
    }
    public synchronized String save(String content) throws Exception {
        String id=UUID.randomUUID().toString(); long now=System.currentTimeMillis();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getKey());
        byte[] encrypted=cipher.doFinal(content.getBytes(StandardCharsets.UTF_8));
        ContentValues values=new ContentValues();
        values.put("id",id); values.put("iv",cipher.getIV());
        values.put("ciphertext",encrypted); values.put("created_at",now);
        getWritableDatabase().insertOrThrow("memories",null,values);
        return id;
    }
    public synchronized List<MemoryItem> list(int requestedLimit) throws Exception {
        int limit=Math.max(1,Math.min(requestedLimit,200));
        List<MemoryItem> result=new ArrayList<>();
        Cursor c=getReadableDatabase().query("memories",
            new String[]{"id","iv","ciphertext","created_at"},null,null,null,null,
            "created_at DESC",String.valueOf(limit));
        try {
            while(c.moveToNext()) {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,c.getBlob(1)));
                String value=new String(cipher.doFinal(c.getBlob(2)),StandardCharsets.UTF_8);
                result.add(new MemoryItem(c.getString(0),value,c.getLong(3)));
            }
        } finally { c.close(); }
        return result;
    }
    public synchronized boolean delete(String id) {
        return getWritableDatabase().delete("memories","id=?",new String[]{id})>0;
    }
    private SecretKey getKey() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        if(!store.containsAlias(KEY_ALIAS)) {
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build());
            generator.generateKey();
        }
        return (SecretKey)store.getKey(KEY_ALIAS,null);
    }
}
