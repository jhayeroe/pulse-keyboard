package com.pulse.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Offline compact 3x4 Android input method. Multi-tap edits an Android
 * composing span; it never deletes the previous character to cycle a key.
 * The globe button opens Android's system input-method picker.
 */
public final class PulseImeService extends InputMethodService {
    private static final String[] KEYS = {
        "", ".,!?':;@", "abc", "def", "ghi", "jkl",
        "mno", "pqrs", "tuv", "wxyz"
    };
    private static final String[] EMOJI = {
        "😀", "😂", "😊", "😍", "🥰", "😎", "😭", "😢",
        "👍", "🙏", "❤️", "🔥", "🎉", "✅", "🤔", "💯",
        "👋", "😅", "😁", "🙌", "🤝", "💪", "👌", "😴"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MultiTapEngine multiTapEngine = new MultiTapEngine();
    private final DoubleSpacePeriod doubleSpace = new DoubleSpacePeriod();
    private Runnable repeatedDelete;
    private Runnable settleTap;
    private FrameLayout frame;
    private LinearLayout body;
    private final TextView[] suggestionViews = new TextView[3];
    private TextView shiftKey;
    private SharedPreferences prefs;
    private EditorInfo editor;
    private boolean t9Mode;
    private boolean numericMode;
    private boolean shift;
    private boolean t9Uppercase;
    private boolean passwordField;
    private boolean darkTheme;
    private String panel = "keys";
    private String t9Digits = "";
    /** Letter already committed to the editor and eligible for cycling. */
    private String pendingLetter = "";
    private int backdrop;
    private int face;
    private int toolFace;
    private int textColor;
    private int subColor;
    private int borderColor;
    private int accent;

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(WordRepository.PREFS, MODE_PRIVATE);
        // v0.3 migration: use the requested old-phone ABC behavior on upgrade.
        // Mode selected after this migration is still remembered.
        if (prefs.getInt("typing_mode_revision", 0) < 3) {
            prefs.edit().putBoolean("t9_mode", false)
                    .putInt("typing_mode_revision", 3).apply();
        }
        t9Mode = prefs.getBoolean("t9_mode", false);
    }

    @Override public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override public View onCreateInputView() {
        frame = new FrameLayout(this);
        frame.setClipChildren(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        frame.addView(body);
        buildKeyboard();
        return frame;
    }

    @Override public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        editor = attribute;
        qwerty = prefs.getBoolean("qwerty_us", false);
        selecting = false;
        passwordField = isPassword(attribute);
        int kind = attribute == null ? InputType.TYPE_CLASS_TEXT
                : (attribute.inputType & InputType.TYPE_MASK_CLASS);
        numericMode = kind == InputType.TYPE_CLASS_NUMBER
                || kind == InputType.TYPE_CLASS_PHONE
                || kind == InputType.TYPE_CLASS_DATETIME;
        t9Mode = prefs.getBoolean("t9_mode", false);
        clearState();
        shift = false;
        panel = "keys";
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        // Lowercase by default, regardless of editor context. Shift is manual only.
        shift = false;
        buildKeyboard();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        stopDeleteRepeat();
        doubleSpace.reset();
        super.onFinishInputView(finishingInput);
    }

    @Override public void onFinishInput() {
        doubleSpace.reset();
        stopDeleteRepeat();
        stopTapTimer();
        multiTapEngine.confirm();
        t9Digits = "";
        super.onFinishInput();
    }

    @Override public void onDestroy() {
        stopDeleteRepeat();
        stopTapTimer();
        super.onDestroy();
    }

    private boolean isPassword(EditorInfo info) {
        if (info == null) return false;
        int kind = info.inputType & InputType.TYPE_MASK_CLASS;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        if (kind == InputType.TYPE_CLASS_NUMBER) {
            return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        }
        return kind == InputType.TYPE_CLASS_TEXT
                && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    }

    private int dp(int amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }

    private void colors() {
        darkTheme = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        backdrop = darkTheme ? Color.rgb(19, 23, 34) : Color.rgb(225, 230, 237);
        face = darkTheme ? Color.rgb(48, 58, 78) : Color.WHITE;
        toolFace = darkTheme ? Color.rgb(35, 43, 60) : Color.rgb(236, 241, 247);
        textColor = darkTheme ? Color.WHITE : Color.rgb(23, 37, 56);
        subColor = darkTheme ? Color.rgb(158, 173, 196) : Color.rgb(105, 116, 135);
        borderColor = darkTheme ? Color.rgb(74, 86, 107) : Color.rgb(208, 217, 228);
        accent = darkTheme ? Color.rgb(179, 139, 255) : Color.rgb(115, 63, 203);
    }

