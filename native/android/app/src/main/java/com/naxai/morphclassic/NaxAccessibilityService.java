package com.naxai.morphclassic;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Point;
import android.view.WindowManager;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.util.Base64;
import android.view.Display;
import java.io.ByteArrayOutputStream;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;

public class NaxAccessibilityService extends AccessibilityService {
    private static volatile NaxAccessibilityService instance;
    private static final int MAX_TEXT_CHARS = 3500;

    @Override protected void onServiceConnected() { super.onServiceConnected(); instance = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // Observe lifecycle only. No content is uploaded or acted on automatically.
    }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() { if (instance == this) instance = null; super.onDestroy(); }

    public static boolean isConnected() { return instance != null; }
    public static boolean performBack() {
        NaxAccessibilityService service = instance;
        return service != null && service.performGlobalAction(GLOBAL_ACTION_BACK);
    }
    public static boolean tap(float x, float y) {
        NaxAccessibilityService service = instance;
        if (service == null || Build.VERSION.SDK_INT < 24 || Float.isNaN(x) || Float.isNaN(y)) return false;
        Point size = getDisplaySize(service);
        if (size == null || x < 0 || y < 0 || x >= size.x || y >= size.y) return false;
        Path path = new Path(); path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 90)).build();
        return service.dispatchGesture(gesture, null, null);
    }

    public static boolean tapNormalized(float x1000, float y1000) {
        NaxAccessibilityService service = instance;
        if (service == null || x1000 < 0 || x1000 > 1000 || y1000 < 0 || y1000 > 1000) return false;
        Point size = getDisplaySize(service);
        if (size == null || size.x < 2 || size.y < 2) return false;
        float pixelX = (size.x - 1) * (x1000 / 1000f);
        float pixelY = (size.y - 1) * (y1000 / 1000f);
        return tap(pixelX, pixelY);
    }

    private static Point getDisplaySize(NaxAccessibilityService service) {
        try {
            WindowManager manager = (WindowManager) service.getSystemService(WINDOW_SERVICE);
            if (manager == null) return null;
            Point size = new Point();
            manager.getDefaultDisplay().getRealSize(size);
            return size;
        } catch (Exception error) {
            return null;
        }
    }
    public interface ScreenshotCallback {
        void onSuccess(String jpegBase64);
        void onFailure(String message);
    }

    public static void captureScreen(ScreenshotCallback callback) {
        NaxAccessibilityService service = instance;
        if (service == null) { callback.onFailure("NAX Accessibility is not connected."); return; }
        if (Build.VERSION.SDK_INT < 30) { callback.onFailure("Screen capture through Accessibility requires Android 11 or newer."); return; }
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, service.getMainExecutor(),
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                        HardwareBuffer buffer = result.getHardwareBuffer();
                        Bitmap wrapped = null;
                        Bitmap bitmap = null;
                        try {
                            wrapped = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                            if (wrapped == null) { callback.onFailure("Android could not create a screenshot bitmap."); return; }
                            bitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                            if (bitmap == null) { callback.onFailure("Android could not copy the screenshot."); return; }
                            ByteArrayOutputStream output = new ByteArrayOutputStream();
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 72, output)) {
                                callback.onFailure("Could not encode the screenshot."); return;
                            }
                            callback.onSuccess(Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP));
                        } catch (Exception error) {
                            callback.onFailure("Screen capture failed: " + error.getMessage());
                        } finally {
                            if (bitmap != null) bitmap.recycle();
                            if (wrapped != null) wrapped.recycle();
                            if (buffer != null) buffer.close();
                        }
                    }

                    @Override public void onFailure(int errorCode) {
                        callback.onFailure("Android screenshot request failed (code " + errorCode + ").");
                    }
                });
        } catch (Exception error) {
            callback.onFailure("Could not request screenshot: " + error.getMessage());
        }
    }

    public static String getVisibleText() {
        NaxAccessibilityService service = instance;
        if (service == null) return "";
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return "";
        StringBuilder out = new StringBuilder();
        appendNode(root, out);
        return out.toString();
    }
    public static boolean setFocusedText(String text) {
        NaxAccessibilityService service = instance;
        if (service == null || text == null || text.length() > 500) return false;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused == null || focused.isPassword() || !focused.isEditable()) return false;
        Bundle arguments = new Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);
    }

    public static boolean clickText(String requestedText) {
        NaxAccessibilityService service = instance;
        if (service == null || requestedText == null || requestedText.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        return root != null && findAndClick(root, requestedText.trim().toLowerCase(Locale.ROOT));
    }
    private static void appendNode(AccessibilityNodeInfo node, StringBuilder out) {
        if (node == null || out.length() >= MAX_TEXT_CHARS || node.isPassword()) return;
        CharSequence label = node.getText();
        if (label == null || label.length() == 0) label = node.getContentDescription();
        if (label != null && label.length() > 0) {
            String value = label.toString().trim();
            if (!value.isEmpty()) { if (out.length() > 0) out.append('\n'); out.append(value); }
        }
        for (int i = 0; i < node.getChildCount() && out.length() < MAX_TEXT_CHARS; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) appendNode(child, out);
        }
    }
    private static boolean findAndClick(AccessibilityNodeInfo node, String target) {
        if (node == null || node.isPassword()) return false;
        CharSequence label = node.getText();
        if (label == null) label = node.getContentDescription();
        if (label != null && label.toString().toLowerCase(Locale.ROOT).contains(target)) {
            AccessibilityNodeInfo candidate = node;
            while (candidate != null) {
                if (candidate.isClickable()) return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                candidate = candidate.getParent();
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null && findAndClick(child, target)) return true;
        }
        return false;
    }
}
