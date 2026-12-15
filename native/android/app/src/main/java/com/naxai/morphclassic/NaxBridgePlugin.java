package com.naxai.morphclassic;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.text.TextUtils;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.PermissionState;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

@CapacitorPlugin(name = "NaxBridge", permissions = {
    @Permission(alias = "microphone", strings = { Manifest.permission.RECORD_AUDIO }),
    @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
})
public class NaxBridgePlugin extends Plugin {
    private NaxMemoryDatabase memoryDb;
    private SpeechRecognizer activeRecognizer;

    @PluginMethod public void listen(PluginCall call) {
        if (getPermissionState("microphone") != PermissionState.GRANTED) {
            requestPermissionForAlias("microphone", call, "microphonePermissionResult");
            return;
        }
        startSpeechRecognition(call);
    }

    @PermissionCallback
    private void microphonePermissionResult(PluginCall call) {
        if (getPermissionState("microphone") == PermissionState.GRANTED) startSpeechRecognition(call);
        else call.reject("Microphone permission is required for voice input.");
    }

    private void startSpeechRecognition(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            try {
                if (!SpeechRecognizer.isRecognitionAvailable(getContext())) {
                    call.reject("Speech recognition is not available on this Android device.");
                    return;
                }
                if (activeRecognizer != null) {
                    activeRecognizer.destroy();
                    activeRecognizer = null;
                }
                activeRecognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
                activeRecognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) { }
                    @Override public void onBeginningOfSpeech() { }
                    @Override public void onRmsChanged(float rmsdB) { }
                    @Override public void onBufferReceived(byte[] buffer) { }
                    @Override public void onEndOfSpeech() { }
                    @Override public void onPartialResults(Bundle partialResults) { }
                    @Override public void onEvent(int eventType, Bundle params) { }
                    @Override public void onError(int error) {
                        if (activeRecognizer != null) { activeRecognizer.destroy(); activeRecognizer = null; }
                        call.reject("Speech recognition failed (code " + error + ").");
                    }
                    @Override public void onResults(Bundle results) {
                        if (activeRecognizer != null) { activeRecognizer.destroy(); activeRecognizer = null; }
                        java.util.ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (matches == null || matches.isEmpty()) { call.reject("No speech was recognized."); return; }
                        JSObject response = new JSObject();
                        response.put("transcript", matches.get(0));
                        call.resolve(response);
                    }
                });
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, call.getString("language", "en-IN"));
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                activeRecognizer.startListening(intent);
            } catch (Exception error) {
                if (activeRecognizer != null) { activeRecognizer.destroy(); activeRecognizer = null; }
                call.reject("Could not start voice recognition.", error);
            }
        });
    }

    @PluginMethod public void listReminders(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.ReminderItem> items=memoryDb.listReminderRecords(call.getInt("limit",100));
            JSArray array=new JSArray();
            for(NaxMemoryDatabase.ReminderItem item:items) {
                JSObject row=new JSObject();
                row.put("id",item.id); row.put("payload",item.payload);
                row.put("createdAt",item.createdAt); row.put("updatedAt",item.updatedAt);
                array.put(row);
            }
            JSObject result=new JSObject(); result.put("items",array); call.resolve(result);
        } catch(Exception error) { call.reject("Could not read encrypted reminders.",error); }
    }

    @PluginMethod public void clearReminders(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.ReminderItem> items=memoryDb.listReminderRecords(200);
            WorkManager manager=WorkManager.getInstance(getContext());
            for(NaxMemoryDatabase.ReminderItem item:items) manager.cancelUniqueWork("nax-reminder-"+item.id);
            int deleted=memoryDb.clearReminderRecords();
            JSObject result=new JSObject(); result.put("deletedCount",deleted); call.resolve(result);
        } catch(Exception error) { call.reject("Could not clear encrypted reminders.",error); }
    }

    @PluginMethod public void scheduleReminder(PluginCall call) {
        String title = call.getString("title");
        String body = call.getString("body");
        Integer requestedDelay = call.getInt("delayMinutes");
        String id = call.getString("id");
        int delayMinutes = requestedDelay == null ? 1 : requestedDelay;
        Integer requestedRepeat = call.getInt("repeatMinutes");
        int repeatMinutes = requestedRepeat == null ? 0 : requestedRepeat;
        if (title == null || title.trim().isEmpty() || title.length() > 100) {
            call.reject("Reminder title must contain 1–100 characters."); return;
        }
        if (body == null || body.trim().isEmpty() || body.length() > 500) {
            call.reject("Reminder note must contain 1–500 characters."); return;
        }
        if (delayMinutes < 1 || delayMinutes > 43200) {
            call.reject("Reminder delay must be between 1 minute and 30 days."); return;
        }
        if (repeatMinutes != 0 && (repeatMinutes < 15 || repeatMinutes > 43200)) {
            call.reject("Repeat interval must be 0 (once) or 15 minutes to 30 days."); return;
        }
        String reminderId = id == null || id.trim().isEmpty() ? UUID.randomUUID().toString() : id.trim();
        if (!reminderId.matches("[A-Za-z0-9._-]{8,100}")) {
            call.reject("Reminder ID must be 8–100 safe characters."); return;
        }
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "notificationPermissionResult");
            return;
        }
        enqueueReminder(call, reminderId, title, body, delayMinutes, repeatMinutes);
    }

    @PermissionCallback
    private void notificationPermissionResult(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.GRANTED) {
            call.reject("Notification permission is required to show NAX reminders."); return;
        }
        String id = call.getString("id");
        if (id == null || id.trim().isEmpty()) { call.reject("Reminder ID was lost while requesting permission. Please schedule again."); return; }
        String title = call.getString("title");
        String body = call.getString("body");
        Integer delay = call.getInt("delayMinutes");
        Integer repeat = call.getInt("repeatMinutes");
        enqueueReminder(call, id, title, body, delay == null ? 1 : delay, repeat == null ? 0 : repeat);
    }

    private void enqueueReminder(PluginCall call, String id, String title, String body, int delayMinutes, int repeatMinutes) {
        Data input = new Data.Builder().putString("title", title).putString("body", body).build();
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            org.json.JSONObject record=new org.json.JSONObject();
            record.put("title",title);
            record.put("body",body);
            record.put("delayMinutes",delayMinutes);
            record.put("repeatMinutes",repeatMinutes);
            record.put("dueAt",System.currentTimeMillis()+TimeUnit.MINUTES.toMillis(delayMinutes));
            memoryDb.saveReminderRecord(id,record.toString());
        } catch(Exception error) {
            call.reject("Could not encrypt reminder details on this device.",error);
            return;
        }
        WorkManager manager = WorkManager.getInstance(getContext());
        if (repeatMinutes > 0) {
            androidx.work.PeriodicWorkRequest request = new androidx.work.PeriodicWorkRequest.Builder(
                NaxReminderWorker.class, repeatMinutes, TimeUnit.MINUTES
            ).setInitialDelay(delayMinutes, TimeUnit.MINUTES).setInputData(input).build();
            manager.enqueueUniquePeriodicWork("nax-reminder-" + id, androidx.work.ExistingPeriodicWorkPolicy.REPLACE, request);
        } else {
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(NaxReminderWorker.class)
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setInputData(input)
                .build();
            manager.enqueueUniqueWork("nax-reminder-" + id, ExistingWorkPolicy.REPLACE, request);
        }
        JSObject result = new JSObject();
        result.put("id", id);
        result.put("scheduled", true);
        result.put("delayMinutes", delayMinutes);
        result.put("repeatMinutes", repeatMinutes);
        call.resolve(result);
    }

    @PluginMethod public void cancelReminder(PluginCall call) {
        String id = call.getString("id");
        if (id == null || id.trim().isEmpty()) { call.reject("Reminder id is required."); return; }
        WorkManager.getInstance(getContext()).cancelUniqueWork("nax-reminder-" + id);
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            memoryDb.deleteReminderRecord(id);
        } catch(Exception error) {
            call.reject("Work was cancelled, but the encrypted reminder record could not be deleted.",error);
            return;
        }
        JSObject result = new JSObject();
        result.put("cancelled", true);
        call.resolve(result);
    }

    @PluginMethod public void getStatus(PluginCall call) {
        JSObject result=new JSObject();
        result.put("enabled",isAccessibilityEnabled(getContext()));
        result.put("connected",NaxAccessibilityService.isConnected());
        call.resolve(result);
    }
    @PluginMethod public void openAccessibilitySettings(PluginCall call) {
        try {
            Intent intent=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent); call.resolve();
        } catch(Exception error) { call.reject("Unable to open Android Accessibility Settings.",error); }
    }
    @PluginMethod public void openUrl(PluginCall call) {
        String rawUrl=call.getString("url");
        if(rawUrl==null || rawUrl.length()>2048) { call.reject("A valid HTTPS URL is required."); return; }
        try {
            Uri uri=Uri.parse(rawUrl.trim());
            String scheme=uri.getScheme(), host=uri.getHost();
            if(!"https".equalsIgnoreCase(scheme) || host==null || host.trim().isEmpty()
                || uri.getUserInfo()!=null || host.equalsIgnoreCase("localhost")
                || host.endsWith(".localhost") || host.endsWith(".local")) {
                call.reject("Only public HTTPS web addresses can be opened by NAX."); return;
            }
            Intent intent=new Intent(Intent.ACTION_VIEW,uri);
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(intent.resolveActivity(getContext().getPackageManager())==null) {
                call.reject("No browser app is available to open this address."); return;
            }
            getContext().startActivity(intent);
            JSObject result=new JSObject(); result.put("opened",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not open the HTTPS address.",error); }
    }

    @PluginMethod public void launchApp(PluginCall call) {
        String packageName=call.getString("packageName");
        if(packageName==null || packageName.trim().isEmpty()) { call.reject("packageName is required."); return; }
        try {
            Intent intent=getContext().getPackageManager().getLaunchIntentForPackage(packageName.trim());
            if(intent==null) { call.reject("No launchable activity found for that app."); return; }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent); call.resolve();
        } catch(Exception error) { call.reject("Could not open the requested app.",error); }
    }
    @PluginMethod public void captureScreen(PluginCall call) {
        if (Build.VERSION.SDK_INT < 30) {
            call.reject("Screen understanding requires Android 11 or newer."); return;
        }
        if (!NaxAccessibilityService.isConnected()) {
            call.reject("Enable NAX AI Accessibility in Android Settings first."); return;
        }
        NaxAccessibilityService.captureScreen(new NaxAccessibilityService.ScreenshotCallback() {
            @Override public void onSuccess(String jpegBase64) {
                JSObject result = new JSObject();
                result.put("imageBase64", jpegBase64);
                result.put("mimeType", "image/jpeg");
                call.resolve(result);
            }
            @Override public void onFailure(String message) {
                call.reject(message);
            }
        });
    }

    @PluginMethod public void getVisibleScreenText(PluginCall call) {
        if(!NaxAccessibilityService.isConnected()) { call.reject("Enable NAX AI Accessibility in Android Settings first."); return; }
        JSObject result=new JSObject(); result.put("text",NaxAccessibilityService.getVisibleText()); call.resolve(result);
    }
    @PluginMethod public void typeText(PluginCall call) {
        if(!NaxAccessibilityService.isConnected()) { call.reject("Enable NAX AI Accessibility in Android Settings first."); return; }
        String text=call.getString("text");
        if(text==null || text.length()>500) { call.reject("Text must contain up to 500 characters."); return; }
        JSObject result=new JSObject();
        result.put("accepted",NaxAccessibilityService.setFocusedText(text));
        call.resolve(result);
    }

    @PluginMethod public void clickText(PluginCall call) {
        if(!NaxAccessibilityService.isConnected()) { call.reject("Enable NAX AI Accessibility in Android Settings first."); return; }
        String text=call.getString("text");
        if(text==null || text.trim().isEmpty()) { call.reject("Target text is required."); return; }
        JSObject result=new JSObject(); result.put("accepted",NaxAccessibilityService.clickText(text)); call.resolve(result);
    }
    @PluginMethod public void tap(PluginCall call) {
        if(!NaxAccessibilityService.isConnected()) { call.reject("Enable NAX AI Accessibility in Android Settings first."); return; }
        Double x=call.getDouble("x"), y=call.getDouble("y");
        if(x==null || y==null || x<0 || y<0) { call.reject("Valid non-negative screen coordinates are required."); return; }
        JSObject result=new JSObject(); result.put("accepted",NaxAccessibilityService.tap(x.floatValue(),y.floatValue())); call.resolve(result);
    }
    @PluginMethod public void tapNormalized(PluginCall call) {
        if(!NaxAccessibilityService.isConnected()) { call.reject("Enable NAX AI Accessibility in Android Settings first."); return; }
        Double x=call.getDouble("x"), y=call.getDouble("y");
        if(x==null || y==null || x<0 || y<0 || x>1000 || y>1000) {
            call.reject("Normalized screen coordinates must be between 0 and 1000."); return;
        }
        JSObject result=new JSObject();
        result.put("accepted",NaxAccessibilityService.tapNormalized(x.floatValue(),y.floatValue()));
        call.resolve(result);
    }

    @PluginMethod public void pressBack(PluginCall call) {
        JSObject result=new JSObject(); result.put("accepted",NaxAccessibilityService.performBack()); call.resolve(result);
    }
    @PluginMethod public void saveConversationMessage(PluginCall call) {
        String role=call.getString("role");
        String content=call.getString("content");
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            JSObject result=new JSObject();
            result.put("id",memoryDb.saveChatMessage(role,content));
            result.put("encrypted",true);
            call.resolve(result);
        } catch(Exception error) { call.reject("Could not save encrypted chat history.",error); }
    }

    @PluginMethod public void listConversationHistory(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.ChatItem> items=memoryDb.listChatMessages(call.getInt("limit",100));
            JSArray array=new JSArray();
            for(NaxMemoryDatabase.ChatItem item:items) {
                JSObject row=new JSObject();
                row.put("id",item.id); row.put("role",item.role);
                row.put("content",item.content); row.put("createdAt",item.createdAt);
                array.put(row);
            }
            JSObject result=new JSObject(); result.put("items",array); call.resolve(result);
        } catch(Exception error) { call.reject("Could not read encrypted chat history.",error); }
    }

    @PluginMethod public void clearConversationHistory(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            memoryDb.clearChatMessages();
            JSObject result=new JSObject(); result.put("cleared",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not clear encrypted chat history.",error); }
    }


    @PluginMethod public void saveTaskRecord(PluginCall call) {
        String id=call.getString("id"), payload=call.getString("payload");
        Long createdAt=call.getLong("createdAt");
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            memoryDb.saveTaskRecord(id,payload,createdAt==null?0:createdAt);
            JSObject result=new JSObject(); result.put("saved",true); result.put("encrypted",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not save encrypted task record.",error); }
    }
    @PluginMethod public void listTaskRecords(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.TaskItem> items=memoryDb.listTaskRecords(call.getInt("limit",50));
            JSArray array=new JSArray();
            for(NaxMemoryDatabase.TaskItem item:items) {
                JSObject row=new JSObject(); row.put("id",item.id); row.put("payload",item.payload);
                row.put("createdAt",item.createdAt); row.put("updatedAt",item.updatedAt); array.put(row);
            }
            JSObject result=new JSObject(); result.put("items",array); call.resolve(result);
        } catch(Exception error) { call.reject("Could not read encrypted task records.",error); }
    }
    @PluginMethod public void clearTaskRecords(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            memoryDb.clearTaskRecords();
            JSObject result=new JSObject(); result.put("cleared",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not clear encrypted task records.",error); }
    }

    @PluginMethod public void saveTextDocument(PluginCall call) {
        String name=call.getString("name");
        String mimeType=call.getString("mimeType","text/plain");
        String content=call.getString("content");
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            String id=memoryDb.saveDocument(name,mimeType,content);
            JSObject result=new JSObject(); result.put("id",id); result.put("encrypted",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not save encrypted text document.",error); }
    }

    @PluginMethod public void listTextDocuments(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.DocumentItem> items=memoryDb.listDocuments(call.getInt("limit",50));
            JSArray array=new JSArray();
            for(NaxMemoryDatabase.DocumentItem item:items) {
                JSObject row=new JSObject(); row.put("id",item.id); row.put("name",item.name);
                row.put("mimeType",item.mimeType); row.put("createdAt",item.createdAt); array.put(row);
            }
            JSObject result=new JSObject(); result.put("items",array); call.resolve(result);
        } catch(Exception error) { call.reject("Could not read encrypted document list.",error); }
    }

    @PluginMethod public void readTextDocument(PluginCall call) {
        String id=call.getString("id");
        if(id==null || !id.matches("[A-Fa-f0-9-]{36}")) { call.reject("A valid document ID is required."); return; }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            String content=memoryDb.readDocument(id);
            if(content==null) { call.reject("Document was not found."); return; }
            JSObject result=new JSObject(); result.put("content",content); call.resolve(result);
        } catch(Exception error) { call.reject("Could not decrypt document.",error); }
    }

    @PluginMethod public void deleteTextDocument(PluginCall call) {
        String id=call.getString("id");
        if(id==null || !id.matches("[A-Fa-f0-9-]{36}")) { call.reject("A valid document ID is required."); return; }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            JSObject result=new JSObject(); result.put("deleted",memoryDb.deleteDocument(id)); call.resolve(result);
        } catch(Exception error) { call.reject("Could not delete document.",error); }
    }

    @PluginMethod public void clearTextDocuments(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            JSObject result=new JSObject(); result.put("deletedCount",memoryDb.clearDocuments()); call.resolve(result);
        } catch(Exception error) { call.reject("Could not clear document vault.",error); }
    }

    @PluginMethod public void setSecureSecret(PluginCall call) {
        String name=call.getString("name");
        String value=call.getString("value");
        if(!"backend-token".equals(name) || value==null || value.length()<32 || value.length()>4096) {
            call.reject("A valid NAX backend token of at least 32 characters is required."); return;
        }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            memoryDb.saveSecret(name,value);
            JSObject result=new JSObject(); result.put("saved",true); result.put("encrypted",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not save secure setting.",error); }
    }

    @PluginMethod public void getSecureSecret(PluginCall call) {
        String name=call.getString("name");
        if(!"backend-token".equals(name)) { call.reject("Unknown secure setting."); return; }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            String value=memoryDb.readSecret(name);
            JSObject result=new JSObject(); result.put("value",value); call.resolve(result);
        } catch(Exception error) { call.reject("Could not read secure setting.",error); }
    }

    @PluginMethod public void deleteSecureSecret(PluginCall call) {
        String name=call.getString("name");
        if(!"backend-token".equals(name)) { call.reject("Unknown secure setting."); return; }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            JSObject result=new JSObject(); result.put("deleted",memoryDb.deleteSecret(name)); call.resolve(result);
        } catch(Exception error) { call.reject("Could not delete secure setting.",error); }
    }

    @PluginMethod public void saveMemory(PluginCall call) {
        String content=call.getString("content");
        if(content==null || content.trim().isEmpty() || content.length()>12000) {
            call.reject("Memory content must contain 1–12000 characters."); return;
        }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            JSObject result=new JSObject(); result.put("id",memoryDb.save(content)); result.put("encrypted",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not encrypt and save memory.",error); }
    }
    @PluginMethod public void searchMemories(PluginCall call) {
        String query=call.getString("query");
        if(query==null || query.trim().length()<2 || query.length()>1000) {
            call.reject("Memory search query must contain 2–1000 characters."); return;
        }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.MemoryItem> items=memoryDb.search(query,call.getInt("limit",8));
            JSArray array=new JSArray();
            for(NaxMemoryDatabase.MemoryItem item:items) {
                JSObject row=new JSObject();
                row.put("id",item.id); row.put("content",item.content); row.put("createdAt",item.createdAt);
                array.put(row);
            }
            JSObject result=new JSObject(); result.put("items",array); call.resolve(result);
        } catch(Exception error) { call.reject("Could not search encrypted memory.",error); }
    }

    @PluginMethod public void listMemories(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            List<NaxMemoryDatabase.MemoryItem> items=memoryDb.list(call.getInt("limit",50));
            JSArray array=new JSArray();
            for(NaxMemoryDatabase.MemoryItem item:items) {
                JSObject row=new JSObject(); row.put("id",item.id); row.put("content",item.content); row.put("createdAt",item.createdAt); array.put(row);
            }
            JSObject result=new JSObject(); result.put("items",array); call.resolve(result);
        } catch(Exception error) { call.reject("Could not read encrypted memories.",error); }
    }
    @PluginMethod public void clearMemories(PluginCall call) {
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            int deleted=memoryDb.clearMemories();
            JSObject result=new JSObject(); result.put("deletedCount",deleted); result.put("cleared",true); call.resolve(result);
        } catch(Exception error) { call.reject("Could not clear encrypted memories.",error); }
    }

    @PluginMethod public void deleteMemory(PluginCall call) {
        String id=call.getString("id");
        if(id==null || id.trim().isEmpty()) { call.reject("Memory id is required."); return; }
        try {
            if(memoryDb==null) memoryDb=new NaxMemoryDatabase(getContext());
            JSObject result=new JSObject(); result.put("deleted",memoryDb.delete(id)); call.resolve(result);
        } catch(Exception error) { call.reject("Could not delete memory.",error); }
    }
    private boolean isAccessibilityEnabled(Context context) {
        String expected=new ComponentName(context,NaxAccessibilityService.class).flattenToString();
        String enabled=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if(enabled==null) return false;
        TextUtils.SimpleStringSplitter splitter=new TextUtils.SimpleStringSplitter(':'); splitter.setString(enabled);
        for(String item:splitter) if(expected.equalsIgnoreCase(item)) return true;
        return false;
    }
}
