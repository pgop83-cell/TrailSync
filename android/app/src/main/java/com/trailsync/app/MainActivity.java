package com.trailsync.app;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(GpxIntentPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        GpxIntentPlugin.handleIntent(this, getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        GpxIntentPlugin.handleIntent(this, intent);
    }
}
