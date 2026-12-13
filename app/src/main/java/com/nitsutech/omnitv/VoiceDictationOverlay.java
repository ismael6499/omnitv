package com.nitsutech.omnitv;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

final class VoiceDictationOverlay {
    interface InsertListener { boolean onInsert(String text); }

    private static final int LANG_COUNT = 5;

    private final Context context;
    private final boolean reviewBeforeInsert;
    private int languageIndex;
    private boolean allowKorean;
    private boolean allowJapanese;
    private final InsertListener insertListener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WindowManager windowManager;
    private LinearLayout root;
    private TextView languageBar;
    private TextView languageHint;
    private GradientDrawable languageBarBg;
    private TextView status;
    private EditText textInput;
    private Button primaryButton;
    private Button secondaryButton;
    private SpeechRecognizer recognizer;
    private boolean attached;
    private boolean destroyed;
    private boolean focusableMode;
    private int listeningGeneration = 0;

    private final Runnable restartListeningRunnable = this::startListening;
    private final Runnable resetLangHighlightRunnable = () -> applyLanguageBarStyle(languageBar != null && languageBar.hasFocus());

    VoiceDictationOverlay(Context context, boolean reviewBeforeInsert, int languageIndex,
                          boolean allowKorean, boolean allowJapanese, InsertListener insertListener) {
        Context localized = I18n.getLocalizedContext(context);
        this.context = localized != null ? localized : context;
        this.reviewBeforeInsert = reviewBeforeInsert;
        this.languageIndex = Math.max(0, Math.min(LANG_COUNT - 1, languageIndex));
        this.allowKorean = allowKorean;
        this.allowJapanese = allowJapanese;
        this.insertListener = insertListener;
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isShowing() { return attached && !destroyed; }

    boolean isFocusableMode() { return focusableMode; }

    boolean onKeyEvent(KeyEvent event) {
        if (!isShowing() || focusableMode) return false;
        int keyCode = event.getKeyCode();
        int action = event.getAction();
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                cycleLanguage(-1, true);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                cycleLanguage(1, true);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            return true;
        }
        return false;
    }

