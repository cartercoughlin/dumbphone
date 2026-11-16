package com.carter.spotifyproxy;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

public final class OpenSpotifyActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Intent launchSpotify = new Intent(Intent.ACTION_MAIN);
            launchSpotify.setComponent(new ComponentName(
                    "com.spotify.music", "com.spotify.music.MainActivity"));
            launchSpotify.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launchSpotify);
        } catch (RuntimeException error) {
            Toast.makeText(this, "Spotify could not be opened", Toast.LENGTH_LONG).show();
        } finally {
            finish();
        }
    }
}