    private GradientDrawable background(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(14));
        shape.setStroke(dp(1), borderColor);
        return shape;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER);
        return layout;
    }

    private TextView key(String label, String description, int size, int height,
                         boolean utility, Runnable action) {
        TextView text = new TextView(this);
        int separator = label.indexOf("\n");
        if (separator > 0 && separator < label.length() - 1) {
            SpannableString styled = new SpannableString(label);
            styled.setSpan(new StyleSpan(Typeface.BOLD), 0, separator,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new RelativeSizeSpan(0.62f), separator + 1,
                    label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            styled.setSpan(new ForegroundColorSpan(subColor), separator + 1,
                    label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setText(styled);
        } else {
            text.setText(label);
        }
        text.setGravity(Gravity.CENTER);
        text.setTextSize(size);
        text.setIncludeFontPadding(false);
        text.setLineSpacing(dp(1), 1f);
        text.setTextColor(textColor);
        text.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x446d58de),
                background(utility ? toolFace : face), null));
        text.setContentDescription(description);
        text.setClickable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(height), 1f);
        params.setMargins(dp(2), dp(2), dp(2), dp(2));
        text.setLayoutParams(params);
        text.setOnClickListener(v -> {
            doubleSpace.reset();
            action.run();
        });
        return text;
    }

    private void add(LinearLayout row, String label, String description,
                     int size, int height, boolean utility, Runnable action) {
        row.addView(key(label, description, size, height, utility, action));
    }

    /**
     * The keyboard is always screen-width. The utility panel uses 25% and the
     * phone keypad uses 75%, regardless of portrait or landscape orientation.
     * The percentage setting adjusts the two panels, NOT the overall width.
     */
    private boolean qwerty, selecting;
    private String returnPanel = "keys";
    private final List<TextView> letters = new ArrayList<>();

    private boolean wide() {
        return getResources().getConfiguration().screenWidthDp >= 600;
    }

    private int keyHeight() {
        int h = Math.max(38, Math.min(66, prefs.getInt("key_height_dp", 44)));
        return getResources().getConfiguration().screenHeightDp < 480 ? 38 : h;
    }

    private void showPanel(String next) {
        finishT9();
        finishMultiTap();
        selecting = false;
        if ("edit".equals(next)) returnPanel = panel;
        panel = next;
        buildKeyboard();
    }

    private void layoutSwitch(LinearLayout line) {
        TextView button = key(qwerty && !numericMode ? "3×4" : "QWERTY",
                "Switch typing layout", 11, 36, true, () -> {
                    qwerty = numericMode || !qwerty;
                    numericMode = false;
                    shift = false;
                    prefs.edit().putBoolean("qwerty_us", qwerty).apply();
                    showPanel("keys");
                });
        weight(button, 1.65f);
        button.setTextColor(accent);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        line.addView(button);
        add(line, "Edit", "Text editing", 13, 36, true, () -> showPanel("edit"));
    }

    private void weight(View v, float value) {
        ((LinearLayout.LayoutParams)v.getLayoutParams()).weight = value;
    }

    private void emphasize(TextView button) {
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x44ffffff), background(accent), null));
        button.setTextColor(darkTheme ? Color.BLACK : Color.WHITE);
        button.setTypeface(Typeface.DEFAULT_BOLD);
    }

    private void repeat(TextView button, Runnable action) {
        button.setOnLongClickListener(v -> {
            stopDeleteRepeat();
            repeatedDelete = new Runnable() {
                @Override public void run() {
                    if (this != repeatedDelete || !v.isPressed() || !v.isAttachedToWindow()) return;
                    action.run();
                    if (this == repeatedDelete) handler.postDelayed(this, 75);
                }
            };
            repeatedDelete.run();
            return true;
        });
    }

    private void drawQwerty(int h) {
        LinearLayout tools = row();
        layoutSwitch(tools);
        add(tools, "🌐", "Switch keyboard", 16, 36, true, this::showKeyboardPicker);
        add(tools, "+", "Save word", 19, 36, true, this::addCurrentWord);
        if (wide()) {
            boolean split = prefs.getBoolean("split_us", false);
            add(tools, split ? "Join" : "Split", "Toggle split layout", 12, 36, true, () -> {
                prefs.edit().putBoolean("split_us", !split).apply();
                buildKeyboard();
            });
        }
        add(tools, "⚙", "Settings", 19, 36, true, () ->
                startActivity(new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        add(tools, "⌄", "Hide keyboard", 21, 36, true, () -> requestHideSelf(0));
        body.addView(tools);
        boolean symbols = "symbols".equals(panel);
        if ("emoji".equals(panel)) {
            drawEmoji(body);
        } else {
            String[] rows = symbols ? new String[]{"1234567890", "@#$₱&-+()", "*\"':;!?/"}
                    : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
            for (int r = 0; r < rows.length; r++) {
                LinearLayout line = row();
                if (r == 1) {
                    int inset = getResources().getDisplayMetrics().widthPixels / 22;
                    line.setPadding(inset, 0, inset, 0);
                }
                if (r == 2 && !symbols) {
                    shiftKey = key("⇧", "Shift", 21, h, true, () -> {
                        shift = !shift;
                        updateSuggestions();
                    });
                    weight(shiftKey, 1.45f);
                    line.addView(shiftKey);
                }
                for (int i = 0; i < rows[r].length(); i++) {
                    if (wide() && prefs.getBoolean("split_us", false) && i == (rows[r].length()+1)/2)
                        line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 2.3f));
                    String value = rows[r].substring(i, i+1);
                    TextView letter = key(value, value, 21, h, false, () -> {
                        String typed = shift ? value.toUpperCase(Locale.US) : value;
                        shift = false;
                        insertLiteral(typed);
                    });
                    if (!symbols) {
                        letter.setTag(value);
                        letters.add(letter);
                        if (r == 0) {
                            String digit = "1234567890".substring(i, i+1);
                            letter.setOnLongClickListener(v -> { insertLiteral(digit); return true; });
                        }
                    }
                    line.addView(letter);
                }
                if (r == 2) {
                    TextView del = key("⌫", "Backspace", 20, h, true, this::backspace);
                    weight(del, 1.45f);
                    repeat(del, this::backspace);
                    line.addView(del);
                }
                body.addView(line);
            }
        }
        LinearLayout bottom = row();
        add(bottom, "keys".equals(panel) ? "?123" : "ABC", "Letters or symbols", 13, h, true,
                () -> showPanel("keys".equals(panel) ? "symbols" : "keys"));
        add(bottom, ",", "Comma", 20, h, false, () -> insertLiteral(","));
        add(bottom, "☺", "Emoji", 19, h, true,
                () -> showPanel("emoji".equals(panel) ? "keys" : "emoji"));
        TextView spaceKey = key("English (US)", "Space", 12, h, false, this::space);
        spaceKey.setOnClickListener(v -> space());
        spaceKey.setTextColor(subColor);
        weight(spaceKey, 3.7f);
        bottom.addView(spaceKey);
        add(bottom, ".", "Period", 20, h, false, () -> insertLiteral("."));
        TextView enterKey = key("↵", "Enter", 23, h, true, this::enter);
        weight(enterKey, 1.3f);
        emphasize(enterKey);
        bottom.addView(enterKey);
        body.addView(bottom);
    }

    private void navigate(int code) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int meta = selecting ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0;
        long now = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta));
    }

    private void arrow(LinearLayout parent, String glyph, String label, int code, int height) {
        TextView button = key(glyph, label, 28, height, false, () -> navigate(code));
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) button.getLayoutParams();
        if (parent.getOrientation() == LinearLayout.VERTICAL) {
            p.width = ViewGroup.LayoutParams.MATCH_PARENT;
            p.height = 0;
            p.weight = 1;
        }
        repeat(button, () -> navigate(code));
        parent.addView(button, p);
    }

    private LinearLayout column(LinearLayout parent) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(2), dp(2), dp(2), dp(2));
        parent.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return col;
    }

    private void editAction(LinearLayout line, String label, int id, int h) {
        TextView button = key(label, label, 16, h, true, () -> {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null && !passwordField) ic.performContextMenuAction(id);
        });
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) button.getLayoutParams();
        if (line.getOrientation() == LinearLayout.VERTICAL) {
            p.width = ViewGroup.LayoutParams.MATCH_PARENT;
            p.height = 0;
            p.weight = 1;
        }
        button.setEnabled(!passwordField);
        if (passwordField) button.setAlpha(.4f);
        line.addView(button, p);
    }

    private void drawEditing(int h) {
        LinearLayout header = row();
        TextView back = key("←", "Back to typing", 22, 40, true, () -> showPanel(returnPanel));
        LinearLayout.LayoutParams bp = (LinearLayout.LayoutParams) back.getLayoutParams();
        bp.width = dp(48); bp.height = dp(40); bp.weight = 0;
        header.addView(back, bp);
        TextView title = key("Text editing", "Text editing", 19, 40, true, () -> showPanel(returnPanel));
        title.setBackgroundColor(backdrop);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = (LinearLayout.LayoutParams) title.getLayoutParams();
        tp.width = 0; tp.weight = 1; tp.height = dp(40);
        header.addView(title, tp);
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(dp(48), dp(40)));
        body.addView(header, new LinearLayout.LayoutParams(-1, dp(44)));

        LinearLayout grid = row();
        LinearLayout left = column(grid);
        arrow(left, "‹", "Move cursor left", KeyEvent.KEYCODE_DPAD_LEFT, h);
        LinearLayout center = column(grid);
        arrow(center, "⌃", "Move cursor up", KeyEvent.KEYCODE_DPAD_UP, h);
        TextView select = key(selecting ? "Selecting" : "Select", "Toggle selection", 17, h, true,
                () -> { selecting = !selecting; buildKeyboard(); });
        if (selecting) emphasize(select);
        LinearLayout.LayoutParams sp = (LinearLayout.LayoutParams) select.getLayoutParams();
        sp.width = -1; sp.height = 0; sp.weight = 1; center.addView(select, sp);
        arrow(center, "⌄", "Move cursor down", KeyEvent.KEYCODE_DPAD_DOWN, h);
        LinearLayout right = column(grid);
        arrow(right, "›", "Move cursor right", KeyEvent.KEYCODE_DPAD_RIGHT, h);
        LinearLayout actions = column(grid);
        editAction(actions, "Select all", android.R.id.selectAll, h);
        editAction(actions, "Copy", android.R.id.copy, h);
        editAction(actions, "Paste", android.R.id.paste, h);
        body.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout footer = row();
        arrow(footer, "|‹", "Move to line start", KeyEvent.KEYCODE_MOVE_HOME, h + 8);
        arrow(footer, "›|", "Move to line end", KeyEvent.KEYCODE_MOVE_END, h + 8);
        footer.addView(key("⌫", "Backspace", 26, h + 8, true, this::backspace));
        body.addView(footer, new LinearLayout.LayoutParams(-1, dp(h + 16)));
    }

    private void buildKeyboard() {
        if (frame == null || body == null) return;
        colors();
        frame.setBackgroundColor(backdrop);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        boolean editing = "edit".equals(panel);
        if (editing) params.height = ViewGroup.LayoutParams.MATCH_PARENT;
        body.setLayoutParams(params);
        frame.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                editing ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM));
        // Reserve a comfortable touch-clearance above the system gesture bar.
        body.setPadding(dp(2), dp(5), dp(2), dp(22));
        body.setBackgroundColor(backdrop);
        body.removeAllViews();
        stopDeleteRepeat();
        shiftKey = null;
        letters.clear();
        java.util.Arrays.fill(suggestionViews, null);
        if ("edit".equals(panel)) {
            drawEditing(keyHeight()+6);
            return;
        }

        // Predictive words are the first/topmost row.
        drawSuggestions();
        // Utility actions and cursor arrows are immediately below.
        if (qwerty && !numericMode) {
            drawQwerty(keyHeight());
            updateSuggestions();
            return;
        }
        drawToolbar();

        int height = keyHeight();
        int keypadPercent = Math.max(65, Math.min(85,
                prefs.getInt("width_percent", 75)));
        LinearLayout split = row();
        split.setGravity(Gravity.BOTTOM);

        LinearLayout utilities = new LinearLayout(this);
        utilities.setOrientation(LinearLayout.VERTICAL);
        utilities.setPadding(0, 0, dp(2), 0);
        LinearLayout keypad = new LinearLayout(this);
        keypad.setOrientation(LinearLayout.VERTICAL);
        keypad.setPadding(dp(2), 0, 0, 0);

        drawLeftPanel(utilities, height);
        if ("emoji".equals(panel)) drawEmoji(keypad);
        else if ("symbols".equals(panel)) drawSymbols(keypad);
        else drawNumberGrid(keypad);

        LinearLayout.LayoutParams utilityParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 100 - keypadPercent);
        LinearLayout.LayoutParams keypadParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, keypadPercent);

        boolean right = prefs.getBoolean("align_right", true);
        if (right) {
            split.addView(utilities, utilityParams);
            split.addView(keypad, keypadParams);
        } else {
            split.addView(keypad, keypadParams);
            split.addView(utilities, utilityParams);
        }
        body.addView(split);
        updateSuggestions();
    }

    /** Second row: global actions, with cursor navigation at upper-right. */
    private void drawToolbar() {
        LinearLayout line = row();
        layoutSwitch(line);
        add(line, numericMode ? "ABC" : "123", "Toggle number typing", 13, 35, true,
                () -> {
                    finishT9();
                    finishMultiTap();
                    numericMode = !numericMode;
                    panel = "keys";
                    buildKeyboard();
                });
        add(line, "⇆", "Switch keypad side", 18, 35, true, () -> {
            boolean right = !prefs.getBoolean("align_right", true);
            prefs.edit().putBoolean("align_right", right).apply();
            buildKeyboard();
        });
        add(line, "⌄", "Hide keyboard", 22, 35, true,
                () -> requestHideSelf(0));
        shiftKey = key(shift ? "⇧●" : "⇧", "Shift / uppercase", 18, 35, true,
                () -> {
                    finishMultiTap();
                    if (t9Mode && !t9Digits.isEmpty()) {
                        t9Uppercase = !t9Uppercase;
                        updateT9Composition();
                    } else {
                        shift = !shift;
                    }
                    updateSuggestions();
                });
        line.addView(shiftKey);
        add(line, "←", "Move cursor left", 22, 35, true,
                () -> moveCursor(false));
        add(line, "→", "Confirm letter or move cursor right", 22, 35, true,
                () -> moveCursor(true));
        body.addView(line);
    }

    private void drawSuggestions() {
        LinearLayout suggestions = row();
        suggestions.setVisibility(View.GONE);
        suggestions.setTag("suggestions");
        for (int i = 0; i < suggestionViews.length; i++) {
            final int at = i;
            TextView suggestion = key("", "Word suggestion " + (i + 1), 14, 34, true,
                    () -> acceptSuggestion(at));
            suggestion.setTextColor(accent);
            suggestionViews[i] = suggestion;
            suggestions.addView(suggestion);
        }
        body.addView(suggestions);
    }

    /**
     * Four left-side rows align with the four phone keypad rows.
     * Cursor arrows now live on the second full-width toolbar row (upper right).
     * Icons (rather than captions) keep the 25% panel touchable on phones.
     */
    private void drawLeftPanel(LinearLayout target, int keyHeight) {
        int utilityHeight = keyHeight;

        LinearLayout mode = row();
        add(mode, passwordField ? "SECURE" : (t9Mode ? "T9 / ABC" : "ABC / T9"),
                "Switch ABC multi-tap and T9 predictive typing", 12, utilityHeight,
                true, () -> {
                    if (passwordField) return;
                    finishT9();
                    finishMultiTap();
                    t9Mode = !t9Mode;
                    prefs.edit().putBoolean("t9_mode", t9Mode).apply();
                    panel = "keys";
                    buildKeyboard();
                });
        target.addView(mode);

        LinearLayout dictionaryAndSymbols = row();
        add(dictionaryAndSymbols, "+", "Save current word to personal dictionary",
                19, utilityHeight, true, this::addCurrentWord);
        add(dictionaryAndSymbols, "!? #", "Symbols panel",
                12, utilityHeight, true, () -> {
                    finishMultiTap();
                    finishT9();
                    panel = "symbols".equals(panel) ? "keys" : "symbols";
                    buildKeyboard();
                });
        target.addView(dictionaryAndSymbols);

        LinearLayout emojiAndClipboard = row();
        add(emojiAndClipboard, "☺", "Emoji panel", 20, utilityHeight, true,
                () -> {
                    finishMultiTap();
                    finishT9();
                    panel = "emoji".equals(panel) ? "keys" : "emoji";
                    buildKeyboard();
                });
        add(emojiAndClipboard, "⎘", "Paste clipboard", 19, utilityHeight, true,
                this::pasteClipboard);
        target.addView(emojiAndClipboard);

        LinearLayout switchAndSettings = row();
        add(switchAndSettings, "🌐", "Switch to another installed keyboard",
                17, utilityHeight, true, this::showKeyboardPicker);
        add(switchAndSettings, "⚙", "Pulse Keyboard settings",
                19, utilityHeight, true, () -> {
                    finishMultiTap();
                    finishT9();
                    Intent intent = new Intent(this, SettingsActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                });
        target.addView(switchAndSettings);
    }

    private void drawNumberGrid(LinearLayout target) {
        int height = keyHeight();
        for (int line = 0; line < 3; line++) {
            LinearLayout digitRow = row();
            for (int column = 0; column < 3; column++) {
                int digit = line * 3 + column + 1;
                String letters = KEYS[digit].toUpperCase(Locale.ROOT);
                String display = numericMode ? String.valueOf(digit)
                        : digit + "\n" + (digit == 1 ? ".,!?" : letters);
                TextView button = key(display, "Key " + digit + ": " + letters,
                        numericMode ? 21 : 21, height, false, () -> typeDigit(digit));
                button.setOnLongClickListener(v -> {
                    doubleSpace.reset();
                    if (digit == 1 && !numericMode) {
                        finishMultiTap();
                        finishT9();
                        panel = "symbols";
                        buildKeyboard();
                    } else {
                        insertLiteral(String.valueOf(digit));
                    }
                    return true;
                });
                digitRow.addView(button);
            }
            target.addView(digitRow);
        }
        LinearLayout last = row();
        TextView back = key("*  ⌫", "Delete; hold to repeat", 16, height,
                false, this::backspace);
        back.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                stopDeleteRepeat();
                view.setPressed(true);
                backspace();
                repeatedDelete = new Runnable() {
                    @Override public void run() {
                        backspace();
                        handler.postDelayed(this, 85L);
                    }
                };
                handler.postDelayed(repeatedDelete, 440L);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.setPressed(false);
                stopDeleteRepeat();
                return true;
            }
            return true;
        });
        last.addView(back);
        TextView spaceKey = key(numericMode ? "0" : "0\nSPACE", "Space; zero in numeric mode",
                16, height, false, this::space);
        spaceKey.setOnClickListener(v -> space());
        last.addView(spaceKey);
        add(last, "#  ↵", "Enter or next", 16, height, false, this::enter);
        target.addView(last);
    }

    private void drawSymbols(LinearLayout target) {
        String[] symbols = {
            "@", "#", "$", "%", "&", "*", "(", ")", "-",
            "+", "=", "/", ":", ";", "'", "\"", "?", "!",
            ".", ",", "_", "€", "₱", "✓"
        };
        for (int i = 0; i < symbols.length; i += 6) {
            LinearLayout line = row();
            for (int j = i; j < i + 6; j++) {
                String literal = symbols[j];
                add(line, literal, "Insert " + literal, 18, 41, false,
                        () -> insertLiteral(literal));
            }
            target.addView(line);
        }
    }

    private void drawEmoji(LinearLayout target) {
        ArrayList<String> all = new ArrayList<>();
        String recent = prefs.getString("recent_emojis", "");
        if (!recent.isEmpty()) {
            for (String entry : recent.split("\\|")) {
                if (!entry.isEmpty() && !all.contains(entry)) all.add(entry);
            }
        }
        for (String emoji : EMOJI) if (!all.contains(emoji)) all.add(emoji);
        for (int start = 0; start < 24; start += 6) {
            LinearLayout line = row();
            for (int j = start; j < start + 6; j++) {
                final String chosen = all.get(j);
                add(line, chosen, "Insert emoji", 21, 41, false, () -> {
                    insertLiteral(chosen);
                    rememberEmoji(chosen);
                });
            }
            target.addView(line);
        }
    }

    private void rememberEmoji(String emoji) {
        ArrayList<String> recent = new ArrayList<>();
        recent.add(emoji);
        for (String old : prefs.getString("recent_emojis", "").split("\\|")) {
            if (!old.isEmpty() && !recent.contains(old) && recent.size() < 6) {
                recent.add(old);
            }
        }
        StringBuilder saved = new StringBuilder();
        for (String item : recent) {
            if (saved.length() > 0) saved.append('|');
            saved.append(item);
        }
        prefs.edit().putString("recent_emojis", saved.toString()).apply();
    }

    private void showKeyboardPicker() {
        finishT9();
        finishMultiTap();
        InputMethodManager manager =
                (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.showInputMethodPicker();
    }

    private void stopDeleteRepeat() {
        if (repeatedDelete != null) handler.removeCallbacks(repeatedDelete);
        repeatedDelete = null;
    }

    private void stopTapTimer() {
        if (settleTap != null) handler.removeCallbacks(settleTap);
        settleTap = null;
    }

    private void clearState() {
        doubleSpace.reset();
        stopTapTimer();
        t9Digits = "";
        multiTapEngine.confirm();
        pendingLetter = "";
        t9Uppercase = false;
    }

    private void finishT9() {
        if (!t9Digits.isEmpty()) {
            InputConnection input = getCurrentInputConnection();
            if (input != null) input.finishComposingText();
            t9Digits = "";
        }
    }

    private void finishMultiTap() {
        stopTapTimer();
        multiTapEngine.confirm();
        pendingLetter = "";
    }

    private void scheduleTapCommit() {
        stopTapTimer();
        settleTap = () -> {
            multiTapEngine.confirm();
            pendingLetter = "";
            updateSuggestions();
            settleTap = null;
        };
        handler.postDelayed(settleTap, MultiTapEngine.CYCLE_WINDOW_MS);
    }

    private void typeDigit(int digit) {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        if (numericMode) {
            insertLiteral(String.valueOf(digit));
            return;
        }
        if (digit == 1) {
            multiTap(digit);
        } else if (t9Mode && !passwordField) {
            finishMultiTap();
            if (t9Digits.isEmpty()) {
                t9Uppercase = shift;
                shift = false;
            }
            t9Digits += digit;
            updateT9Composition();
            updateSuggestions();
        } else {
            multiTap(digit);
        }
    }

    private void multiTap(int digit) {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        finishT9();
        long now = SystemClock.uptimeMillis();
        MultiTapEngine.Tap tap = multiTapEngine.onDigit(digit, now, shift);
        boolean cycle = tap.cyclesExisting && !pendingLetter.isEmpty();

        // When an editor moved the cursor between taps, never erase unrelated text.
        // Some password editors intentionally suppress surrounding-text reads.
        if (cycle && !passwordField) {
            CharSequence before = input.getTextBeforeCursor(1, 0);
            if (before != null && (before.length() != 1
                    || !pendingLetter.contentEquals(before))) {
                multiTapEngine.confirm();
                tap = multiTapEngine.onDigit(digit, now, shift);
                cycle = false;
            }
        }

        stopTapTimer();
        // Commit a visible character immediately. On a second/third press,
        // replace precisely that last character instead of appending. This is
        // more compatible with chat input fields than relying on composing spans.
        input.beginBatchEdit();
        try {
            if (cycle) {
                if (!input.deleteSurroundingTextInCodePoints(1, 0)) {
                    input.deleteSurroundingText(1, 0);
                }
            }
            input.commitText(tap.letter, 1);
        } finally {
            input.endBatchEdit();
        }
        pendingLetter = tap.letter;
        if (!cycle) shift = false;
        scheduleTapCommit();
        updateSuggestions();
    }

    private void updateT9Composition() {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        if (t9Digits.isEmpty()) {
            input.setComposingText("", 1);
            input.finishComposingText();
            return;
        }
        List<String> options = T9Engine.suggest(t9Digits, WordRepository.all(this), 3);
        String candidate = options.isEmpty() ? t9Digits : options.get(0);
        if (t9Uppercase && !candidate.isEmpty()) {
            candidate = Character.toUpperCase(candidate.charAt(0))
                    + candidate.substring(1);
        }
        input.setComposingText(candidate, 1);
    }

    private void insertLiteral(String value) {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        finishT9();
        finishMultiTap();
        clearState();
        input.commitText(value, 1);
        updateSuggestions();
    }

    private void space() {
        if (numericMode) {
            insertLiteral("0");
            return;
        }
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        finishT9();
        finishMultiTap();
        t9Uppercase = false;
        boolean eligible = acceptsDoubleSpacePeriod();
        CharSequence selection = eligible ? input.getSelectedText(0) : null;
        eligible = eligible && (selection == null || selection.length() == 0);
        CharSequence before = passwordField ? null
                : input.getTextBeforeCursor(eligible ? DoubleSpacePeriod.CONTEXT_LENGTH : 1, 0);
        CharSequence after = eligible ? input.getTextAfterCursor(1, 0) : null;
        long now = SystemClock.uptimeMillis();
        if (!eligible) doubleSpace.reset();

        if (eligible && doubleSpace.shouldReplace(before, after, now)) {
            boolean replaced = false;
            input.beginBatchEdit();
            try {
                if (input.deleteSurroundingText(1, 0)) {
                    replaced = input.commitText(". ", 1);
                }
            } finally {
                input.endBatchEdit();
            }
            if (replaced) {
                shift = false;
                updateSuggestions();
                return;
            }
        }

        boolean committed = input.commitText(" ", 1);
        if (eligible && committed) doubleSpace.recordSpace(before, after, now);
        shift = false;
        updateSuggestions();
    }

    private boolean acceptsDoubleSpacePeriod() {
        if (passwordField || editor == null) return false;
        int type = editor.inputType;
        if ((type & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        return variation != InputType.TYPE_TEXT_VARIATION_URI
                && variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                && variation != InputType.TYPE_TEXT_VARIATION_FILTER;
    }

    private void enter() {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        finishT9();
        finishMultiTap();
        clearState();
        int kind = editor == null ? InputType.TYPE_CLASS_TEXT
                : (editor.inputType & InputType.TYPE_MASK_CLASS);
        int action = editor == null ? EditorInfo.IME_ACTION_NONE
                : (editor.imeOptions & EditorInfo.IME_MASK_ACTION);
        boolean textReturn = kind == InputType.TYPE_CLASS_TEXT
                && (action == EditorInfo.IME_ACTION_NONE
                || action == EditorInfo.IME_ACTION_SEND
                || (editor.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0);
        if (textReturn) {
            input.commitText("\n", 1);
        } else if (action == EditorInfo.IME_ACTION_DONE
                || action == EditorInfo.IME_ACTION_GO
                || action == EditorInfo.IME_ACTION_SEND
                || action == EditorInfo.IME_ACTION_SEARCH
                || action == EditorInfo.IME_ACTION_NEXT
                || action == EditorInfo.IME_ACTION_PREVIOUS) {
            input.performEditorAction(action);
        } else {
            sendKey(input, KeyEvent.KEYCODE_ENTER);
        }
        shift = false;
        updateSuggestions();
    }

    private void backspace() {
        doubleSpace.reset();
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        if (t9Mode && !passwordField && !t9Digits.isEmpty()) {
            t9Digits = t9Digits.substring(0, t9Digits.length() - 1);
            updateT9Composition();
        } else {
            finishMultiTap();
            clearState();
            CharSequence selected = passwordField ? null : input.getSelectedText(0);
            if (passwordField) sendKey(input, KeyEvent.KEYCODE_DEL);
            else if (selected != null && selected.length() > 0) input.commitText("", 1);
            else input.deleteSurroundingTextInCodePoints(1, 0);
        }
        updateSuggestions();
    }

    private void moveCursor(boolean right) {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;
        if (right && multiTapEngine.hasPending()) {
            finishMultiTap(); // Confirm active letter without moving.
            updateSuggestions();
            return;
        }
        if (right && !t9Digits.isEmpty()) {
            finishT9(); // Confirm active T9 candidate without moving.
            updateSuggestions();
            return;
        }
        finishT9();
        finishMultiTap();
        clearState();
        sendKey(input, right ? KeyEvent.KEYCODE_DPAD_RIGHT
                : KeyEvent.KEYCODE_DPAD_LEFT);
        updateSuggestions();
    }

    private void sendKey(InputConnection input, int code) {
        input.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        input.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private String currentWord() {
        InputConnection input = getCurrentInputConnection();
        if (input == null) return "";
        CharSequence before = input.getTextBeforeCursor(48, 0);
        if (before == null) return "";
        String text = before.toString();
        int start = text.length();
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) {
            start--;
        }
        return text.substring(start);
    }

    private void updateSuggestions() {
        for (TextView letter : letters) {
            String lower = (String) letter.getTag();
            String value = shift ? lower.toUpperCase(Locale.US) : lower;
            letter.setText(value);
            letter.setContentDescription(value);
        }
        if (shiftKey != null) {
            boolean active = shift || (!t9Digits.isEmpty() && t9Uppercase);
            shiftKey.setText(active ? "⇧●" : "⇧");
            shiftKey.setContentDescription(active ? "Shift active" : "Shift / uppercase");
        }
        if (suggestionViews[0] == null) return;
        List<String> options = Collections.emptyList();
        if (!passwordField && !numericMode) {
            List<String> words = WordRepository.all(this);
            if (t9Mode && !t9Digits.isEmpty()) options = T9Engine.suggest(t9Digits, words, 3);
            else if (!t9Mode || qwerty) options = T9Engine.completePrefix(currentWord(), words, 3);
        }
        boolean hasSuggestions = false;
        for (int i = 0; i < suggestionViews.length; i++) {
            String word = i < options.size() ? options.get(i) : "";
            TextView view = suggestionViews[i];
            view.setText(word);
            view.setVisibility(word.isEmpty() ? View.INVISIBLE : View.VISIBLE);
            view.setTag(word);
            hasSuggestions |= !word.isEmpty();
        }
        if (body != null) {
            for (int i = 0; i < body.getChildCount(); i++) {
                View child = body.getChildAt(i);
                if ("suggestions".equals(child.getTag())) {
                    child.setVisibility(hasSuggestions ? View.VISIBLE : View.GONE);
                    break;
                }
            }
        }
    }

    private void acceptSuggestion(int index) {
        if (passwordField || index < 0 || index >= suggestionViews.length) return;
        Object tag = suggestionViews[index].getTag();
        if (!(tag instanceof String) || ((String) tag).isEmpty()) return;
        String word = (String) tag;
        InputConnection input = getCurrentInputConnection();
        if (input == null) return;

        if (t9Mode && !t9Digits.isEmpty()) {
            String accepted = t9Uppercase
                    ? Character.toUpperCase(word.charAt(0)) + word.substring(1)
                    : word;
            input.setComposingText(accepted, 1);
            input.finishComposingText();
        } else {
            finishMultiTap();
            String typed = currentWord();
            if (!typed.isEmpty()) {
                if (Character.isUpperCase(typed.charAt(0))) {
                    word = Character.toUpperCase(word.charAt(0)) + word.substring(1);
                }
                input.deleteSurroundingText(typed.length(), 0);
            }
            input.commitText(word, 1);
        }
        clearState();
        shift = false;
        input.commitText(" ", 1);
        updateSuggestions();
    }

    private void pasteClipboard() {
        if (passwordField) return;
        ClipboardManager manager =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager == null || !manager.hasPrimaryClip()) return;
        ClipData clip = manager.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return;
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        if (text != null && text.length() > 0) insertLiteral(text.toString());
    }

    private void addCurrentWord() {
        if (passwordField) return;
        finishMultiTap();
        if (WordRepository.addPersonal(this, currentWord())) updateSuggestions();
    }
}