    void show() {
        if (windowManager == null || !SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, R.string.dictation_error, Toast.LENGTH_SHORT).show();
            return;
        }
        if (context.checkCallingOrSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, R.string.dictation_permission, Toast.LENGTH_LONG).show();
            return;
        }
        buildView();
        focusableMode = false;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.min(context.getResources().getDisplayMetrics().widthPixels - dp(48), dp(620)),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        try {
            windowManager.addView(root, params);
            attached = true;
            startListening();
        } catch (Exception e) {
            Toast.makeText(context, R.string.dictation_error, Toast.LENGTH_SHORT).show();
            dismiss();
        }
    }

    void dismiss() {
        if (destroyed) return;
        destroyed = true;
        listeningGeneration++;
        handler.removeCallbacksAndMessages(null);
        destroyRecognizer();
        if (attached && root != null) {
            try { windowManager.removeView(root); } catch (Exception ignored) {}
        }
        attached = false;
        focusableMode = false;
        root = null;
    }

    private void buildView() {
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(18), dp(22), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(32, 36, 44));
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), Color.rgb(90, 125, 170));
        root.setBackground(bg);

        TextView title = new TextView(context);
        title.setText(R.string.action_dictation);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        languageBar = new TextView(context);
        languageBar.setTextColor(Color.rgb(227, 242, 253));
        languageBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        languageBar.setTypeface(null, Typeface.BOLD);
        languageBar.setGravity(Gravity.CENTER);
        languageBar.setPadding(dp(14), dp(8), dp(14), dp(8));
        languageBar.setFocusable(false);
        languageBar.setClickable(false);
        languageBarBg = new GradientDrawable();
        languageBarBg.setCornerRadius(dp(10));
        languageBar.setBackground(languageBarBg);
        applyLanguageBarStyle(false);
        languageBar.setOnFocusChangeListener((v, hasFocus) -> applyLanguageBarStyle(hasFocus));
        languageBar.setOnClickListener(v -> {
            if (focusableMode && textInput.getVisibility() != View.VISIBLE) {
                retryListening();
            }
        });
        languageBar.setOnKeyListener((v, keyCode, event) -> {
            if (!focusableMode || textInput.getVisibility() == View.VISIBLE) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    cycleLanguage(-1, false);
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    cycleLanguage(1, false);
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    retryListening();
                }
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams langLp = new LinearLayout.LayoutParams(-1, -2);
        langLp.topMargin = dp(10);
        root.addView(languageBar, langLp);

        languageHint = new TextView(context);
        languageHint.setText(R.string.dictation_lang_hint);
        languageHint.setTextColor(Color.rgb(160, 175, 195));
        languageHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        languageHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-1, -2);
        hintLp.topMargin = dp(4);
        root.addView(languageHint, hintLp);

        updateLanguageBarText();

        status = new TextView(context);
        status.setText(R.string.dictation_listening);
        status.setTextColor(Color.rgb(138, 180, 248));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-1, -2);
        statusLp.topMargin = dp(10);
        root.addView(status, statusLp);

        textInput = new EditText(context);
        textInput.setTextColor(Color.WHITE);
        textInput.setHintTextColor(Color.LTGRAY);
        textInput.setHint(R.string.dictation_listening);
        textInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        textInput.setMinLines(2);
        textInput.setMaxLines(4);
        textInput.setGravity(Gravity.TOP | Gravity.START);
        textInput.setVisibility(View.GONE);
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(-1, -2);
        editLp.topMargin = dp(8);
        root.addView(textInput, editLp);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(-1, -2);
        buttonsLp.topMargin = dp(12);
        root.addView(buttons, buttonsLp);
        primaryButton = new Button(context);
        secondaryButton = new Button(context);
        buttons.addView(primaryButton);
        buttons.addView(secondaryButton);
        primaryButton.setVisibility(View.GONE);
        secondaryButton.setVisibility(View.GONE);
    }

    private void cycleLanguage(int delta, boolean restartListening) {
        if (destroyed) return;
        languageIndex = (languageIndex + delta + LANG_COUNT) % LANG_COUNT;
        if (languageIndex == 3) allowKorean = true;
        if (languageIndex == 4) allowJapanese = true;
        SharedPreferences prefs = context.getSharedPreferences(ButtonMappingService.OVERLAY_PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = prefs.edit().putInt("dictation_language_idx", languageIndex);
        if (languageIndex == 3) ed.putBoolean("dictation_korean_enabled", true);
        if (languageIndex == 4) ed.putBoolean("dictation_japanese_enabled", true);
        ed.apply();

        updateLanguageBarText();
        flashLanguageBarHighlight();
        if (restartListening) {
            listeningGeneration++;
            handler.removeCallbacks(restartListeningRunnable);
            destroyRecognizer();
            setStatus(R.string.dictation_listening);
            handler.postDelayed(restartListeningRunnable, 220);
        }
    }

    private void updateLanguageBarText() {
        if (languageBar == null) return;
        String[] langs = context.getResources().getStringArray(R.array.dictation_languages);
        String name = (languageIndex >= 0 && languageIndex < langs.length) ? langs[languageIndex] : "";
        languageBar.setText(context.getString(R.string.dictation_lang_pill, name));
    }

    private void applyLanguageBarStyle(boolean focused) {
        if (languageBarBg == null) return;
        languageBarBg.setColor(focused ? Color.rgb(48, 68, 98) : Color.rgb(40, 48, 62));
        languageBarBg.setStroke(dp(focused ? 2 : 1), focused ? Color.rgb(138, 180, 248) : Color.rgb(90, 125, 170));
    }

    private void flashLanguageBarHighlight() {
        if (languageBarBg == null) return;
        handler.removeCallbacks(resetLangHighlightRunnable);
        languageBarBg.setColor(Color.rgb(48, 68, 98));
        languageBarBg.setStroke(dp(2), Color.rgb(138, 180, 248));
        handler.postDelayed(resetLangHighlightRunnable, 350);
    }

    private void retryListening() {
        if (destroyed || root == null) return;
        hideFocusable();
        if (languageBar != null) {
            languageBar.setFocusable(false);
            languageBar.setClickable(false);
            languageBar.setVisibility(View.VISIBLE);
        }
        if (languageHint != null) languageHint.setVisibility(View.VISIBLE);
        primaryButton.setVisibility(View.GONE);
        secondaryButton.setVisibility(View.GONE);
        setStatus(R.string.dictation_listening);
        startListening();
    }

    private void startListening() {
        if (destroyed || !attached) return;
        handler.removeCallbacks(restartListeningRunnable);
        destroyRecognizer();
        final int gen = ++listeningGeneration;
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context.getApplicationContext());
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (destroyed || gen != listeningGeneration) return;
                    setStatus(R.string.dictation_listening);
                }
                @Override public void onBeginningOfSpeech() {
                    if (destroyed || gen != listeningGeneration) return;
                    setStatus(R.string.dictation_detecting);
                }
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    if (destroyed || gen != listeningGeneration) return;
                    setStatus(R.string.dictation_detecting);
                }
                @Override public void onError(int error) {
                    if (destroyed || gen != listeningGeneration) return;
                    showRetry();
                }
                @Override public void onResults(Bundle results) {
                    if (destroyed || gen != listeningGeneration) return;
                    ArrayList<String> matches = results != null ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (matches == null || matches.isEmpty() || matches.get(0).trim().isEmpty()) showRetry();
                    else handleResult(matches.get(0).trim());
                }
                @Override public void onPartialResults(Bundle partialResults) {
                    if (destroyed || gen != listeningGeneration) return;
                    ArrayList<String> matches = partialResults != null ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (matches != null && !matches.isEmpty() && status != null) status.setText(matches.get(0));
                }
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            if (languageIndex == 0) {
                ArrayList<String> languages = new ArrayList<>();
                languages.add("es-ES");
                languages.add("en-US");
                if (allowKorean) languages.add("ko-KR");
                if (allowJapanese) languages.add("ja-JP");
                if (Build.VERSION.SDK_INT >= 34) {
                    intent.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED);
                    intent.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, languages);
                } else {
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
                }
            } else {
                String[] tags = {"", "es-ES", "en-US", "ko-KR", "ja-JP"};
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tags[languageIndex]);
            }
            recognizer.startListening(intent);
        } catch (Exception e) {
            showRetry();
        }
    }

    private void handleResult(String text) {
        listeningGeneration++;
        destroyRecognizer();
        if (reviewBeforeInsert) {
            if (languageBar != null) {
                languageBar.setFocusable(false);
                languageBar.setClickable(false);
                languageBar.setVisibility(View.GONE);
            }
            if (languageHint != null) languageHint.setVisibility(View.GONE);
            setStatus(R.string.action_dictation);
            textInput.setText(text);
            textInput.setVisibility(View.VISIBLE);
            showFocusable();
            primaryButton.setText(R.string.dictation_insert);
            secondaryButton.setText(R.string.dictation_cancel);
            primaryButton.setVisibility(View.VISIBLE);
            secondaryButton.setVisibility(View.VISIBLE);
            primaryButton.setOnClickListener(v -> tryInsert(textInput.getText().toString()));
            secondaryButton.setOnClickListener(v -> dismiss());
            textInput.requestFocus();
        } else {
            tryInsert(text);
        }
    }

    private void tryInsert(String text) {
        if (attached) {
            try { windowManager.removeView(root); } catch (Exception ignored) {}
            attached = false;
        }
        handler.postDelayed(() -> {
            if (destroyed) return;
            boolean inserted = insertListener != null && insertListener.onInsert(text);
            if (inserted) {
                dismiss();
            } else {
                if (languageBar != null) {
                    languageBar.setFocusable(false);
                    languageBar.setClickable(false);
                    languageBar.setVisibility(View.GONE);
                }
                if (languageHint != null) languageHint.setVisibility(View.GONE);
                setStatus(R.string.dictation_error);
                textInput.setText(text);
                textInput.setVisibility(View.VISIBLE);
                showFocusable();
                primaryButton.setText(R.string.dictation_copy);
                secondaryButton.setText(R.string.dictation_cancel);
                primaryButton.setVisibility(View.VISIBLE);
                secondaryButton.setVisibility(View.VISIBLE);
                primaryButton.setOnClickListener(v -> copyText(textInput.getText().toString()));
                secondaryButton.setOnClickListener(v -> dismiss());
                textInput.requestFocus();
            }
        }, 180);
    }

    private void showRetry() {
        listeningGeneration++;
        destroyRecognizer();
        if (destroyed || root == null) return;
        setStatus(R.string.dictation_error);
        if (languageBar != null) {
            languageBar.setVisibility(View.VISIBLE);
            languageBar.setFocusable(true);
            languageBar.setClickable(true);
        }
        if (languageHint != null) languageHint.setVisibility(View.VISIBLE);
        showFocusable();
        primaryButton.setText(R.string.dictation_retry);
        secondaryButton.setText(R.string.dictation_cancel);
        primaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setVisibility(View.VISIBLE);
        primaryButton.setOnClickListener(v -> retryListening());
        secondaryButton.setOnClickListener(v -> dismiss());
        primaryButton.requestFocus();
    }

    private void copyText(String text) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("OmniTV dictation", text));
        Toast.makeText(context, R.string.dictation_copy, Toast.LENGTH_SHORT).show();
        dismiss();
    }

    private void showFocusable() {
        if (root == null) return;
        focusableMode = true;
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) root.getLayoutParams();
        if (params == null) return;
        params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try {
            if (attached) windowManager.updateViewLayout(root, params);
            else { windowManager.addView(root, params); attached = true; }
        } catch (Exception ignored) {}
        root.setFocusableInTouchMode(true);
        root.requestFocus();
    }

    private void hideFocusable() {
        focusableMode = false;
        if (!attached || root == null) return;
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) root.getLayoutParams();
        params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try { windowManager.updateViewLayout(root, params); } catch (Exception ignored) {}
    }

    private void setStatus(int resId) { if (status != null) status.setText(resId); }
    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try { recognizer.cancel(); } catch (Exception ignored) {}
            try { recognizer.destroy(); } catch (Exception ignored) {}
            recognizer = null;
        }
    }
}
