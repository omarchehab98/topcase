package com.omarchehab.topcase.field;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.FrameLayout;

/** One text field in the middle. Says in the log what reaches it, so a check can tell a lost key from one that went elsewhere. */
public class FieldActivity extends Activity {
    private static final String TAG = "TopcaseField";
    private EditText field;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        field = new EditText(this) {
            @Override public boolean onKeyPreIme(int code, KeyEvent e) { // the system keyboard may keep it after this
                if (e.getAction() == KeyEvent.ACTION_DOWN) Log.i(TAG, "got=" + KeyEvent.keyCodeToString(code));
                return super.onKeyPreIme(code, e);
            }
        };
        field.setHint("Field");
        field.setTextSize(24);
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { Log.i(TAG, "text=" + s); }
        });
        field.setOnFocusChangeListener((v, on) -> Log.i(TAG, "field=" + on));
        FrameLayout root = new FrameLayout(this);
        root.setFocusableInTouchMode(true); // or the field would have focus before anybody clicked it
        root.addView(field, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        setContentView(root);
        root.requestFocus();
        field.addOnLayoutChangeListener((v, a, b, c, d, e, f, g, h) -> v.post(() -> {
            int[] at = new int[2]; v.getLocationOnScreen(at);
            Log.i(TAG, "at=" + (at[0] + v.getWidth() / 2) + "," + (at[1] + v.getHeight() / 2));
        }));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) Log.i(TAG, "left=" + KeyEvent.keyCodeToString(e.getKeyCode()));
        return super.dispatchKeyEvent(e);
    }

    @Override public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        Log.i(TAG, "window=" + on + " display=" + getDisplay().getDisplayId());
    }
}
