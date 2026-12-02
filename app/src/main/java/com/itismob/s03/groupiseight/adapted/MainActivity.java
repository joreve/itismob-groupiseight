package com.itismob.s03.groupiseight.adapted;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.itismob.s03.groupiseight.adapted.activities.HomeActivity;

/**
 * Launcher activity with no screen of its own. It directs everyone to HomeActivity first.
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }
}
