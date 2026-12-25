package com.limelight;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * DIANA SHELF trigger (2026-12-25, SHELF_STATE.md), same kind as ShaderEditor's WallpaperControlReceiver:
 * -a com.termux.diana.action.TOGGLE_SHELF [--ez open true|false] opens / closes / toggles DianaShelf.
 * A broadcast, never an Activity (an Activity over the stream would pause Game). Manifest receiver, so it works
 * with and without a running stream; protected by WRITE_SECURE_SETTINGS like ShaderEditor's (Lawnchair holds it).
 */
public class ShelfReceiver extends BroadcastReceiver {
    public static final String ACTION_TOGGLE_SHELF = "com.termux.diana.action.TOGGLE_SHELF";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_TOGGLE_SHELF.equals(intent.getAction())) {
            return;
        }
        Log.i("DianaShelf", "TOGGLE_SHELF" + (intent.hasExtra("open") ? " open=" + intent.getBooleanExtra("open", false) : ""));
        if (intent.hasExtra("open")) {
            DianaShelf.setOpen(context, intent.getBooleanExtra("open", false));
        } else {
            DianaShelf.toggle(context);
        }
    }
}
