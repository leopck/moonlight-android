package com.limelight.productivity;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.KeyboardPacket;

public final class WorkKeyBar {
    private static final class Key {
        final String label;
        final short code;
        final int modifier;

        Key(String label, int code) {
            this(label, code, 0);
        }

        Key(String label, int code, int modifier) {
            this.label = label;
            this.code = (short) code;
            this.modifier = modifier;
        }
    }

    private final Activity activity;
    private final NvConnection connection;
    private final ModifierLatch modifiers = new ModifierLatch();
    private final HorizontalScrollView bar;
    private final java.util.Map<Integer, Button> modifierButtons = new java.util.HashMap<>();
    private boolean attached;

    public WorkKeyBar(Activity activity, NvConnection connection) {
        this.activity = activity;
        this.connection = connection;
        bar = new HorizontalScrollView(activity);
        bar.setBackgroundColor(0xEE20242A);
        bar.setHorizontalScrollBarEnabled(false);
        bar.setVisibility(View.GONE);
        LinearLayout keys = new LinearLayout(activity);
        keys.setOrientation(LinearLayout.HORIZONTAL);
        keys.setGravity(Gravity.CENTER_VERTICAL);
        Key[] definitions = {
                new Key("Esc", 0x1b), new Key("Tab", 0x09),
                new Key("Ctrl", 0x11, KeyboardPacket.MODIFIER_CTRL),
                new Key("Alt", 0x12, KeyboardPacket.MODIFIER_ALT),
                new Key("Shift", 0x10, KeyboardPacket.MODIFIER_SHIFT),
                new Key("Win", 0x5b, KeyboardPacket.MODIFIER_META),
                new Key("←", 0x25), new Key("↑", 0x26), new Key("→", 0x27), new Key("↓", 0x28),
                new Key("Home", 0x24), new Key("End", 0x23), new Key("PgUp", 0x21),
                new Key("PgDn", 0x22), new Key("Del", 0x2e),
        };
        for (Key key : definitions) {
            addKey(keys, key);
        }
        for (int i = 0; i < 12; i++) {
            addKey(keys, new Key("F" + (i + 1), 0x70 + i));
        }
        bar.addView(keys, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addKey(LinearLayout parent, final Key key) {
        final Button button = new Button(activity);
        button.setText(key.label);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setTextColor(Color.WHITE);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (key.modifier != 0) {
                    boolean wasActive = (modifiers.getMask() & key.modifier) != 0;
                    boolean active = modifiers.tap(key.modifier);
                    if (!wasActive && active) {
                        send(key.code, KeyboardPacket.KEY_DOWN);
                    }
                    else if (wasActive && !active) {
                        send(key.code, KeyboardPacket.KEY_UP);
                    }
                    updateModifierButtons();
                }
                else {
                    send(key.code, KeyboardPacket.KEY_DOWN);
                    send(key.code, KeyboardPacket.KEY_UP);
                    onKeyTyped();
                }
            }
        });
        parent.addView(button, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (key.modifier != 0) {
            modifierButtons.put(key.modifier, button);
            button.setTag(key.label);
        }
    }

    /**
     * Call this after any other key was typed, also on the phone's own keyboard. A
     * modifier that was tapped once is for one key only. If it stayed down, the next
     * letters would become shortcuts on the PC.
     */
    public void onKeyTyped() {
        int released = modifiers.consumeOneShotModifiers();
        if (released != 0) {
            releaseModifierMask(released);
            updateModifierButtons();
        }
    }

    private void updateModifierButtons() {
        for (java.util.Map.Entry<Integer, Button> entry : modifierButtons.entrySet()) {
            Button button = entry.getValue();
            boolean down = (modifiers.getMask() & entry.getKey()) != 0;
            boolean locked = modifiers.isLocked(entry.getKey());
            if (down) {
                button.getBackground().setColorFilter(0xFF2563EB, PorterDuff.Mode.SRC_IN);
            }
            else {
                button.getBackground().clearColorFilter();
            }
            button.setText(locked ? button.getTag() + " \u2022" : (String) button.getTag());
            button.setContentDescription(button.getTag() + (locked ? ", held" : down ? ", for the next key" : ""));
        }
    }

    private void send(short code, byte direction) {
        connection.sendKeyboardInput(code, direction, (byte) modifiers.getMask(), (byte) 0);
    }

    private void releaseModifierMask(int released) {
        for (int i = 0; i < Integer.SIZE; i++) {
            int bit = 1 << i;
            if ((released & bit) != 0) {
                short code;
                switch (bit) {
                    case KeyboardPacket.MODIFIER_SHIFT: code = 0x10; break;
                    case KeyboardPacket.MODIFIER_CTRL: code = 0x11; break;
                    case KeyboardPacket.MODIFIER_ALT: code = 0x12; break;
                    default: code = 0x5b; break;
                }
                connection.sendKeyboardInput(code, KeyboardPacket.KEY_UP,
                        (byte) modifiers.getMask(), (byte) 0);
            }
        }
    }

    public void attach(FrameLayout parent) {
        if (!attached) {
            parent.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            attached = true;
        }
    }

    public void setVisible(boolean visible, int keyboardInset) {
        bar.setVisibility(visible ? View.VISIBLE : View.GONE);
        bar.setTranslationY(visible ? -keyboardInset : 0);
        if (!visible) {
            releaseModifiers();
        }
    }

    public void releaseModifiers() {
        releaseModifierMask(modifiers.releaseAll());
        updateModifierButtons();
    }

    public void detach() {
        releaseModifiers();
        if (attached && bar.getParent() instanceof ViewGroup) {
            ((ViewGroup) bar.getParent()).removeView(bar);
        }
        attached = false;
    }
}
