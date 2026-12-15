package com.naxai.morphclassic;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@CapacitorPlugin(name = "NaxLocalLlm")
public class NaxLocalLlmPlugin extends Plugin {
    @PluginMethod
    public void getLocalModelStatus(PluginCall call) {
        try {
            JSObject result = new JSObject();
            for (Map.Entry<String, Object> entry : NaxLocalLlmManager.status(getContext()).entrySet()) {
                result.put(entry.getKey(), entry.getValue());
            }
            call.resolve(result);
        } catch (Exception error) {
            call.reject("Could not read local model status.", error);
        }
    }

    @PluginMethod
    public void prepareLocalModel(PluginCall call) {
        try {
            CompletableFuture<String> future = NaxLocalLlmManager.prepare(
                getContext(),
                progress -> {
                    JSObject event = new JSObject();
                    event.put("progress", progress);
                    notifyListeners("localModelProgress", event);
                }
            );
            future.whenComplete((value, error) -> {
                if (error != null) {
                    call.reject("Could not download or load the local Qwen3 model: " + message(error), asException(error));
                    return;
                }
                JSObject result = new JSObject();
                result.put("status", "ready");
                result.put("modelName", "Qwen3-0.6B");
                result.put("backend", "CPU");
                call.resolve(result);
            });
        } catch (Exception error) {
            call.reject("Could not start local model setup.", error);
        }
    }

    @PluginMethod
    public void generateLocalReply(PluginCall call) {
        String prompt = call.getString("prompt");
        if (prompt == null || prompt.trim().isEmpty() || prompt.length() > 12000) {
            call.reject("Local prompt must contain 1–12,000 characters.");
            return;
        }
        try {
            NaxLocalLlmManager.generate(prompt).whenComplete((reply, error) -> {
                if (error != null) {
                    call.reject("Local inference failed: " + message(error), asException(error));
                    return;
                }
                JSObject result = new JSObject();
                result.put("reply", reply);
                result.put("model", "Qwen3-0.6B");
                result.put("provider", "on-device");
                call.resolve(result);
            });
        } catch (Exception error) {
            call.reject("Could not start local inference.", error);
        }
    }

    @PluginMethod
    public void unloadLocalModel(PluginCall call) {
        NaxLocalLlmManager.unload().whenComplete((value, error) -> {
            if (error != null) {
                call.reject("Could not unload the local model: " + message(error), asException(error));
                return;
            }
            JSObject result = new JSObject();
            result.put("unloaded", true);
            call.resolve(result);
        });
    }

    @PluginMethod
    public void deleteLocalModel(PluginCall call) {
        NaxLocalLlmManager.delete(getContext()).whenComplete((value, error) -> {
            if (error != null) {
                call.reject("Could not delete the local model: " + message(error), asException(error));
                return;
            }
            JSObject result = new JSObject();
            result.put("deleted", true);
            call.resolve(result);
        });
    }

    private static String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage() == null ? "Unknown local model error." : cause.getMessage();
    }

    private static Exception asException(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause instanceof Exception ? (Exception) cause : new Exception(cause);
    }
}
