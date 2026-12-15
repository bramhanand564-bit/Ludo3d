package com.naxai.morphclassic;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(NaxBridgePlugin.class);
        registerPlugin(NaxLocalLlmPlugin.class);\n        registerPlugin(NaxLocalLlmPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
