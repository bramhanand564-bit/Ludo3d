package com.naxai.morphclassic;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.text.TextUtils;
import com.getcapacitor.CapacitorPlugin;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import java.util.List;

@CapacitorPlugin(name = "NaxBridge")
public class NaxBridgePlugin extends Plugin {
    private NaxMemoryDatabase memoryDb;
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
    @PluginMethod public void getVisibleScreenText(PluginCall call) {
        if(!NaxAccessibilityService.isConnected()) { call.reject("Enable NAX AI Accessibility in Android Settings first."); return; }
        JSObject result=new JSObject(); result.put("text",NaxAccessibilityService.getVisibleText()); call.resolve(result);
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
    @PluginMethod public void pressBack(PluginCall call) {
        JSObject result=new JSObject(); result.put("accepted",NaxAccessibilityService.performBack()); call.resolve(result);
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
