package org.saplingagent.android;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

/** The page of the {@link Console}: its output and a line for the next command. */
public final class ConsoleActivity extends Activity {
    private Console console;
    private ScrollView scroll;
    private TextView output;
    private EditText input;
    private Button run;
    private boolean drawing;
    /** The next drawing shows the newest lines, wherever the page was. */
    private boolean toEnd;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        console = Console.of(this);
        int dark = Color.rgb(28, 33, 27), light = Color.rgb(222, 228, 214);
        getWindow().setStatusBarColor(dark);
        getWindow().setNavigationBarColor(dark);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(dark);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14), dp(4), dp(6), dp(4));
        TextView title = new TextView(this);
        title.setText(R.string.console_title);
        title.setTextColor(light);
        title.setTextSize(18);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(button(R.string.console_copy, view -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Saplingagent", console.text()));
            Toast.makeText(this, R.string.console_copied, Toast.LENGTH_SHORT).show();
        }));
        header.addView(button(R.string.console_clear, view -> console.clear()));
        page.addView(header);

        scroll = new ScrollView(this);
        output = new TextView(this);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextSize(12);
        output.setTextColor(light);
        output.setTextIsSelectable(true);
        output.setPadding(dp(12), dp(6), dp(12), dp(6));
        scroll.addView(output);
        // The keyboard makes the page smaller: the last lines stay visible.
        scroll.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top < oldBottom - oldTop && scroll.getScrollY() + oldBottom - oldTop >= output.getHeight() - dp(40))
                scroll.post(() -> scroll.scrollTo(0, output.getHeight()));
        });
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(12), dp(4), dp(6), dp(8));
        input = new EditText(this);
        input.setTypeface(Typeface.MONOSPACE);
        input.setTextSize(14);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.rgb(140, 150, 134));
        input.setHint("ping -c 4 223.5.5.5");
        input.setContentDescription(getString(R.string.console_input));
        // No capitals, corrections or suggestions; Enter runs the command, pasted lines stay lines.
        // The address type opens Chinese keyboards in English. A password type does too, but
        // ColorOS then blacks out every screenshot of the page.
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        input.setHorizontallyScrolling(false);
        input.setMaxLines(6);
        input.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_FORCE_ASCII);
        input.setOnEditorActionListener((view, action, event) -> {
            if (event == null || event.getAction() == android.view.KeyEvent.ACTION_DOWN) runTyped();
            return true;
        });
        line.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        run = button(R.string.console_run, view -> {
            if (console.busy()) stop(); else runTyped();
        });
        line.addView(run);
        page.addView(line);
        setContentView(page);
        input.requestFocus();
    }

    @Override protected void onStart() {
        super.onStart();
        console.observe(this::changed);
        toEnd = true;
        draw();
    }

    @Override protected void onStop() {
        console.observe(null);
        super.onStop();
    }

    private void runTyped() {
        String typed = input.getText().toString();
        if (typed.trim().isEmpty() || console.busy()) return;
        input.setText("");
        toEnd = true;
        try {
            console.run(typed, null);
        } catch (IOException failure) {
            input.setText(typed);
            Toast.makeText(this, failure.getMessage(), Toast.LENGTH_LONG).show();
        } catch (Console.BusyException busy) {
            input.setText(typed);
        }
    }

    private void stop() {
        new Thread(() -> {
            try { console.stop(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        }, "console-stop").start();
    }

    /** Many lines can arrive at once; draw them together. */
    private void changed() {
        if (drawing) return;
        drawing = true;
        output.postDelayed(this::draw, 80);
    }

    private void draw() {
        drawing = false;
        boolean atEnd = toEnd || scroll.getScrollY() + scroll.getHeight() >= output.getHeight() - dp(40);
        String text = console.text();
        output.setText(text.isEmpty() ? getString(R.string.console_hint) : text);
        run.setText(console.busy() ? R.string.console_stop : R.string.console_run);
        toEnd = false;
        // After the new text has its size; right away the scroll view still knows the old one.
        if (atEnd) scroll.post(() -> scroll.scrollTo(0, output.getHeight()));
    }

    private Button button(int text, View.OnClickListener action) {
        Button made = new Button(this, null, android.R.attr.borderlessButtonStyle);
        made.setText(text);
        made.setTextColor(Color.rgb(216, 241, 152));
        made.setMinWidth(0);
        made.setMinimumWidth(dp(56));
        made.setOnClickListener(action);
        return made;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
