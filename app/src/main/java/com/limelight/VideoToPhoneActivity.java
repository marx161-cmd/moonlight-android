package com.limelight;

import android.app.Activity;
import android.os.Bundle;

/**
 * "Video to phone" from anywhere (2026-11-14): launcher shortcut (long-press Diana), pinnable, and callable from
 * Cybersyn (`am start -n com.termux.diana.root.noir/com.limelight.VideoToPhoneActivity`). No UI.
 * Video mode on = the Apollo Dell Landscape stream with the desktop video fullscreen there, in PiP; already on = back.
 */
public class VideoToPhoneActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Game g = Game.instance;
        if (g != null && g.isVideoMode()) g.runOnUiThread(g::toggleVideoToPhone);
        else Game.startVideoMode(getApplicationContext());
        finish();
    }
}
