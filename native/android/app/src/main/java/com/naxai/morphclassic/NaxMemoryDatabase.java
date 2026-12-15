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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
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
    public NaxMemoryDatabase(Context context) { super(context, DB_NAME, null, 6); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE memories (id TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX memories_created_at_idx ON memories(created_at DESC)");
        db.execSQL("CREATE TABLE chat_history (id TEXT PRIMARY KEY, role TEXT NOT NULL, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX chat_history_created_at_idx ON chat_history(created_at DESC)");
        db.execSQL("CREATE TABLE secure_secrets (name TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE task_records (id TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX task_records_updated_at_idx ON task_records(updated_at DESC)");
        db.execSQL("CREATE TABLE documents (id TEXT PRIMARY KEY, name TEXT NOT NULL, mime_type TEXT NOT NULL, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX documents_created_at_idx ON documents(created_at DESC)");
        db.execSQL("CREATE TABLE reminder_records (id TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX reminder_records_updated_at_idx ON reminder_records(updated_at DESC)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS chat_history (id TEXT PRIMARY KEY, role TEXT NOT NULL, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS chat_history_created_at_idx ON chat_history(created_at DESC)");
        }
        if (oldVersion < 3) {
            db.execSQL("CREATE TABLE IF NOT EXISTS secure_secrets (name TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, updated_at INTEGER NOT NULL)");
        }
        if (oldVersion < 4) {
            db.execSQL("CREATE TABLE IF NOT EXISTS task_records (id TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS task_records_updated_at_idx ON task_records(updated_at DESC)");
        }
        if (oldVersion < 5) {
            db.execSQL("CREATE TABLE IF NOT EXISTS documents (id TEXT PRIMARY KEY, name TEXT NOT NULL, mime_type TEXT NOT NULL, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS documents_created_at_idx ON documents(created_at DESC)");
        }
        if (oldVersion < 6) {
            db.execSQL("CREATE TABLE IF NOT EXISTS reminder_records (id TEXT PRIMARY KEY, iv BLOB NOT NULL, ciphertext BLOB NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX IF NOT EXISTS reminder_records_updated_at_idx ON reminder_records(updated_at DESC)");
        }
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

    public static final class TaskItem {
        public final String id, payload;
        public final long createdAt, updatedAt;
        TaskItem(String id,String payload,long createdAt,long updatedAt) {
            this.id=id; this.payload=payload; this.createdAt=createdAt; this.updatedAt=updatedAt;
        }
    }
    public synchronized void saveTaskRecord(String id,String payload,long createdAt) throws Exception {
        if(id==null || id.trim().isEmpty() || id.length()>100 || payload==null || payload.length()>6000)
            throw new IllegalArgumentException("Invalid task record.");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,getKey());
        byte[] encrypted=cipher.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        long now=System.currentTimeMillis();
        ContentValues values=new ContentValues();
        values.put("id",id); values.put("iv",cipher.getIV()); values.put("ciphertext",encrypted);
        values.put("created_at",createdAt>0?createdAt:now); values.put("updated_at",now);
        SQLiteDatabase database=getWritableDatabase();
        database.insertWithOnConflict("task_records",null,values,SQLiteDatabase.CONFLICT_REPLACE);
        database.execSQL("DELETE FROM task_records WHERE id NOT IN (SELECT id FROM task_records ORDER BY updated_at DESC LIMIT 100)");
    }
    public synchronized List<TaskItem> listTaskRecords(int requestedLimit) throws Exception {
        int limit=Math.max(1,Math.min(requestedLimit,100));
        List<TaskItem> result=new ArrayList<>();
        Cursor cursor=getReadableDatabase().query("task_records",
            new String[]{"id","iv","ciphertext","created_at","updated_at"},null,null,null,null,
            "updated_at DESC",String.valueOf(limit));
        try {
            while(cursor.moveToNext()) {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,cursor.getBlob(1)));
                String payload=new String(cipher.doFinal(cursor.getBlob(2)),StandardCharsets.UTF_8);
                result.add(new TaskItem(cursor.getString(0),payload,cursor.getLong(3),cursor.getLong(4)));
            }
        } finally { cursor.close(); }
        return result;
    }
    public synchronized void clearTaskRecords() {
        getWritableDatabase().delete("task_records",null,null);
    }

    public static final class DocumentItem {
        public final String id,name,mimeType;
        public final long createdAt;
        DocumentItem(String id,String name,String mimeType,long createdAt) {
            this.id=id; this.name=name; this.mimeType=mimeType; this.createdAt=createdAt;
        }
    }

    public synchronized String saveDocument(String name,String mimeType,String content) throws Exception {
        if(name==null || name.trim().isEmpty() || name.length()>255
            || mimeType==null || mimeType.length()>120
            || content==null || content.length()>8500) {
            throw new IllegalArgumentException("Document metadata or text content is invalid.");
        }
        String id=UUID.randomUUID().toString();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,getKey());
        byte[] encrypted=cipher.doFinal(content.getBytes(StandardCharsets.UTF_8));
        ContentValues values=new ContentValues();
        values.put("id",id); values.put("name",name.trim());
        values.put("mime_type",mimeType); values.put("iv",cipher.getIV());
        values.put("ciphertext",encrypted); values.put("created_at",System.currentTimeMillis());
        SQLiteDatabase database=getWritableDatabase();
        database.insertOrThrow("documents",null,values);
        database.execSQL("DELETE FROM documents WHERE id NOT IN (SELECT id FROM documents ORDER BY created_at DESC LIMIT 100)");
        return id;
    }

    public synchronized List<DocumentItem> listDocuments(int requestedLimit) {
        int limit=Math.max(1,Math.min(requestedLimit,100));
        List<DocumentItem> result=new ArrayList<>();
        Cursor cursor=getReadableDatabase().query("documents",
            new String[]{"id","name","mime_type","created_at"},null,null,null,null,
            "created_at DESC",String.valueOf(limit));
        try {
            while(cursor.moveToNext()) result.add(new DocumentItem(
                cursor.getString(0),cursor.getString(1),cursor.getString(2),cursor.getLong(3)));
        } finally { cursor.close(); }
        return result;
    }

    public synchronized String readDocument(String id) throws Exception {
        Cursor cursor=getReadableDatabase().query("documents",
            new String[]{"iv","ciphertext"},"id=?",new String[]{id},null,null,null,"1");
        try {
            if(!cursor.moveToFirst()) return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,cursor.getBlob(0)));
            return new String(cipher.doFinal(cursor.getBlob(1)),StandardCharsets.UTF_8);
        } finally { cursor.close(); }
    }

    public synchronized boolean deleteDocument(String id) {
        return getWritableDatabase().delete("documents","id=?",new String[]{id})>0;
    }

    public synchronized int clearDocuments() {
        return getWritableDatabase().delete("documents",null,null);
    }

    public static final class ReminderItem {
        public final String id,payload;
        public final long createdAt,updatedAt;
        ReminderItem(String id,String payload,long createdAt,long updatedAt) {
            this.id=id; this.payload=payload; this.createdAt=createdAt; this.updatedAt=updatedAt;
        }
    }

    public synchronized void saveReminderRecord(String id,String payload) throws Exception {
        if(id==null || !id.matches("[A-Za-z0-9._-]{8,100}") || payload==null || payload.length()>2000)
            throw new IllegalArgumentException("Invalid reminder record.");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,getKey());
        byte[] encrypted=cipher.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        long now=System.currentTimeMillis();
        ContentValues values=new ContentValues();
        values.put("id",id); values.put("iv",cipher.getIV()); values.put("ciphertext",encrypted);
        values.put("created_at",now); values.put("updated_at",now);
        SQLiteDatabase database=getWritableDatabase();
        database.insertWithOnConflict("reminder_records",null,values,SQLiteDatabase.CONFLICT_REPLACE);
        database.execSQL("DELETE FROM reminder_records WHERE id NOT IN (SELECT id FROM reminder_records ORDER BY updated_at DESC LIMIT 200)");
    }

    public synchronized String readReminderRecord(String id) throws Exception {
        if(id==null || !id.matches("[A-Za-z0-9._-]{8,100}")) return null;
        Cursor cursor=getReadableDatabase().query("reminder_records",
            new String[]{"iv","ciphertext"},"id=?",new String[]{id},null,null,null,"1");
        try {
            if(!cursor.moveToFirst()) return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,cursor.getBlob(0)));
            return new String(cipher.doFinal(cursor.getBlob(1)),StandardCharsets.UTF_8);
        } finally { cursor.close(); }
    }
    public synchronized List<ReminderItem> listReminderRecords(int requestedLimit) throws Exception {
        int limit=Math.max(1,Math.min(requestedLimit,200));
        List<ReminderItem> result=new ArrayList<>();
        Cursor cursor=getReadableDatabase().query("reminder_records",
            new String[]{"id","iv","ciphertext","created_at","updated_at"},null,null,null,null,
            "updated_at DESC",String.valueOf(limit));
        try {
            while(cursor.moveToNext()) {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,cursor.getBlob(1)));
                String payload=new String(cipher.doFinal(cursor.getBlob(2)),StandardCharsets.UTF_8);
                result.add(new ReminderItem(cursor.getString(0),payload,cursor.getLong(3),cursor.getLong(4)));
            }
        } finally { cursor.close(); }
        return result;
    }

    public synchronized boolean deleteReminderRecord(String id) {
        return getWritableDatabase().delete("reminder_records","id=?",new String[]{id})>0;
    }

    public synchronized int clearReminderRecords() {
        return getWritableDatabase().delete("reminder_records",null,null);
    }

    public synchronized void saveSecret(String name, String value) throws Exception {
        if(name==null || name.trim().isEmpty() || name.length()>80 || value==null || value.length()>4096)
            throw new IllegalArgumentException("Invalid secure secret.");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,getKey());
        byte[] encrypted=cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        ContentValues values=new ContentValues();
        values.put("name",name); values.put("iv",cipher.getIV());
        values.put("ciphertext",encrypted); values.put("updated_at",System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("secure_secrets",null,values,SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized String readSecret(String name) throws Exception {
        Cursor cursor=getReadableDatabase().query("secure_secrets",
            new String[]{"iv","ciphertext"},"name=?",new String[]{name},null,null,null,"1");
        try {
            if(!cursor.moveToFirst()) return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,cursor.getBlob(0)));
            return new String(cipher.doFinal(cursor.getBlob(1)),StandardCharsets.UTF_8);
        } finally { cursor.close(); }
    }

    public synchronized boolean deleteSecret(String name) {
        return getWritableDatabase().delete("secure_secrets","name=?",new String[]{name})>0;
    }

    public synchronized String saveChatMessage(String role, String content) throws Exception {
        if (!"user".equals(role) && !"assistant".equals(role)) throw new IllegalArgumentException("Invalid chat role.");
        if (content == null || content.trim().isEmpty() || content.length() > 12000) throw new IllegalArgumentException("Invalid chat message.");
        String id=UUID.randomUUID().toString();
        long now=System.currentTimeMillis();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,getKey());
        byte[] encrypted=cipher.doFinal(content.getBytes(StandardCharsets.UTF_8));
        ContentValues values=new ContentValues();
        values.put("id",id); values.put("role",role);
        values.put("iv",cipher.getIV()); values.put("ciphertext",encrypted); values.put("created_at",now);
        SQLiteDatabase db=getWritableDatabase();
        db.insertOrThrow("chat_history",null,values);
        db.execSQL("DELETE FROM chat_history WHERE id NOT IN (SELECT id FROM chat_history ORDER BY created_at DESC LIMIT 200)");
        return id;
    }

    public synchronized List<ChatItem> listChatMessages(int requestedLimit) throws Exception {
        int limit=Math.max(1,Math.min(requestedLimit,200));
        List<ChatItem> result=new ArrayList<>();
        Cursor cursor=getReadableDatabase().query("chat_history",
            new String[]{"id","role","iv","ciphertext","created_at"},null,null,null,null,
            "created_at DESC",String.valueOf(limit));
        try {
            while(cursor.moveToNext()) {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,getKey(),new GCMParameterSpec(128,cursor.getBlob(2)));
                String content=new String(cipher.doFinal(cursor.getBlob(3)),StandardCharsets.UTF_8);
                result.add(new ChatItem(cursor.getString(0),cursor.getString(1),content,cursor.getLong(4)));
            }
        } finally { cursor.close(); }
        Collections.reverse(result);
        return result;
    }

    public synchronized void clearChatMessages() {
        getWritableDatabase().delete("chat_history",null,null);
    }

    public static final class ChatItem {
        public final String id, role, content;
        public final long createdAt;
        ChatItem(String id,String role,String content,long createdAt) {
            this.id=id; this.role=role; this.content=content; this.createdAt=createdAt;
        }
    }

    public synchronized List<MemoryItem> search(String query, int requestedLimit) throws Exception {
        int limit=Math.max(1,Math.min(requestedLimit,20));
        Set<String> terms=new HashSet<>();
        for(String word:query.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if(word.length()>=2) terms.add(word);
        }
        if(terms.isEmpty()) return new ArrayList<>();
        List<MemoryItem> candidates=list(200);
        List<MemoryScore> scored=new ArrayList<>();
        for(MemoryItem item:candidates) {
            String lower=item.content.toLowerCase(java.util.Locale.ROOT);
            int matches=0;
            for(String term:terms) if(lower.contains(term)) matches++;
            if(matches>0) {
                double score=(double)matches/(double)terms.size();
                if(lower.contains(query.toLowerCase(java.util.Locale.ROOT).trim())) score+=0.5;
                scored.add(new MemoryScore(item,score));
            }
        }
        scored.sort((left,right)->Double.compare(right.score,left.score));
        List<MemoryItem> result=new ArrayList<>();
        for(int i=0;i<Math.min(limit,scored.size());i++) result.add(scored.get(i).item);
        return result;
    }

    private static final class MemoryScore {
        final MemoryItem item;
        final double score;
        MemoryScore(MemoryItem item,double score) { this.item=item; this.score=score; }
    }

    public synchronized boolean delete(String id) {
        return getWritableDatabase().delete("memories","id=?",new String[]{id})>0;
    }

    public synchronized int clearMemories() {
        return getWritableDatabase().delete("memories",null,null);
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
