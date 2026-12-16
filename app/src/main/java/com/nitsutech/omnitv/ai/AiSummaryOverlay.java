package com.nitsutech.omnitv.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.nitsutech.omnitv.ButtonMappingService;
import com.nitsutech.omnitv.I18n;
import com.nitsutech.omnitv.MediaNotificationListener;
import com.nitsutech.omnitv.R;
import com.nitsutech.omnitv.vot.VotCue;
import com.nitsutech.omnitv.vot.VotTrack;
import com.nitsutech.omnitv.vot.YouTubeCaptionFetcher;

import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public class AiSummaryOverlay {
    private static final String TAG = "AiSummaryOverlay";
    private static AiSummaryOverlay instance;

    private View overlayView;
    private WindowManager windowManager;
    private boolean isShowing = false;

    private TextView textVideoTitle;
    private TextView textStatus;
    private ScrollView scrollContent;
    private TextView textAiWelcome;
    private LinearLayout containerAiChips;
    private LinearLayout layoutSuggestedSection;
    private LinearLayout containerSuggested;
    private TextView btnSuggested1;
    private TextView btnSuggested2;
    private TextView btnSuggested3;
    private View currentThinkingView;
    private TextView btnAiReset;
    private TextView btnAiMic;
    private TextView btnAiPlayPause;
    private TextView btnAiChatLang;
    private TextView btnAiWebSearch;
    private TextView btnPillVisionScan;
    private TextView btnPillWebSearch;
    private TextView btnPillSummary;
    private TextView btnPillKeyPoints;
    private TextView btnPillConclusions;
    private TextView btnPillMoments;
    private TextView btnPillSubtitles;
    private View dialogSubtitlesOverlay;
    private LinearLayout panelAiSubtitles;
    private TextView txtSubtitlesHeader;
    private TextView txtSubtitlesInfo;
    private LinearLayout containerSubtitleTracks;
    private View layoutSubtitlesLoading;
    private TextView txtSubtitlesLoadingMsg;
    private View btnSubtitlesClose;
    private View layoutSubtitlesEmpty;
    private TextView txtNoSubtitles;
    private View btnRetrySubtitles;
    private final List<YouTubeCaptionFetcher.CaptionTrackMeta> availableSubtitleTracks = new ArrayList<>();
    private YouTubeCaptionFetcher.CaptionTrackMeta selectedSubtitleTrack = null;
    private boolean isTranscriptLoading = false;

    // Vision Panel views
    private LinearLayout panelAiVisionOptions;
    private TextView txtVisionHeader;
    private TextView btnVisionOptTranslate;
    private TextView btnVisionTargetLang;
    private TextView btnVisionOptObjects;
    private TextView btnVisionOptPlaces;
    private TextView btnVisionClose;
    private FrameLayout lensOverlayWindowView = null;
    private List<AiSummaryEngine.LensBoxItem> activeLensBoxes = new ArrayList<>();
    private final List<View> renderedLensBadgeViews = new ArrayList<>();
    private int selectedLensBadgeIndex = -1;

    // Internal Filters
    private View aiMenuDimmerFilter;
    private View aiMenuBlueLightFilter;

    // Language state
    private String uiLanguage = "es";
    private String chatLanguage = "es";
    private boolean visionTargetLangIsEnglish = false;
    private View currentListeningCard;
    private TextView textListeningStatus;
    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private boolean nextPromptWasVoice = false;
    private final Set<String> askedQuestionsSet = new HashSet<>();

    // Persistent conversation state per video
    private static class ChatTurn {
        final boolean isUser;
        final String text;
        final List<AiSummaryEngine.AiPointItem> items;
        final List<String> suggestedQuestions;
        final List<AiSummaryEngine.LensBoxItem> lensBoxes;
        final boolean hasVoiceReplay;

        ChatTurn(boolean isUser, String text, List<AiSummaryEngine.AiPointItem> items, List<String> suggestedQuestions, List<AiSummaryEngine.LensBoxItem> lensBoxes) {
            this(isUser, text, items, suggestedQuestions, lensBoxes, false);
        }

        ChatTurn(boolean isUser, String text, List<AiSummaryEngine.AiPointItem> items, List<String> suggestedQuestions, List<AiSummaryEngine.LensBoxItem> lensBoxes, boolean hasVoiceReplay) {
            this.isUser = isUser;
            this.text = text;
            this.items = items;
            this.suggestedQuestions = suggestedQuestions;
            this.lensBoxes = lensBoxes != null ? lensBoxes : Collections.emptyList();
            this.hasVoiceReplay = hasVoiceReplay;
        }

        ChatTurn(boolean isUser, String text, List<AiSummaryEngine.AiPointItem> items, List<String> suggestedQuestions) {
            this(isUser, text, items, suggestedQuestions, null);
        }
    }

    private String lastVideoTitle = "";
    private String lastVideoId = "";
    private String lastTranscript = "";
    private final List<AiSummaryEngine.ChatMessage> conversationHistory = new ArrayList<>();
    private final List<ChatTurn> recordedTurns = new ArrayList<>();
    private List<String> lastSuggestedQuestions = new ArrayList<>();

    private String currentVideoTitle = "";
    private String currentVideoId = "";
    private String currentTranscript = "";
    private String currentTrackLang = "";
    private int videoGeneration = 0;
    private boolean isDispatchingOverlayKey = false;
    private final ExecutorService fetcherExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Handler mHoldHandler = new Handler(Looper.getMainLooper());
    private int mHoldingKeyCode = -1;
    private int mHoldTickCount = 0;
    private Runnable mHoldRunnable;
    private boolean isOkKeyDown = false;
    private boolean isHoldOkVoiceActive = false;
    private View okClickCandidate = null;
    private final Runnable mHoldOkVoiceRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isOkKeyDown || !isShowing || overlayView == null) return;
            isHoldOkVoiceActive = true;
            Context ctx = overlayView.getContext();
            if (ctx != null) {
                startVoiceInput(ctx);
            }
        }
    };

    public static boolean isVoiceAssistKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOICE_ASSIST
                || keyCode == 231
                || keyCode == KeyEvent.KEYCODE_ASSIST
                || keyCode == 219
                || keyCode == KeyEvent.KEYCODE_SEARCH
                || keyCode == 84
                || keyCode == 170;
    }

    public static synchronized AiSummaryOverlay getInstance() {
        if (instance == null) {
            instance = new AiSummaryOverlay();
        }
        return instance;
    }

    public synchronized void show(Context context) {
        if (isShowing) {
            hide();
            return;
        }

        windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        LayoutInflater inflater = LayoutInflater.from(com.nitsutech.omnitv.I18n.getLocalizedContext(context));
        overlayView = inflater.inflate(R.layout.view_ai_summary_overlay, null);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT
        );

        bindViews(context);
        updateInternalFilters(context);
        updatePlayPauseButtonState();
        applyUiLanguage(context);
        setupKeyListeners();
        detectVideoAndLoadTranscript(context);

        try {
            windowManager.addView(overlayView, params);
            isShowing = true;
            mainHandler.removeCallbacks(videoPollRunnable);
            mainHandler.postDelayed(videoPollRunnable, 1500);
            Log.d(TAG, "AiSummaryOverlay displayed successfully");

            overlayView.post(new Runnable() {
                @Override
                public void run() {
                    if (overlayView != null) {
                        View btnSummary = overlayView.findViewById(R.id.btn_pill_summary);
                        if (btnSummary != null) {
                            btnSummary.requestFocus();
                        }
                    }
                }
            });

            if (isLensOverlayShowing()) {
                renderLensBadgesIntoContainer(lensOverlayWindowView, activeLensBoxes, context);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error adding AiSummaryOverlay to WindowManager", e);
        }
    }

    public synchronized void hideOnlyDrawer() {
        if (!isShowing || overlayView == null || windowManager == null) return;
        stopHoldRepeat();
        mainHandler.removeCallbacks(videoPollRunnable);
        mainHandler.removeCallbacks(mHoldOkVoiceRunnable);
        isOkKeyDown = false;
        isHoldOkVoiceActive = false;
        okClickCandidate = null;
        stopVoiceInput();
        if (speechRecognizer != null) {
            try {
                speechRecognizer.destroy();
            } catch (Exception ignored) {}
            speechRecognizer = null;
        }
        try {
            windowManager.removeView(overlayView);
        } catch (Exception e) {
            Log.e(TAG, "Error removing AiSummaryOverlay", e);
        }
        overlayView = null;
        isShowing = false;
        isTranscriptLoading = false;
        currentThinkingView = null;
        currentListeningCard = null;
        textListeningStatus = null;

        // Re-render lens badges without the 540dp drawer offset so they expand full-screen
        if (isLensOverlayShowing() && ButtonMappingService.instance != null) {
            renderLensBadgesIntoContainer(lensOverlayWindowView, activeLensBoxes, ButtonMappingService.instance);
        }
        Log.d(TAG, "AiSummaryOverlay drawer closed, lens overlay kept on screen");
    }

    public synchronized void hide() {
        hideOnlyDrawer();
        hideLensOverlay();
    }

    public void handleBackPress(Context context) {
        if (isListening) {
            stopVoiceInput();
            return;
        }
        if (isSubtitlesDialogOpen()) {
            closeSubtitlesDialog();
            return;
        }
        if (panelAiVisionOptions != null && panelAiVisionOptions.getVisibility() == View.VISIBLE) {
            panelAiVisionOptions.setVisibility(View.GONE);
            if (btnPillVisionScan != null) btnPillVisionScan.requestFocus();
            return;
        }
        if (isLensOverlayShowing()) {
            // Case 1: Close assistant menu, keep Lens overlay active on screen!
            hideOnlyDrawer();
            boolean isEn = "en".equalsIgnoreCase(uiLanguage);
            Toast.makeText(context, isEn ? "🔤 Press Back to return to AI menu" : "🔤 Presiona Atrás para volver al menú de IA", Toast.LENGTH_SHORT).show();
        } else {
            // Case 3: Close assistant menu and return to video
            hide();
        }
    }

    public boolean isLensOverlayShowing() {
        return lensOverlayWindowView != null && lensOverlayWindowView.isAttachedToWindow() && lensOverlayWindowView.getVisibility() == View.VISIBLE;
    }

    public synchronized void showLensOverlay(List<AiSummaryEngine.LensBoxItem> boxes, Context context) {
        if (context == null || boxes == null || boxes.isEmpty()) return;
        activeLensBoxes = new ArrayList<>(boxes);

        if (windowManager == null) {
            windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        }

        if (lensOverlayWindowView == null) {
            lensOverlayWindowView = new FrameLayout(context);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            renderLensBadgesIntoContainer(lensOverlayWindowView, activeLensBoxes, context);
            try {
                windowManager.addView(lensOverlayWindowView, lp);
                Log.d(TAG, "lensOverlayWindowView added to WindowManager (" + activeLensBoxes.size() + " badges)");
            } catch (Exception e) {
                Log.e(TAG, "Error adding lensOverlayWindowView", e);
            }
        } else {
            lensOverlayWindowView.removeAllViews();
            renderLensBadgesIntoContainer(lensOverlayWindowView, activeLensBoxes, context);
            lensOverlayWindowView.setVisibility(View.VISIBLE);
        }
    }

    public synchronized void hideLensOverlay() {
        selectedLensBadgeIndex = -1;
        renderedLensBadgeViews.clear();
        if (lensOverlayWindowView != null && windowManager != null) {
            try {
                if (lensOverlayWindowView.isAttachedToWindow()) {
                    windowManager.removeView(lensOverlayWindowView);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error removing lensOverlayWindowView", e);
            }
            lensOverlayWindowView = null;
            Log.d(TAG, "lensOverlayWindowView removed from WindowManager");
        }
    }

    public synchronized void toggleLensOverlay(List<AiSummaryEngine.LensBoxItem> boxes, Context context) {
        if (isLensOverlayShowing()) {
            hideLensOverlay();
            boolean isEn = "en".equalsIgnoreCase(uiLanguage);
            Toast.makeText(context, isEn ? "👁️ Screen translations hidden" : "👁️ Traducciones en pantalla ocultas", Toast.LENGTH_SHORT).show();
        } else {
            List<AiSummaryEngine.LensBoxItem> target = (boxes != null && !boxes.isEmpty()) ? boxes : activeLensBoxes;
            showLensOverlay(target, context);
            boolean isEn = "en".equalsIgnoreCase(uiLanguage);
            Toast.makeText(context, isEn ? "👁️ Screen translations active" : "👁️ Traducciones en pantalla activadas", Toast.LENGTH_SHORT).show();
        }
    }

    public boolean isShowing() {
        return isShowing;
    }

    public boolean isDispatchingOverlayKey() {
        return isDispatchingOverlayKey;
    }

    private void bindViews(Context context) {
        textVideoTitle = overlayView.findViewById(R.id.text_ai_video_title);
        textStatus = overlayView.findViewById(R.id.text_ai_status);
        scrollContent = overlayView.findViewById(R.id.scroll_ai_content);
        textAiWelcome = overlayView.findViewById(R.id.text_ai_welcome);
        containerAiChips = overlayView.findViewById(R.id.container_ai_chips);
        layoutSuggestedSection = overlayView.findViewById(R.id.layout_suggested_section);
        containerSuggested = overlayView.findViewById(R.id.container_suggested_questions);
        btnSuggested1 = overlayView.findViewById(R.id.btn_suggested_1);
        btnSuggested2 = overlayView.findViewById(R.id.btn_suggested_2);
        btnSuggested3 = overlayView.findViewById(R.id.btn_suggested_3);
        btnPillSummary = overlayView.findViewById(R.id.btn_pill_summary);
        btnPillKeyPoints = overlayView.findViewById(R.id.btn_pill_key_points);
        btnPillConclusions = overlayView.findViewById(R.id.btn_pill_conclusions);
        btnPillMoments = overlayView.findViewById(R.id.btn_pill_moments);
        btnPillSubtitles = overlayView.findViewById(R.id.btn_pill_subtitles);
        if (btnPillSubtitles != null) {
            btnPillSubtitles.setOnClickListener(v -> toggleSubtitlesPanel(context));
        }

        dialogSubtitlesOverlay = overlayView.findViewById(R.id.dialog_subtitles_overlay);
        if (dialogSubtitlesOverlay != null) {
            dialogSubtitlesOverlay.setVisibility(View.GONE);
            dialogSubtitlesOverlay.setOnClickListener(v -> closeSubtitlesDialog());
        }

        panelAiSubtitles = overlayView.findViewById(R.id.panel_ai_subtitles);
        if (panelAiSubtitles != null) {
            panelAiSubtitles.setOnClickListener(v -> {});
        }
        txtSubtitlesHeader = overlayView.findViewById(R.id.txt_subtitles_header);
        txtSubtitlesInfo = overlayView.findViewById(R.id.txt_subtitles_info);
        containerSubtitleTracks = overlayView.findViewById(R.id.container_subtitle_tracks);
        layoutSubtitlesLoading = overlayView.findViewById(R.id.layout_subtitles_loading);
        txtSubtitlesLoadingMsg = overlayView.findViewById(R.id.txt_subtitles_loading_msg);
        btnSubtitlesClose = overlayView.findViewById(R.id.btn_subtitles_close);
        if (btnSubtitlesClose != null) {
            btnSubtitlesClose.setOnClickListener(v -> closeSubtitlesDialog());
        }
        layoutSubtitlesEmpty = overlayView.findViewById(R.id.layout_subtitles_empty);
        txtNoSubtitles = overlayView.findViewById(R.id.txt_no_subtitles);
        btnRetrySubtitles = overlayView.findViewById(R.id.btn_retry_subtitles);
        if (btnRetrySubtitles != null) {
            btnRetrySubtitles.setOnClickListener(v -> retryFetchSubtitleTracks(context));
        }
        updateSubtitleBadges();

        View btnClose = overlayView.findViewById(R.id.btn_ai_close);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> hide());
        }

        btnAiReset = overlayView.findViewById(R.id.btn_ai_reset);
        if (btnAiReset != null) {
            btnAiReset.setOnClickListener(v -> resetConversation(context));
            btnAiReset.setVisibility(!recordedTurns.isEmpty() ? View.VISIBLE : View.GONE);
        }

        btnAiMic = overlayView.findViewById(R.id.btn_ai_mic);
        if (btnAiMic != null) {
            btnAiMic.setOnClickListener(v -> toggleVoiceInput(context));
        }

        btnAiPlayPause = overlayView.findViewById(R.id.btn_ai_play_pause);
        if (btnAiPlayPause != null) {
            btnAiPlayPause.setOnClickListener(v -> {
                boolean nowPlaying = MediaNotificationListener.togglePlayPause(context);
                btnAiPlayPause.setText(nowPlaying ? "⏸️" : "▶️");
            });
        }

        btnAiChatLang = overlayView.findViewById(R.id.btn_ai_chat_lang);
        if (btnAiChatLang != null) {
            btnAiChatLang.setOnClickListener(v -> {
                String nextLang = "es".equalsIgnoreCase(chatLanguage) ? "en" : "es";
                setChatLanguage(nextLang);
                Toast.makeText(context, "🌐 " + ("es".equalsIgnoreCase(nextLang) ? "Idioma del chat: Español" : "Chat language: English"), Toast.LENGTH_SHORT).show();
            });
        }

        btnAiWebSearch = overlayView.findViewById(R.id.btn_ai_web_search);
        if (btnAiWebSearch != null) {
            SharedPreferences prefs = context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE);
            boolean webOn = prefs.getBoolean("ai_web_search_enabled", true);
            updateWebSearchButtonState(webOn);
            btnAiWebSearch.setOnClickListener(v -> {
                boolean cur = prefs.getBoolean("ai_web_search_enabled", true);
                boolean next = !cur;
                prefs.edit().putBoolean("ai_web_search_enabled", next).apply();
                updateWebSearchButtonState(next);
            });
        }

        // Vision Subpanel Views
        panelAiVisionOptions = overlayView.findViewById(R.id.panel_ai_vision_options);
        txtVisionHeader = overlayView.findViewById(R.id.txt_vision_header);
        btnVisionOptTranslate = overlayView.findViewById(R.id.btn_vision_opt_translate);
        btnVisionTargetLang = overlayView.findViewById(R.id.btn_vision_target_lang);
        btnVisionOptObjects = overlayView.findViewById(R.id.btn_vision_opt_objects);
        btnVisionOptPlaces = overlayView.findViewById(R.id.btn_vision_opt_places);
        btnVisionClose = overlayView.findViewById(R.id.btn_vision_close);

        aiMenuDimmerFilter = overlayView.findViewById(R.id.ai_menu_dimmer_filter);
        aiMenuBlueLightFilter = overlayView.findViewById(R.id.ai_menu_blue_light_filter);

        btnPillVisionScan = overlayView.findViewById(R.id.btn_pill_vision_scan);
        if (btnPillVisionScan != null) {
            btnPillVisionScan.setOnClickListener(v -> {
                if (panelAiVisionOptions != null) {
                    boolean isVis = panelAiVisionOptions.getVisibility() == View.VISIBLE;
                    panelAiVisionOptions.setVisibility(isVis ? View.GONE : View.VISIBLE);
                    if (!isVis && btnVisionOptTranslate != null) {
                        btnVisionOptTranslate.requestFocus();
                    }
                }
            });
        }

        if (btnVisionClose != null) {
            btnVisionClose.setOnClickListener(v -> {
                if (panelAiVisionOptions != null) {
                    panelAiVisionOptions.setVisibility(View.GONE);
                }
                if (btnPillVisionScan != null) {
                    btnPillVisionScan.requestFocus();
                }
            });
        }

        if (btnVisionTargetLang != null) {
            btnVisionTargetLang.setText(visionTargetLangIsEnglish ? "🌐 Destino: EN" : "🌐 Destino: ES");
            btnVisionTargetLang.setOnClickListener(v -> {
                visionTargetLangIsEnglish = !visionTargetLangIsEnglish;
                btnVisionTargetLang.setText(visionTargetLangIsEnglish ? "🌐 Destino: EN" : "🌐 Destino: ES");
            });
        }

        if (btnVisionOptTranslate != null) {
            btnVisionOptTranslate.setOnClickListener(v -> {
                if (panelAiVisionOptions != null) panelAiVisionOptions.setVisibility(View.GONE);
                boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                String targetName = visionTargetLangIsEnglish ? "English" : "Español";
                String prompt = "Target language for translation: " + targetName + ".\n"
                        + "You are a professional visual screen translator (like Google Lens for TV).\n"
                        + "Scan this TV screen frame and detect ALL text visible in video titles, video thumbnails, channel names, descriptions, cards, banners, signs, graphics, and subtitles.\n"
                        + "Translate any detected text that is not in " + targetName + " into natural, accurate " + targetName + ".\n"
                        + "CRITICAL INSTRUCTIONS:\n"
                        + "1. Detect and translate ALL foreign text, especially video titles and thumbnail text/cards across the screen.\n"
                        + "2. If a video title, thumbnail card, sign, or caption is in English (or any other non-" + targetName + " language), ALWAYS translate it into " + targetName + ".\n"
                        + "3. Only omit standalone timestamps (e.g. 12:34) and system clocks.\n"
                        + "4. Group related words on the same line or title into a single bounding box.\n"
                        + "Present a clear, structured list for TV with: Original Text and Translated Text.\n"
                        + "Then, you MUST output the exact delimiter:\n"
                        + AiSummaryEngine.DELIMITER_LENS_BOXES + "\n"
                        + "followed by one line per detected text in format:\n"
                        + "[ymin,xmin,ymax,xmax] | Original: <text> | Translated: <text> | Location: <location>\n"
                        + "where ymin, xmin, ymax, xmax are normalized integers from 0 to 1000 representing the exact bounding box on screen.\n"
                        + AiSummaryEngine.DELIMITER_QUESTIONS + "\n"
                        + "1. [Follow-up question 1]\n"
                        + "2. [Follow-up question 2]\n"
                        + "3. [Follow-up question 3]";

                captureScreenAndExecuteVision(context, prompt, isEn ? "Translate Screen (Lens)" : "Traducir Pantalla (Lens)");
            });
        }

        if (btnVisionOptObjects != null) {
            btnVisionOptObjects.setOnClickListener(v -> {
                if (panelAiVisionOptions != null) panelAiVisionOptions.setVisibility(View.GONE);
                boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                String langName = chatLanguage.equals("es") ? "español" : "English";
                String prompt = "Analyze this TV screen capture. Identify 3 to 6 key objects, items, devices, vehicles, products, or characters visible in the scene.\n"
                        + "Provide a brief description of each object in " + langName + " structured for a TV screen.\n"
                        + "CRITICAL RULES:\n"
                        + "- Completely IGNORE black borders, letterboxing, screen margins, status bars, and clocks.\n"
                        + "- NEVER identify or list 'pantalla en negro', 'black screen', or time indicators as objects. Focus purely on real content and subjects.\n"
                        + "Then you MUST output the exact line:\n"
                        + AiSummaryEngine.DELIMITER_OBJECTS + "\n"
                        + "followed by the names of the detected objects, one per line:\n"
                        + "- Object 1\n"
                        + "- Object 2\n"
                        + AiSummaryEngine.DELIMITER_QUESTIONS + "\n"
                        + "1. [Follow-up question 1]\n"
                        + "2. [Follow-up question 2]\n"
                        + "3. [Follow-up question 3]";

                captureScreenAndExecuteVision(context, prompt, isEn ? "Analyze Objects" : "Analizar Objetos");
            });
        }

        if (btnVisionOptPlaces != null) {
            btnVisionOptPlaces.setOnClickListener(v -> {
                if (panelAiVisionOptions != null) panelAiVisionOptions.setVisibility(View.GONE);
                boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                String langName = chatLanguage.equals("es") ? "español" : "English";
                String prompt = "Analyze this TV screen capture. Identify the location, setting, landmark, city, country, or any famous people, celebrities, or public figures visible in the scene.\n"
                        + "Provide details and context in " + langName + " structured for a TV screen.\n"
                        + AiSummaryEngine.DELIMITER_QUESTIONS + "\n"
                        + "1. [Follow-up question 1]\n"
                        + "2. [Follow-up question 2]\n"
                        + "3. [Follow-up question 3]";

                captureScreenAndExecuteVision(context, prompt, isEn ? "Identify Places / People" : "Identificar Lugar / Personas");
            });
        }

        View root = overlayView.findViewById(R.id.ai_overlay_root);
        if (root != null) {
            root.setOnClickListener(v -> hide());
        }

        View drawer = overlayView.findViewById(R.id.ai_panel_drawer);
        if (drawer != null) {
            drawer.setOnClickListener(v -> { /* Consume clicks inside drawer */ });
        }

        // Quick Preset Pills (Top)
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);
        if (btnPillSummary != null) {
            btnPillSummary.setOnClickListener(v -> {
                if (checkTranscriptLoadingAndNotify(context)) return;
                executePrompt(context, isEn ? "Give a comprehensive summary of this video structured in key points." : "Haz un resumen completo del video estructurado en puntos clave.", false);
            });
        }

        if (btnPillKeyPoints != null) {
            btnPillKeyPoints.setOnClickListener(v -> {
                if (checkTranscriptLoadingAndNotify(context)) return;
                executePrompt(context, isEn ? "What are the key points and main arguments explained in this video?" : "¿Cuáles son los puntos y argumentos clave explicados en este video?", false);
            });
        }

        if (btnPillConclusions != null) {
            btnPillConclusions.setOnClickListener(v -> {
                if (checkTranscriptLoadingAndNotify(context)) return;
                executePrompt(context, isEn ? "What are the key takeaways, conclusions and advice shared in this video?" : "¿Cuáles son las conclusiones finales y consejos que da el autor?", false);
            });
        }

        if (btnPillMoments != null) {
            btnPillMoments.setOnClickListener(v -> {
                if (checkTranscriptLoadingAndNotify(context)) return;
                executePrompt(context, isEn ? "Detail the most important moments or sections of this video with timestamps if available." : "Detalla los momentos o temas más importantes del video con marcas de tiempo si están disponibles.", false);
            });
        }

        btnPillWebSearch = overlayView.findViewById(R.id.btn_pill_web_search);
        if (btnPillWebSearch != null) {
            btnPillWebSearch.setOnClickListener(v -> {
                String q = isEn ? "Search Google for the latest news, updates, background facts and external reviews related to this video topic."
                                : "Busca en Google las últimas noticias, datos de contexto, novedades y reseñas externas sobre el tema de este video.";
                executePrompt(context, q, false);
            });
        }

        // Suggested Follow-up Buttons (Bottom)
        btnSuggested1.setOnClickListener(v -> executePrompt(context, btnSuggested1.getText().toString(), false));
        btnSuggested2.setOnClickListener(v -> executePrompt(context, btnSuggested2.getText().toString(), false));
        btnSuggested3.setOnClickListener(v -> executePrompt(context, btnSuggested3.getText().toString(), false));

        btnSuggested1.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) centerViewInScrollView(v); });
        btnSuggested2.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) centerViewInScrollView(v); });
        btnSuggested3.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) centerViewInScrollView(v); });

        // Initial focus on summary pill
        if (btnPillSummary != null) {
            btnPillSummary.requestFocus();
        }
    }

    private boolean checkTranscriptLoadingAndNotify(Context ctx) {
        if (isTranscriptLoading) {
            Context c = ctx != null ? ctx : (overlayView != null ? overlayView.getContext() : ButtonMappingService.instance);
            if (c != null) {
                Toast.makeText(c, I18n.get(c, R.string.ai_transcript_loading_wait), Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        return false;
    }

    private void setTranscriptButtonsLoading(boolean loading) {
        this.isTranscriptLoading = loading;
        float alpha = loading ? 0.45f : 1.0f;
        if (btnPillSummary != null) btnPillSummary.setAlpha(alpha);
        if (btnPillKeyPoints != null) btnPillKeyPoints.setAlpha(alpha);
        if (btnPillConclusions != null) btnPillConclusions.setAlpha(alpha);
        if (btnPillSubtitles != null) btnPillSubtitles.setAlpha(alpha);
        if (btnPillMoments != null) btnPillMoments.setAlpha(alpha);
    }

    private void setupKeyListeners() {
        // Key events are routed via ButtonMappingService.onKeyEvent and AiSummaryRootLayout.dispatchKeyEvent.
        // Do not attach a root OnKeyListener on overlayView, as calling overlayView.dispatchKeyEvent() from onKeyEvent()
        // would re-enter onKeyEvent() via OnKeyListener and cause a StackOverflowError.
    }

    private void startHoldRepeat(final int keyCode) {
        stopHoldRepeat();
        mHoldingKeyCode = keyCode;
        mHoldTickCount = 0;

        mHoldRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isShowing || mHoldingKeyCode != keyCode || overlayView == null) return;
                mHoldTickCount++;

                handleDpadNavigation(keyCode);

                int nextDelay;
                if (mHoldTickCount > 20) {
                    nextDelay = 20;
                } else if (mHoldTickCount > 10) {
                    nextDelay = 35;
                } else if (mHoldTickCount > 4) {
                    nextDelay = 50;
                } else {
                    nextDelay = 75;
                }
                mHoldHandler.postDelayed(this, nextDelay);
            }
        };
        mHoldHandler.postDelayed(mHoldRunnable, 180);
    }

    private void stopHoldRepeat() {
        mHoldingKeyCode = -1;
        mHoldTickCount = 0;
        if (mHoldRunnable != null) {
            mHoldHandler.removeCallbacks(mHoldRunnable);
            mHoldRunnable = null;
        }
    }

    private void handleDpadNavigation(int keyCode) {
        if (!isShowing || overlayView == null) return;
        View current = overlayView.findFocus();
        int direction = (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) ? View.FOCUS_DOWN : View.FOCUS_UP;
        if (current != null) {
            View next = current.focusSearch(direction);
            if (next != null && next != current) {
                next.requestFocus();
                centerViewInScrollView(next);
            } else if (scrollContent != null) {
                int scrollDelta = (int) (120 * overlayView.getResources().getDisplayMetrics().density);
                scrollContent.smoothScrollBy(0, keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? scrollDelta : -scrollDelta);
            }
        }
    }

    public boolean onKeyEvent(KeyEvent event) {
        if (!isShowing || overlayView == null) return false;

        int keyCode = event.getKeyCode();
        int action = event.getAction();

        if (isVoiceAssistKey(keyCode)) {
            SharedPreferences prefs = overlayView.getContext().getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE);
            int triggerMode = prefs.getInt(AiSummaryEngine.KEY_AI_VOICE_TRIGGER_MODE, AiSummaryEngine.VOICE_TRIGGER_BOTH);
            boolean micEnabled = (triggerMode == AiSummaryEngine.VOICE_TRIGGER_BOTH || triggerMode == AiSummaryEngine.VOICE_TRIGGER_MIC_ONLY);

            if (!micEnabled) {
                return true;
            }

            int interactionMode = prefs.getInt(AiSummaryEngine.KEY_AI_VOICE_INTERACTION_MODE, AiSummaryEngine.VOICE_MODE_TOGGLE);
            Context ctx = overlayView.getContext();

            if (interactionMode == AiSummaryEngine.VOICE_MODE_PUSH_TO_TALK) {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        startVoiceInput(ctx);
                    }
                } else if (action == KeyEvent.ACTION_UP) {
                    stopVoiceInput();
                }
            } else {
                if (action == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        toggleVoiceInput(ctx);
                    }
                }
            }
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN) {
                stopHoldRepeat();
                mainHandler.removeCallbacks(mHoldOkVoiceRunnable);
                isOkKeyDown = false;
                isHoldOkVoiceActive = false;
                okClickCandidate = null;
                handleBackPress(overlayView != null ? overlayView.getContext() : ButtonMappingService.instance);
            }
            return true;
        }

        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            if (isListening) {
                if (action == KeyEvent.ACTION_DOWN) {
                    stopVoiceInput();
                }
                return true;
            }

            if (isSubtitlesDialogOpen()) {
                if (action == KeyEvent.ACTION_DOWN) {
                    View focused = overlayView.findFocus();
                    if (focused != null && focused.isClickable()) {
                        focused.performClick();
                        return true;
                    }
                }
                return true;
            }

            SharedPreferences prefs = overlayView.getContext().getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE);
            int triggerMode = prefs.getInt(AiSummaryEngine.KEY_AI_VOICE_TRIGGER_MODE, AiSummaryEngine.VOICE_TRIGGER_BOTH);
            boolean holdOkEnabled = (triggerMode == AiSummaryEngine.VOICE_TRIGGER_BOTH || triggerMode == AiSummaryEngine.VOICE_TRIGGER_HOLD_OK_ONLY);

            if (!holdOkEnabled) {
                if (action == KeyEvent.ACTION_DOWN) {
                    View focused = overlayView.findFocus();
                    if (focused != null && focused.isClickable()) {
                        focused.performClick();
                        return true;
                    }
                }
                return true;
            }

            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    isOkKeyDown = true;
                    isHoldOkVoiceActive = false;
                    okClickCandidate = overlayView.findFocus();
                    int holdDurationMs = prefs.getInt(AiSummaryEngine.KEY_AI_VOICE_HOLD_DURATION_MS, AiSummaryEngine.DEFAULT_VOICE_HOLD_DURATION_MS);
                    mainHandler.removeCallbacks(mHoldOkVoiceRunnable);
                    mainHandler.postDelayed(mHoldOkVoiceRunnable, holdDurationMs);
                }
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                mainHandler.removeCallbacks(mHoldOkVoiceRunnable);
                if (isHoldOkVoiceActive) {
                    isHoldOkVoiceActive = false;
                    isOkKeyDown = false;
                    okClickCandidate = null;
                    int interactionMode = prefs.getInt(AiSummaryEngine.KEY_AI_VOICE_INTERACTION_MODE, AiSummaryEngine.VOICE_MODE_TOGGLE);
                    if (interactionMode == AiSummaryEngine.VOICE_MODE_PUSH_TO_TALK) {
                        stopVoiceInput();
                    }
                    return true;
                }
                if (isOkKeyDown) {
                    isOkKeyDown = false;
                    View target = (okClickCandidate != null && okClickCandidate.isAttachedToWindow()) ? okClickCandidate : overlayView.findFocus();
                    okClickCandidate = null;
                    if (target != null && target.isClickable()) {
                        target.performClick();
                    }
                    return true;
                }
            }
            return true;
        }

        // Hold repeat for UP/DOWN keys
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0 && !isSubtitlesDialogOpen()) {
                    startHoldRepeat(keyCode);
                }
            } else if (action == KeyEvent.ACTION_UP) {
                stopHoldRepeat();
            }
        }

        if (action == KeyEvent.ACTION_DOWN) {
            if (isOkKeyDown && keyCode != KeyEvent.KEYCODE_DPAD_CENTER && keyCode != KeyEvent.KEYCODE_ENTER && keyCode != KeyEvent.KEYCODE_BUTTON_A) {
                mainHandler.removeCallbacks(mHoldOkVoiceRunnable);
                isOkKeyDown = false;
                okClickCandidate = null;
            }
            View current = overlayView.findFocus();
            if (current == null || !current.isShown() || current == overlayView) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    restoreDefaultFocus();
                    return true;
                }
            }

            if (isSubtitlesDialogOpen()) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (current == btnSubtitlesClose) {
                        View first = findFirstFocusable(containerSubtitleTracks);
                        if (first != null) {
                            first.requestFocus();
                            return true;
                        } else if (btnRetrySubtitles != null && layoutSubtitlesEmpty != null && layoutSubtitlesEmpty.getVisibility() == View.VISIBLE) {
                            btnRetrySubtitles.requestFocus();
                            return true;
                        }
                    } else if (current != null && isViewInside(current, containerSubtitleTracks)) {
                        View next = current.focusSearch(View.FOCUS_DOWN);
                        if (next != null && next != current && isViewInside(next, containerSubtitleTracks)) {
                            next.requestFocus();
                            return true;
                        }
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (current != null && isViewInside(current, containerSubtitleTracks)) {
                        View prev = current.focusSearch(View.FOCUS_UP);
                        if (prev != null && prev != current && isViewInside(prev, containerSubtitleTracks)) {
                            prev.requestFocus();
                            return true;
                        }
                        if (btnSubtitlesClose != null) {
                            btnSubtitlesClose.requestFocus();
                            return true;
                        }
                        return true;
                    } else {
                        if (btnSubtitlesClose != null) {
                            btnSubtitlesClose.requestFocus();
                            return true;
                        }
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return true;
                }
                return true;
            }

            View headerBar = overlayView.findViewById(R.id.container_ai_header_bar);
            View actionPills = overlayView.findViewById(R.id.container_action_pills);

            // DPAD_RIGHT: Forward section progression (Header -> Pills -> Chat -> Suggested)
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (current != null) {
                    // In Header Bar: navigate right inside header; if at the end of header, jump to Action Pills!
                    if (isViewInside(current, headerBar)) {
                        if (headerBar instanceof ViewGroup) {
                            ViewGroup headerGroup = (ViewGroup) headerBar;
                            int currentIdx = headerGroup.indexOfChild(current);
                            View nextFocusable = null;
                            for (int i = currentIdx + 1; i < headerGroup.getChildCount(); i++) {
                                View child = headerGroup.getChildAt(i);
                                if (child.getVisibility() == View.VISIBLE && child.isFocusable()) {
                                    nextFocusable = child;
                                    break;
                                }
                            }
                            if (nextFocusable != null) {
                                nextFocusable.requestFocus();
                                return true;
                            }
                        }
                        View target = btnPillVisionScan != null && btnPillVisionScan.getVisibility() == View.VISIBLE
                                ? btnPillVisionScan
                                : overlayView.findViewById(R.id.btn_pill_summary);
                        if (target != null) {
                            target.requestFocus();
                            return true;
                        }
                    }
                    // In Action Pills: navigate right inside pills; if at the end of pills, jump down to Chat conversation!
                    else if (isViewInside(current, actionPills)) {
                        if (actionPills instanceof ViewGroup) {
                            ViewGroup pillsGroup = (ViewGroup) actionPills;
                            View directChild = current;
                            while (directChild != null && directChild.getParent() != pillsGroup) {
                                if (directChild.getParent() instanceof View) {
                                    directChild = (View) directChild.getParent();
                                } else {
                                    directChild = null;
                                    break;
                                }
                            }
                            int currentIdx = directChild != null ? pillsGroup.indexOfChild(directChild) : -1;
                            View nextFocusable = null;
                            if (currentIdx >= 0) {
                                for (int i = currentIdx + 1; i < pillsGroup.getChildCount(); i++) {
                                    View child = pillsGroup.getChildAt(i);
                                    if (child != null && child.getVisibility() == View.VISIBLE && child.isFocusable()) {
                                        nextFocusable = child;
                                        break;
                                    }
                                }
                            }
                            if (nextFocusable != null) {
                                nextFocusable.requestFocus();
                                if (actionPills.getParent() instanceof HorizontalScrollView) {
                                    HorizontalScrollView hsv = (HorizontalScrollView) actionPills.getParent();
                                    int left = nextFocusable.getLeft();
                                    hsv.smoothScrollTo(Math.max(0, left - 20), 0);
                                }
                                return true;
                            }
                        }
                        View target = findFirstFocusable(containerAiChips);
                        if (target == null && layoutSuggestedSection != null && layoutSuggestedSection.getVisibility() == View.VISIBLE) {
                            target = findFirstFocusable(layoutSuggestedSection);
                        }
                        if (target != null) {
                            target.requestFocus();
                            centerViewInScrollView(target);
                            return true;
                        }
                    }
                    // In Chat Conversation: Jump down to Suggested Questions if visible, otherwise consume cleanly!
                    else if (isViewInside(current, containerAiChips)) {
                        if (layoutSuggestedSection != null && layoutSuggestedSection.getVisibility() == View.VISIBLE && btnSuggested1 != null) {
                            btnSuggested1.requestFocus();
                            centerViewInScrollView(btnSuggested1);
                        }
                        return true;
                    }
                    else if (panelAiVisionOptions != null && isViewInside(current, panelAiVisionOptions)) {
                        if (current == btnVisionOptTranslate && btnVisionTargetLang != null) {
                            btnVisionTargetLang.requestFocus();
                        }
                        return true;
                    }
                }
                return true;
            }

            // DPAD_LEFT: Backward section progression (Suggested -> Chat -> Action Pills -> Header)
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (current != null) {
                    // In Header Bar: navigate left inside header
                    if (isViewInside(current, headerBar)) {
                        if (headerBar instanceof ViewGroup) {
                            ViewGroup headerGroup = (ViewGroup) headerBar;
                            int currentIdx = headerGroup.indexOfChild(current);
                            View prevFocusable = null;
                            for (int i = currentIdx - 1; i >= 0; i--) {
                                View child = headerGroup.getChildAt(i);
                                if (child.getVisibility() == View.VISIBLE && child.isFocusable()) {
                                    prevFocusable = child;
                                    break;
                                }
                            }
                            if (prevFocusable != null) {
                                prevFocusable.requestFocus();
                                return true;
                            }
                        }
                        return true;
                    }
                    // In Action Pills: navigate left inside pills row; ONLY when no more buttons to the left, jump up to Header Bar!
                    else if (isViewInside(current, actionPills)) {
                        if (actionPills instanceof ViewGroup) {
                            ViewGroup pillsGroup = (ViewGroup) actionPills;
                            View directChild = current;
                            while (directChild != null && directChild.getParent() != pillsGroup) {
                                if (directChild.getParent() instanceof View) {
                                    directChild = (View) directChild.getParent();
                                } else {
                                    directChild = null;
                                    break;
                                }
                            }
                            int currentIdx = directChild != null ? pillsGroup.indexOfChild(directChild) : -1;
                            View prevFocusable = null;
                            if (currentIdx > 0) {
                                for (int i = currentIdx - 1; i >= 0; i--) {
                                    View child = pillsGroup.getChildAt(i);
                                    if (child != null && child.getVisibility() == View.VISIBLE && child.isFocusable()) {
                                        prevFocusable = child;
                                        break;
                                    }
                                }
                            }
                            if (prevFocusable != null) {
                                prevFocusable.requestFocus();
                                if (actionPills.getParent() instanceof HorizontalScrollView) {
                                    HorizontalScrollView hsv = (HorizontalScrollView) actionPills.getParent();
                                    int left = prevFocusable.getLeft();
                                    hsv.smoothScrollTo(Math.max(0, left - 20), 0);
                                }
                                return true;
                            }
                            // ONLY when there are no more buttons to the left in this row (currentIdx == 0),
                            // jump up to Header Bar!
                            if (currentIdx == 0) {
                                View target = btnAiMic != null && btnAiMic.getVisibility() == View.VISIBLE ? btnAiMic : overlayView.findViewById(R.id.btn_ai_close);
                                if (target != null) {
                                    target.requestFocus();
                                    return true;
                                }
                            }
                        }
                        return true;
                    }
                    else if (panelAiVisionOptions != null && isViewInside(current, panelAiVisionOptions)) {
                        if (current == btnVisionTargetLang && btnVisionOptTranslate != null) {
                            btnVisionOptTranslate.requestFocus();
                        }
                        return true;
                    }
                    // In Suggested Questions: Jump backward to last chat card!
                    else if (isViewInside(current, containerSuggested)) {
                        View target = findLastFocusable(containerAiChips);
                        if (target != null) {
                            target.requestFocus();
                            centerViewInScrollView(target);
                            return true;
                        } else {
                            View pillTarget = btnPillVisionScan != null && btnPillVisionScan.getVisibility() == View.VISIBLE
                                    ? btnPillVisionScan
                                    : overlayView.findViewById(R.id.btn_pill_summary);
                            if (pillTarget != null) {
                                pillTarget.requestFocus();
                                scrollContent.smoothScrollTo(0, 0);
                                return true;
                            }
                        }
                    }
                    // Anywhere in Chat Content: 1 click jumps straight up to Action Pills!
                    else if (isViewInside(current, scrollContent)) {
                        View target = btnPillVisionScan != null && btnPillVisionScan.getVisibility() == View.VISIBLE
                                ? btnPillVisionScan
                                : overlayView.findViewById(R.id.btn_pill_summary);
                        if (target != null) {
                            target.requestFocus();
                            scrollContent.smoothScrollTo(0, 0);
                            return true;
                        }
                    }
                }
                return true;
            }

            // Vertical DPAD navigation between main containers
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (current != null) {
                    if (isViewInside(current, headerBar)) {
                        View target = btnPillVisionScan != null && btnPillVisionScan.getVisibility() == View.VISIBLE
                                ? btnPillVisionScan
                                : overlayView.findViewById(R.id.btn_pill_summary);
                        if (target != null) {
                            target.requestFocus();
                            return true;
                        }
                    } else if (isViewInside(current, actionPills)) {
                        View target = null;
                        if (panelAiVisionOptions != null && panelAiVisionOptions.getVisibility() == View.VISIBLE) {
                            target = findFirstFocusable(panelAiVisionOptions);
                        }
                        if (target == null && containerAiChips != null) {
                            target = findFirstFocusable(containerAiChips);
                        }
                        if (target == null && layoutSuggestedSection != null && layoutSuggestedSection.getVisibility() == View.VISIBLE) {
                            target = findFirstFocusable(layoutSuggestedSection);
                        }
                        if (target != null) {
                            target.requestFocus();
                            centerViewInScrollView(target);
                        }
                        return true;
                    } else if (isViewInside(current, containerAiChips)) {
                        View next = current.focusSearch(View.FOCUS_DOWN);
                        if (next != null && next != current && isViewInside(next, scrollContent)) {
                            next.requestFocus();
                            centerViewInScrollView(next);
                            return true;
                        } else if (layoutSuggestedSection != null && layoutSuggestedSection.getVisibility() == View.VISIBLE) {
                            View target = findFirstFocusable(layoutSuggestedSection);
                            if (target != null) {
                                target.requestFocus();
                                centerViewInScrollView(target);
                                return true;
                            }
                        }
                        return true;
                    }
                }
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (current != null) {
                    if (panelAiVisionOptions != null && isViewInside(current, panelAiVisionOptions)) {
                        if (btnPillVisionScan != null) {
                            btnPillVisionScan.requestFocus();
                            return true;
                        }
                    } else if (isViewInside(current, actionPills)) {
                        View target = btnAiMic != null && btnAiMic.getVisibility() == View.VISIBLE ? btnAiMic : overlayView.findViewById(R.id.btn_ai_close);
                        if (target != null) {
                            target.requestFocus();
                            return true;
                        }
                    } else if (layoutSuggestedSection != null && isViewInside(current, layoutSuggestedSection)) {
                        View prev = current.focusSearch(View.FOCUS_UP);
                        if (prev != null && prev != current && isViewInside(prev, layoutSuggestedSection)) {
                            prev.requestFocus();
                            centerViewInScrollView(prev);
                            return true;
                        }
                        View target = findLastFocusable(containerAiChips);
                        if (target == null) {
                            target = btnPillVisionScan != null && btnPillVisionScan.getVisibility() == View.VISIBLE
                                    ? btnPillVisionScan
                                    : overlayView.findViewById(R.id.btn_pill_summary);
                        }
                        if (target != null) {
                            target.requestFocus();
                            centerViewInScrollView(target);
                            return true;
                        }
                    } else if (isViewInside(current, scrollContent)) {
                        View upNeighbor = current.focusSearch(View.FOCUS_UP);
                        if (upNeighbor != null && upNeighbor != current && isViewInside(upNeighbor, scrollContent)) {
                            upNeighbor.requestFocus();
                            centerViewInScrollView(upNeighbor);
                            return true;
                        } else {
                            View target = btnPillVisionScan != null && btnPillVisionScan.getVisibility() == View.VISIBLE
                                    ? btnPillVisionScan
                                    : overlayView.findViewById(R.id.btn_pill_summary);
                            if (target != null) {
                                target.requestFocus();
                                scrollContent.smoothScrollTo(0, 0);
                                return true;
                            }
                        }
                    } else if (isViewInside(current, headerBar)) {
                        return true;
                    }
                }
                return true;
            }
        }

        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return true;
        }

        if (isDispatchingOverlayKey) {
            return false;
        }
        isDispatchingOverlayKey = true;
        boolean handled;
        try {
            handled = overlayView.dispatchKeyEvent(event);
        } finally {
            isDispatchingOverlayKey = false;
        }
        if (handled) return true;

        if (action == KeyEvent.ACTION_DOWN) {
            View current = overlayView.findFocus();
            int direction = -1;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) direction = View.FOCUS_DOWN;
            else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) direction = View.FOCUS_UP;
            else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) direction = View.FOCUS_LEFT;
            else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) direction = View.FOCUS_RIGHT;

            if (direction != -1) {
                if (current != null) {
                    View next = current.focusSearch(direction);
                    if (next != null && next != current) {
                        next.requestFocus();
                        centerViewInScrollView(next);
                        return true;
                    }
                } else {
                    View first = overlayView.findViewById(R.id.btn_pill_summary);
                    if (first != null) {
                        first.requestFocus();
                        return true;
                    }
                }
            }
        }

        return true;
    }

    private void restoreDefaultFocus() {
        if (overlayView == null) return;
        if (isSubtitlesDialogOpen()) {
            View first = findFirstFocusable(containerSubtitleTracks);
            if (first != null) {
                first.requestFocus();
            } else if (btnSubtitlesClose != null) {
                btnSubtitlesClose.requestFocus();
            }
            return;
        }
        if (panelAiVisionOptions != null && panelAiVisionOptions.getVisibility() == View.VISIBLE) {
            if (btnVisionOptTranslate != null) {
                btnVisionOptTranslate.requestFocus();
                return;
            }
        }
        View target = btnPillSummary != null ? btnPillSummary
                : (btnPillVisionScan != null ? btnPillVisionScan : btnAiMic);
        if (target != null) {
            target.requestFocus();
        }
    }

    private boolean isViewInside(View child, View parent) {
        if (child == null || parent == null) return false;
        View p = child;
        while (p != null) {
            if (p == parent) return true;
            if (p.getParent() instanceof View) {
                p = (View) p.getParent();
            } else {
                break;
            }
        }
        return false;
    }

    private View findFirstFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view.isFocusable()) return view;
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findFirstFocusable(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private View findLastFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = vg.getChildCount() - 1; i >= 0; i--) {
                View found = findLastFocusable(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        if (view.isFocusable()) return view;
        return null;
    }

    public void updateInternalFilters(Context context) {
        if (overlayView == null || context == null) return;
        SharedPreferences prefs = context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE);
        boolean isDimmerActive = prefs.getBoolean("dimmer", false)
                || prefs.getBoolean("night_dimmer", false)
                || (ButtonMappingService.instance != null && ButtonMappingService.instance.isDimmerActive());
        int dimmerPct = prefs.getInt("dimmer_brightness_pct", 50);
        boolean isBlueLightActive = prefs.getBoolean("blue_light", false)
                || prefs.getBoolean("night_blue_light", false)
                || (ButtonMappingService.instance != null && ButtonMappingService.instance.isBlueLightActive());
        int blueLightPct = prefs.getInt("blue_light_pct", 50);
        if (blueLightPct == 0) blueLightPct = 50;

        if (aiMenuDimmerFilter != null) {
            if (isDimmerActive && dimmerPct < 100) {
                int alphaVal = (int) ((100 - dimmerPct) * 2.55);
                aiMenuDimmerFilter.setBackgroundColor(Color.argb(alphaVal, 0, 0, 0));
                aiMenuDimmerFilter.setVisibility(View.VISIBLE);
            } else {
                aiMenuDimmerFilter.setVisibility(View.GONE);
            }
        }

        if (aiMenuBlueLightFilter != null) {
            if (isBlueLightActive && blueLightPct > 0) {
                int alpha = (int) ((blueLightPct / 1000.0f) * 150);
                aiMenuBlueLightFilter.setBackgroundColor(Color.argb(alpha, 240, 120, 0));
                aiMenuBlueLightFilter.setVisibility(View.VISIBLE);
            } else {
                aiMenuBlueLightFilter.setVisibility(View.GONE);
            }
        }
    }

    private void updatePlayPauseButtonState() {
        if (btnAiPlayPause != null) {
            boolean isPlaying = MediaNotificationListener.isMediaPlaying();
            btnAiPlayPause.setText(isPlaying ? "⏸️" : "▶️");
        }
    }

    private void applyUiLanguage(Context context) {
        if (context == null || overlayView == null) return;
        SharedPreferences prefs = context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE);
        uiLanguage = prefs.getString("ai_ui_language", com.nitsutech.omnitv.I18n.getLanguage(context));
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);

        if (textAiWelcome != null) {
            textAiWelcome.setText(isEn
                    ? "👋 Hello! I am your TV Assistant.\nSelect an action or ask anything by voice."
                    : "👋 ¡Hola! Soy tu Asistente para TV.\nSelecciona una acción o pregunta con tu voz.");
        }

        View btnSummary = overlayView.findViewById(R.id.btn_pill_summary);
        if (btnSummary instanceof Button) {
            ((Button) btnSummary).setText(isEn ? "📝 Summarize Video" : "📝 Resumir Video");
        }
        View btnKeyPoints = overlayView.findViewById(R.id.btn_pill_key_points);
        if (btnKeyPoints instanceof Button) {
            ((Button) btnKeyPoints).setText(isEn ? "💡 Key Points" : "💡 Puntos Clave");
        }
        View btnConclusions = overlayView.findViewById(R.id.btn_pill_conclusions);
        if (btnConclusions instanceof Button) {
            ((Button) btnConclusions).setText(isEn ? "🎯 Conclusions" : "🎯 Conclusiones");
        }
        View btnMoments = overlayView.findViewById(R.id.btn_pill_moments);
        if (btnMoments instanceof Button) {
            ((Button) btnMoments).setText(isEn ? "⏱️ Key Moments" : "⏱️ Momentos Clave");
        }
        if (btnPillVisionScan != null) {
            btnPillVisionScan.setText(isEn ? "👁️ Analyze Screen (Lens)" : "👁️ Analizar Pantalla (Lens)");
        }
        if (btnPillWebSearch != null) {
            btnPillWebSearch.setText(isEn ? "🌐 Search Google" : "🌐 Buscar en Google");
        }

        if (btnAiWebSearch != null) {
            updateWebSearchButtonState(prefs.getBoolean("ai_web_search_enabled", true));
        }

        if (txtVisionHeader != null) {
            txtVisionHeader.setText(isEn ? "🔍 Visual Analysis & Lens" : "🔍 Análisis Visual y Lens");
        }
        if (btnVisionOptTranslate != null) {
            btnVisionOptTranslate.setText(isEn ? "🔤 Translate Text (Lens)" : "🔤 Detectar y Traducir Texto");
        }
        if (btnVisionTargetLang != null) {
            btnVisionTargetLang.setText(isEn
                    ? (visionTargetLangIsEnglish ? "🌐 Target: EN" : "🌐 Target: ES")
                    : (visionTargetLangIsEnglish ? "🌐 Destino: EN" : "🌐 Destino: ES"));
        }
        if (btnVisionOptObjects != null) {
            btnVisionOptObjects.setText(isEn ? "🎯 Analyze Objects" : "🎯 Analizar Objetos");
        }
        if (btnVisionOptPlaces != null) {
            btnVisionOptPlaces.setText(isEn ? "📍 Identify Places / People" : "📍 Identificar Lugar o Personas");
        }
        if (btnVisionClose != null) {
            btnVisionClose.setText(isEn ? "✕ Cancel" : "✕ Cancelar");
        }

        if (btnAiReset != null) {
            btnAiReset.setText(isEn ? "🔄 New" : "🔄 Nuevo");
        }
        if (btnAiMic != null) {
            btnAiMic.setText(isListening
                    ? (isEn ? "🔴 Listening..." : "🔴 Escuchando...")
                    : (isEn ? "🎙️ Talk" : "🎙️ Hablar"));
        }
    }

    private void updateWebSearchButtonState(boolean enabled) {
        if (btnAiWebSearch == null) return;
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);
        if (enabled) {
            btnAiWebSearch.setText(isEn ? "🌐 Web: ON" : "🌐 Web: SÍ");
            btnAiWebSearch.setTextColor(0xFF81D4FA);
        } else {
            btnAiWebSearch.setText(isEn ? "🌐 Web: OFF" : "🌐 Web: NO");
            btnAiWebSearch.setTextColor(0xFF888888);
        }
    }

    private String detectLanguage(String trackLang, String transcript, String title) {
        if (trackLang != null) {
            String tl = trackLang.trim().toLowerCase();
            if (tl.startsWith("es")) return "es";
            if (!tl.isEmpty() && !tl.equals("auto") && !tl.equals("unknown")) return "en";
        }
        String sample = "";
        if (transcript != null && transcript.length() > 50) {
            sample = transcript.substring(0, Math.min(transcript.length(), 600)).toLowerCase();
        } else if (title != null) {
            sample = title.toLowerCase();
        }
        if (!sample.isEmpty()) {
            int esCount = 0;
            String[] esWords = {" de ", " la ", " el ", " en ", " y ", " que ", " los ", " del ", " las ", " por ", " un ", " para ", " con ", " no ", " una "};
            for (String w : esWords) {
                if (sample.contains(w)) esCount++;
            }
            if (esCount >= 2) return "es";
        }
        return "en";
    }

    private void setChatLanguage(String lang) {
        if (lang == null || (!lang.equalsIgnoreCase("es") && !lang.equalsIgnoreCase("en"))) {
            lang = "es";
        }
        this.chatLanguage = lang.toLowerCase();
        if (btnAiChatLang != null) {
            btnAiChatLang.setText("es".equalsIgnoreCase(this.chatLanguage) ? "🌐 ES" : "🌐 EN");
        }
    }

    private interface ThumbnailCallback {
        void onDone(Bitmap bitmap);
    }

    private boolean isBitmapMostlyBlack(Bitmap bitmap) {
        if (bitmap == null) return true;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int sampleStep = 30;
        int darkCount = 0;
        int totalSampled = 0;
        for (int y = h / 8; y < (h * 7) / 8; y += sampleStep) {
            for (int x = w / 8; x < (w * 7) / 8; x += sampleStep) {
                int pixel = bitmap.getPixel(x, y);
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;
                totalSampled++;
                if (r < 25 && g < 25 && b < 25) {
                    darkCount++;
                }
            }
        }
        return totalSampled > 0 && ((float) darkCount / totalSampled) > 0.90f;
    }

    private void fetchYouTubeThumbnailAsync(final String videoId, final ThumbnailCallback callback) {
        fetcherExecutor.execute(() -> {
            Bitmap result = null;
            String[] urlPatterns = {
                    "https://i.ytimg.com/vi/" + videoId + "/maxresdefault.jpg",
                    "https://i.ytimg.com/vi/" + videoId + "/sddefault.jpg",
                    "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg"
            };
            for (String urlStr : urlPatterns) {
                try {
                    java.net.URL url = new java.net.URL(urlStr);
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(3000);
                    conn.setReadTimeout(3000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    if (conn.getResponseCode() == 200) {
                        java.io.InputStream in = conn.getInputStream();
                        result = android.graphics.BitmapFactory.decodeStream(in);
                        in.close();
                        conn.disconnect();
                        if (result != null && result.getWidth() > 120) {
                            break;
                        }
                    } else {
                        conn.disconnect();
                    }
                } catch (Exception ignored) {}
            }
            final Bitmap finalBitmap = result;
            mainHandler.post(() -> {
                if (callback != null) callback.onDone(finalBitmap);
            });
        });
    }

    private void captureScreenAndExecuteVision(Context context, String prompt, String actionName) {
        if (overlayView == null) return;
        ButtonMappingService service = ButtonMappingService.instance;
        if (service == null) {
            Toast.makeText(context, "Servicio de accesibilidad no disponible", Toast.LENGTH_SHORT).show();
            return;
        }

        // Hide overlay and lens overlay temporarily to capture the true screen content behind it
        overlayView.setVisibility(View.INVISIBLE);
        if (lensOverlayWindowView != null) {
            lensOverlayWindowView.setVisibility(View.INVISIBLE);
        }
        mainHandler.postDelayed(() -> {
            service.captureScreenForVision(new ButtonMappingService.ScreenCaptureCallback() {
                @Override
                public void onCaptured(Bitmap bitmap) {
                    mainHandler.post(() -> {
                        if (overlayView != null) overlayView.setVisibility(View.VISIBLE);
                        if (lensOverlayWindowView != null) lensOverlayWindowView.setVisibility(View.VISIBLE);
                        if (bitmap != null) {
                            // Check if bitmap is mostly black (due to hardware video decoder bypass on Android TV)
                            if (isBitmapMostlyBlack(bitmap) && currentVideoId != null && !currentVideoId.trim().isEmpty()) {
                                Log.w(TAG, "Captured screen is mostly black, attempting fallback to HD YouTube video thumbnail for ID: " + currentVideoId);
                                fetchYouTubeThumbnailAsync(currentVideoId, thumbBitmap -> {
                                    if (thumbBitmap != null) {
                                        executeVisionPrompt(context, thumbBitmap, prompt, actionName);
                                    } else {
                                        executeVisionPrompt(context, bitmap, prompt, actionName);
                                    }
                                });
                            } else {
                                executeVisionPrompt(context, bitmap, prompt, actionName);
                            }
                        } else {
                            Toast.makeText(context, "No se pudo obtener captura de pantalla", Toast.LENGTH_SHORT).show();
                        }
                    });
                }

                @Override
                public void onError(String error) {
                    mainHandler.post(() -> {
                        if (overlayView != null) overlayView.setVisibility(View.VISIBLE);
                        if (lensOverlayWindowView != null) lensOverlayWindowView.setVisibility(View.VISIBLE);
                        if (currentVideoId != null && !currentVideoId.trim().isEmpty()) {
                            fetchYouTubeThumbnailAsync(currentVideoId, thumbBitmap -> {
                                if (thumbBitmap != null) {
                                    executeVisionPrompt(context, thumbBitmap, prompt, actionName);
                                } else {
                                    Toast.makeText(context, "Error de captura: " + error, Toast.LENGTH_SHORT).show();
                                }
                            });
                        } else {
                            Toast.makeText(context, "Error de captura: " + error, Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
        }, 120);
    }

    private void executeVisionPrompt(Context context, Bitmap screenshot, String prompt, String actionName) {
        if (context == null || screenshot == null) return;

        float density = context.getResources().getDisplayMetrics().density;
        int p14 = (int) (14 * density);
        int mb10 = (int) (10 * density);

        if (textAiWelcome != null) textAiWelcome.setVisibility(View.GONE);
        addUserQuestionCard(context, actionName);
        recordedTurns.add(new ChatTurn(true, actionName, null, null));

        if (layoutSuggestedSection != null) {
            layoutSuggestedSection.setVisibility(View.GONE);
        }

        // Inline thinking indicator
        if (containerAiChips != null) {
            if (currentThinkingView != null) {
                containerAiChips.removeView(currentThinkingView);
            }
            LinearLayout thinkingCard = new LinearLayout(context);
            thinkingCard.setOrientation(LinearLayout.HORIZONTAL);
            thinkingCard.setGravity(Gravity.CENTER_VERTICAL);
            thinkingCard.setBackgroundResource(R.drawable.card_chip_content);
            thinkingCard.setPadding(p14, p14, p14, p14);
            LinearLayout.LayoutParams tParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            tParams.bottomMargin = mb10;
            thinkingCard.setLayoutParams(tParams);

            ProgressBar miniProgress = new ProgressBar(context);
            miniProgress.setIndeterminate(true);
            int pSize = (int) (22 * density);
            LinearLayout.LayoutParams progParams = new LinearLayout.LayoutParams(pSize, pSize);
            progParams.rightMargin = (int) (12 * density);
            miniProgress.setLayoutParams(progParams);

            TextView tvThinking = new TextView(context);
            boolean isEn = "en".equalsIgnoreCase(uiLanguage);
            tvThinking.setText(isEn ? "✨ Analyzing screen..." : "✨ Analizando pantalla...");
            tvThinking.setTextColor(0xFFCCCCCC);
            tvThinking.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);

            thinkingCard.addView(miniProgress);
            thinkingCard.addView(tvThinking);
            containerAiChips.addView(thinkingCard);
            currentThinkingView = thinkingCard;

            scrollContent.post(() -> centerViewInScrollView(thinkingCard));
        }

        final int queryGen = videoGeneration;
        AiSummaryEngine.getInstance().askAiVision(context, screenshot, prompt, chatLanguage, new AiSummaryEngine.VisionCallback() {
            @Override
            public void onSuccess(AiSummaryEngine.VisionResult result) {
                if (!isShowing || queryGen != videoGeneration) return;

                if (currentThinkingView != null && containerAiChips != null) {
                    containerAiChips.removeView(currentThinkingView);
                    currentThinkingView = null;
                }

                conversationHistory.add(new AiSummaryEngine.ChatMessage("user", actionName));
                conversationHistory.add(new AiSummaryEngine.ChatMessage("assistant", result.rawAnswer));
                recordedTurns.add(new ChatTurn(false, result.rawAnswer, null, result.suggestedQuestions, result.lensBoxes));
                lastSuggestedQuestions = new ArrayList<>(result.suggestedQuestions != null ? result.suggestedQuestions : Collections.emptyList());

                if (btnAiReset != null) btnAiReset.setVisibility(View.VISIBLE);
                saveConversationToPrefs(context);

                appendChips(context, null, result.rawAnswer, true, result.lensBoxes, result.suggestedQuestions);

                if (result.lensBoxes != null && !result.lensBoxes.isEmpty()) {
                    showLensOverlay(result.lensBoxes, context);
                }

                if (result.detectedObjects != null && !result.detectedObjects.isEmpty()) {
                    appendObjectExplorePills(context, result.detectedObjects);
                }

                renderSuggestedQuestions(context, result.suggestedQuestions);
            }

            @Override
            public void onError(String errorMessage) {
                if (!isShowing || queryGen != videoGeneration) return;

                if (currentThinkingView != null && containerAiChips != null) {
                    containerAiChips.removeView(currentThinkingView);
                    currentThinkingView = null;
                }

                if (containerAiChips != null) {
                    LinearLayout errCard = new LinearLayout(context);
                    errCard.setOrientation(LinearLayout.VERTICAL);
                    errCard.setBackgroundResource(R.drawable.card_chip_content);
                    errCard.setPadding(p14, p14, p14, p14);
                    TextView tvErr = new TextView(context);
                    tvErr.setText("❌ " + errorMessage);
                    tvErr.setTextColor(0xFFFF6B6B);
                    tvErr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    errCard.addView(tvErr);
                    containerAiChips.addView(errCard);
                    scrollContent.post(() -> centerViewInScrollView(errCard));
                }
            }
        });
    }

    private void renderLensBadgesIntoContainer(FrameLayout container, List<AiSummaryEngine.LensBoxItem> boxes, Context ctx) {
        if (container == null || boxes == null || boxes.isEmpty() || ctx == null) return;
        container.removeAllViews();
        container.setClipChildren(false);
        container.setClipToPadding(false);
        renderedLensBadgeViews.clear();
        selectedLensBadgeIndex = -1;

        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;

        List<Rect> renderedRects = new ArrayList<>();

        for (AiSummaryEngine.LensBoxItem box : boxes) {
            if (box.translatedText == null || box.translatedText.trim().isEmpty()) continue;

            int topPx = Math.round((box.ymin / 1000.0f) * screenH);
            int leftPx = Math.round((box.xmin / 1000.0f) * screenW);
            int boxWidth = Math.round(((box.xmax - box.xmin) / 1000.0f) * screenW);

            // Safe clamping to physical display boundaries
            leftPx = Math.max((int) (10 * dm.density), Math.min(leftPx, screenW - (int) (160 * dm.density)));
            topPx = Math.max((int) (10 * dm.density), Math.min(topPx, screenH - (int) (48 * dm.density)));

            // Skip only near-identical coordinate duplicates so adjacent translations are preserved
            boolean collides = false;
            for (Rect r : renderedRects) {
                if (Math.abs(r.left - leftPx) < (int) (8 * dm.density) && Math.abs(r.top - topPx) < (int) (8 * dm.density)) {
                    collides = true;
                    break;
                }
            }
            if (collides) continue;
            renderedRects.add(new Rect(leftPx, topPx, leftPx + Math.max(boxWidth, (int) (60 * dm.density)), topPx + (int) (28 * dm.density)));

            LinearLayout badge = new LinearLayout(ctx);
            badge.setOrientation(LinearLayout.VERTICAL);
            badge.setGravity(Gravity.CENTER_VERTICAL);
            int padH = (int) (8 * dm.density);
            int padV = (int) (3 * dm.density);
            badge.setPadding(padH, padV, padH, padV);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
            );
            lp.leftMargin = leftPx;
            lp.topMargin = topPx;
            badge.setLayoutParams(lp);

            if (boxWidth > (int) (40 * dm.density)) {
                badge.setMinimumWidth(Math.min(boxWidth, (int) (400 * dm.density)));
            }

            TextView tvTrans = new TextView(ctx);
            tvTrans.setText(box.translatedText);
            tvTrans.setTextColor(0xFFFFFFFF);
            tvTrans.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tvTrans.setTypeface(tvTrans.getTypeface(), Typeface.BOLD);
            badge.addView(tvTrans);

            updateBadgeVisualState(badge, false, dm);
            renderedLensBadgeViews.add(badge);
            container.addView(badge);
        }

        if (!renderedLensBadgeViews.isEmpty()) {
            selectLensBadge(0, ctx);
        }
    }

    private void updateBadgeVisualState(View badge, boolean isSelected, DisplayMetrics dm) {
        if (badge == null || dm == null) return;
        GradientDrawable bg = new GradientDrawable();
        if (isSelected) {
            bg.setColor(0xFF0A0C14);
            bg.setCornerRadius(8 * dm.density);
            bg.setStroke((int) (3f * dm.density), 0xFFFFFFFF);
            badge.setBackground(bg);
            badge.setScaleX(1.15f);
            badge.setScaleY(1.15f);
            badge.setElevation(200f * dm.density);
            badge.setTranslationZ(100f * dm.density);
            if (badge instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) badge;
                for (int c = 0; c < vg.getChildCount(); c++) {
                    View child = vg.getChildAt(c);
                    if (child instanceof TextView) {
                        TextView tv = (TextView) child;
                        tv.setTextColor(0xFFFFFFFF);
                        tv.setShadowLayer(4f, 0, 2f, 0xFF000000);
                    }
                }
            }
        } else {
            bg.setColor(0xEE1E1E2E);
            bg.setCornerRadius(6 * dm.density);
            bg.setStroke((int) (1.5f * dm.density), 0xFF8AB4F8);
            badge.setBackground(bg);
            badge.setScaleX(1.0f);
            badge.setScaleY(1.0f);
            badge.setElevation(4f * dm.density);
            badge.setTranslationZ(0f);
            if (badge instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) badge;
                for (int c = 0; c < vg.getChildCount(); c++) {
                    View child = vg.getChildAt(c);
                    if (child instanceof TextView) {
                        TextView tv = (TextView) child;
                        tv.setTextColor(0xFFE0E0E0);
                        tv.setShadowLayer(0, 0, 0, 0);
                    }
                }
            }
        }
    }

    public void selectLensBadge(int index, Context ctx) {
        if (renderedLensBadgeViews.isEmpty() || ctx == null) return;
        if (index < 0 || index >= renderedLensBadgeViews.size()) return;

        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();

        if (selectedLensBadgeIndex >= 0 && selectedLensBadgeIndex < renderedLensBadgeViews.size()) {
            View prev = renderedLensBadgeViews.get(selectedLensBadgeIndex);
            updateBadgeVisualState(prev, false, dm);
        }

        selectedLensBadgeIndex = index;
        View selected = renderedLensBadgeViews.get(index);
        updateBadgeVisualState(selected, true, dm);

        selected.bringToFront();
        if (lensOverlayWindowView != null) {
            lensOverlayWindowView.bringChildToFront(selected);
            lensOverlayWindowView.requestLayout();
            lensOverlayWindowView.invalidate();
        }
    }

    public boolean handleLensOverlayKeyEvent(KeyEvent event) {
        if (!isLensOverlayShowing() || renderedLensBadgeViews.isEmpty() || lensOverlayWindowView == null) {
            return false;
        }

        int keyCode = event.getKeyCode();
        int action = event.getAction();

        if (keyCode != KeyEvent.KEYCODE_DPAD_UP
                && keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                && keyCode != KeyEvent.KEYCODE_DPAD_LEFT
                && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT
                && keyCode != KeyEvent.KEYCODE_DPAD_CENTER
                && keyCode != KeyEvent.KEYCODE_ENTER) {
            return false;
        }

        if (action != KeyEvent.ACTION_DOWN) {
            return true;
        }

        Context ctx = lensOverlayWindowView.getContext();
        int numBadges = renderedLensBadgeViews.size();

        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            return true;
        }

        if (selectedLensBadgeIndex < 0 || selectedLensBadgeIndex >= numBadges) {
            selectLensBadge(0, ctx);
            return true;
        }

        View currentBadge = renderedLensBadgeViews.get(selectedLensBadgeIndex);
        int[] currLoc = new int[2];
        currentBadge.getLocationOnScreen(currLoc);
        int currCenterX = currLoc[0] + currentBadge.getWidth() / 2;
        int currCenterY = currLoc[1] + currentBadge.getHeight() / 2;

        int bestTargetIndex = -1;
        float bestScore = Float.MAX_VALUE;

        for (int i = 0; i < numBadges; i++) {
            if (i == selectedLensBadgeIndex) continue;
            View target = renderedLensBadgeViews.get(i);
            int[] tgtLoc = new int[2];
            target.getLocationOnScreen(tgtLoc);
            int tgtCenterX = tgtLoc[0] + target.getWidth() / 2;
            int tgtCenterY = tgtLoc[1] + target.getHeight() / 2;

            int dx = tgtCenterX - currCenterX;
            int dy = tgtCenterY - currCenterY;

            boolean isEligible = false;
            float score = Float.MAX_VALUE;

            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (dx > 10) {
                    isEligible = true;
                    score = dx + Math.abs(dy) * 2.0f;
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (dx < -10) {
                    isEligible = true;
                    score = (-dx) + Math.abs(dy) * 2.0f;
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (dy > 10) {
                    isEligible = true;
                    score = dy + Math.abs(dx) * 1.5f;
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (dy < -10) {
                    isEligible = true;
                    score = (-dy) + Math.abs(dx) * 1.5f;
                }
            }

            if (isEligible && score < bestScore) {
                bestScore = score;
                bestTargetIndex = i;
            }
        }

        if (bestTargetIndex == -1) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                bestTargetIndex = (selectedLensBadgeIndex + 1) % numBadges;
            } else {
                bestTargetIndex = (selectedLensBadgeIndex - 1 + numBadges) % numBadges;
            }
        }

        selectLensBadge(bestTargetIndex, ctx);
        return true;
    }

    private void appendObjectExplorePills(Context context, List<String> objects) {
        if (containerAiChips == null || objects == null || objects.isEmpty()) return;
        float density = context.getResources().getDisplayMetrics().density;
        int mb6 = (int) (6 * density);
        int p8 = (int) (8 * density);
        int p12 = (int) (12 * density);
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rowLp.topMargin = mb6;
        rowLp.bottomMargin = mb6;
        row.setLayoutParams(rowLp);

        TextView label = new TextView(context);
        label.setText(isEn ? "🎯 Explore detected objects:" : "🎯 Explorar objetos detectados:");
        label.setTextColor(0xFFAAAAAA);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        label.setPadding(0, 0, 0, (int) (4 * density));
        row.addView(label);

        for (String obj : objects) {
            Button pill = new Button(context);
            pill.setText("🔍 " + (isEn ? "Learn more about: " : "Saber más de: ") + obj);
            pill.setTextColor(0xFFFFFFFF);
            pill.setBackgroundResource(R.drawable.pill_youtube_tv);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            pill.setFocusable(true);
            pill.setPadding(p12, p8, p12, p8);
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            pillLp.bottomMargin = (int) (4 * density);
            pill.setLayoutParams(pillLp);

            pill.setOnClickListener(v -> {
                String q = isEn
                        ? "Tell me more details, context, and facts about: " + obj
                        : "Cuéntame más detalles, historia y contexto sobre: " + obj;
                executePrompt(context, q, false);
            });
            row.addView(pill);
        }

        containerAiChips.addView(row);
        scrollContent.post(() -> centerViewInScrollView(row));
    }

    public void onVideoTitleResolved(String videoId, String realTitle) {
        if (videoId == null || realTitle == null || realTitle.trim().isEmpty()) return;
        mainHandler.post(() -> {
            if (!isShowing || overlayView == null) return;
            if (isValidVideoId(currentVideoId) && currentVideoId.equalsIgnoreCase(videoId.trim())) {
                String trimmed = realTitle.trim();
                if (!trimmed.equals(currentVideoTitle)) {
                    currentVideoTitle = trimmed;
                    lastVideoTitle = trimmed;
                    if (textVideoTitle != null) {
                        textVideoTitle.setText("📺 " + currentVideoTitle);
                    }
                    if (!recordedTurns.isEmpty()) {
                        saveConversationToPrefs(overlayView.getContext());
                    }
                }
            }
        });
    }

    public void onVideoChanged(String newTitle, String newMediaId) {
        mainHandler.post(() -> {
            if ((newTitle == null || newTitle.trim().isEmpty()) && !isValidVideoId(newMediaId)) return;
            if (isShowing) {
                if (!isSameVideo(newTitle, newMediaId, currentVideoTitle, currentVideoId)) {
                    Log.d(TAG, "onVideoChanged event: video switched to '" + newTitle + "' [id: " + newMediaId + "]");
                    Context ctx = overlayView != null ? overlayView.getContext() : ButtonMappingService.instance;
                    if (ctx != null) {
                        detectVideoAndLoadTranscript(ctx);
                    }
                }
            }
        });
    }

    private final Runnable videoPollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isShowing) return;
            Context ctx = overlayView != null ? overlayView.getContext() : ButtonMappingService.instance;
            if (ctx != null) {
                String liveTitle = resolveCurrentTitle(ctx);
                String liveId = resolveCurrentVideoId(ctx, liveTitle);
                if (liveTitle != null && !liveTitle.isEmpty() && !liveTitle.equals("Video actual en pantalla")) {
                    if (!isSameVideo(liveTitle, liveId, currentVideoTitle, currentVideoId)) {
                        Log.d(TAG, "Poller detected new video: '" + liveTitle + "' [id: " + liveId + "] (was: '" + currentVideoTitle + "')");
                        detectVideoAndLoadTranscript(ctx);
                    }
                }
            }
            mainHandler.postDelayed(this, 1500);
        }
    };

    private String resolveCurrentTitle(Context context) {
        MediaNotificationListener.LiveVideoInfo info = MediaNotificationListener.getLiveVideoInfo(context);
        String mediaId = info != null && info.mediaId != null ? MediaNotificationListener.extractCleanVideoId(info.mediaId) : null;
        if (mediaId == null) {
            mediaId = MediaNotificationListener.extractCleanVideoId(MediaNotificationListener.activeMediaId);
        }
        if (isValidVideoId(mediaId)) {
            String cachedReal = YouTubeCaptionFetcher.getCachedVideoTitle(mediaId);
            if (cachedReal != null && !cachedReal.trim().isEmpty()) {
                return cachedReal.trim();
            }
        }
        String title = info != null ? info.title : "";
        if (title == null || title.trim().isEmpty()) {
            title = MediaNotificationListener.activeTitle;
        }
        if (title == null || title.trim().isEmpty()) {
            title = com.nitsutech.omnitv.vot.VotManager.getInstance(context).getCurrentVideoTitle();
        }
        if (title == null || title.trim().isEmpty()) {
            title = "Video actual en pantalla";
        }
        return title.trim();
    }

    private String resolveCurrentVideoId(Context context, String title) {
        MediaNotificationListener.LiveVideoInfo info = MediaNotificationListener.getLiveVideoInfo(context);
        if (info != null && info.mediaId != null && !info.mediaId.trim().isEmpty()) {
            String cleanId = MediaNotificationListener.extractCleanVideoId(info.mediaId);
            if (cleanId != null && !cleanId.isEmpty()) {
                return cleanId;
            }
        }
        String mediaId = MediaNotificationListener.activeMediaId;
        String cleanId = MediaNotificationListener.extractCleanVideoId(mediaId);
        if (cleanId != null && !cleanId.isEmpty()) {
            return cleanId;
        }

        try {
            String votId = com.nitsutech.omnitv.vot.VotManager.getInstance(context).getCurrentVideoId();
            cleanId = MediaNotificationListener.extractCleanVideoId(votId);
            if (cleanId != null && !cleanId.isEmpty()) {
                return cleanId;
            }
        } catch (Exception ignored) {}

        try {
            String cachedId = com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.getCachedVideoId(title);
            if (cachedId != null && !cachedId.trim().isEmpty()) {
                return cachedId.trim();
            }
        } catch (Exception ignored) {}

        return "";
    }

    private boolean isSameVideo(String newTitle, String newVideoId, String oldTitle, String oldVideoId) {
        boolean newHasId = isValidVideoId(newVideoId);
        boolean oldHasId = isValidVideoId(oldVideoId);

        // 1. Video ID match (most reliable — if both IDs exist and differ, it is definitely a different video)
        if (newHasId && oldHasId) {
            if (!newVideoId.equalsIgnoreCase(oldVideoId)) {
                return false;
            }
            if (!YouTubeCaptionFetcher.isGenericPlaceholderTitle(newTitle)
                    && !YouTubeCaptionFetcher.isGenericPlaceholderTitle(oldTitle)) {
                String normNew = normalizeTitle(newTitle);
                String normOld = normalizeTitle(oldTitle);
                if (!normNew.isEmpty() && !normOld.isEmpty()
                        && !normNew.equals(normOld)
                        && !normNew.contains(normOld)
                        && !normOld.contains(normNew)) {
                    return false;
                }
            }
            return true;
        }

        // If one has a valid videoId and the other has a generic placeholder title (like "OK"), never merge them
        if (newHasId != oldHasId) {
            if (YouTubeCaptionFetcher.isGenericPlaceholderTitle(newTitle)
                    || YouTubeCaptionFetcher.isGenericPlaceholderTitle(oldTitle)) {
                return false;
            }
        }

        // 2. Title matching (ignore generic placeholder titles like "OK" so distinct videos never collide)
        if (newTitle != null && oldTitle != null && !newTitle.trim().isEmpty() && !oldTitle.trim().isEmpty()) {
            boolean newGeneric = YouTubeCaptionFetcher.isGenericPlaceholderTitle(newTitle);
            boolean oldGeneric = YouTubeCaptionFetcher.isGenericPlaceholderTitle(oldTitle);
            if (newGeneric || oldGeneric) {
                return !newHasId && !oldHasId
                        && "Video actual en pantalla".equalsIgnoreCase(newTitle.trim())
                        && "Video actual en pantalla".equalsIgnoreCase(oldTitle.trim());
            }
            if (newTitle.equalsIgnoreCase(oldTitle)) {
                return true;
            }
            String normNew = normalizeTitle(newTitle);
            String normOld = normalizeTitle(oldTitle);
            if (!normNew.isEmpty() && normNew.equals(normOld)) {
                return true;
            }
            if (normNew.length() >= 15 && normOld.length() >= 15) {
                int minLen = Math.min(normNew.length(), normOld.length());
                int maxLen = Math.max(normNew.length(), normOld.length());
                if (minLen * 10 >= maxLen * 7 && (normNew.contains(normOld) || normOld.contains(normNew))) {
                    return true;
                }
            }
        }

        // 3. Fallback: if newVideoId matches oldVideoId and not empty
        if (newVideoId != null && !newVideoId.isEmpty() && newVideoId.equalsIgnoreCase(oldVideoId)) {
            return true;
        }

        return false;
    }

    private boolean isValidVideoId(String id) {
        return id != null && id.trim().matches("^[a-zA-Z0-9_-]{11}$");
    }

    private String normalizeTitle(String title) {
        if (title == null) return "";
        return title.toLowerCase()
                .replaceAll("\\[.*?\\]", " ")
                .replaceAll("\\(.*?\\)", " ")
                .replaceAll("[•·|\\-–—_#]", " ")
                .replaceAll("[^a-z0-9áéíóúüñ\\s]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private void resetConversation(Context context) {
        videoGeneration++;
        stopHoldRepeat();
        stopVoiceInput();
        currentThinkingView = null;
        conversationHistory.clear();
        recordedTurns.clear();
        lastSuggestedQuestions.clear();
        nextPromptWasVoice = false;
        askedQuestionsSet.clear();
        if (containerAiChips != null) containerAiChips.removeAllViews();
        if (textAiWelcome != null) textAiWelcome.setVisibility(View.VISIBLE);
        if (layoutSuggestedSection != null) layoutSuggestedSection.setVisibility(View.GONE);
        if (btnAiReset != null) btnAiReset.setVisibility(View.GONE);
        hideLensOverlay();
        String defaultLang = detectLanguage(currentTrackLang, currentTranscript, currentVideoTitle);
        setChatLanguage(defaultLang);
        saveConversationToPrefs(context);
        restoreDefaultFocus();
        if (scrollContent != null) {
            scrollContent.smoothScrollTo(0, 0);
        }
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);
        Toast.makeText(context, isEn ? "🔄 Conversation reset" : "🔄 Conversación reiniciada", Toast.LENGTH_SHORT).show();
    }

    public static void clearSavedConversation(Context context) {
        if (context == null) return;
        try {
            SharedPreferences prefs = context.getSharedPreferences(AiSummaryEngine.PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit()
                    .remove("ai_saved_conversation")
                    .remove("ai_saved_suggested_questions")
                    .remove("ai_last_transcript")
                    .remove("ai_last_video_title")
                    .remove("ai_last_video_id")
                    .remove("ai_saved_conversation_timestamp")
                    .apply();
            Log.d(TAG, "Cleared saved AI conversation from preferences.");
        } catch (Exception ignored) {}
    }

    public static void clearSavedConversationIfExpired(Context context) {
        if (context == null) return;
        try {
            SharedPreferences prefs = context.getSharedPreferences(AiSummaryEngine.PREFS_NAME, Context.MODE_PRIVATE);
            long savedTimestamp = prefs.getLong("ai_saved_conversation_timestamp", 0);
            long now = System.currentTimeMillis();
            if (prefs.contains("ai_saved_conversation") && (savedTimestamp == 0 || (now - savedTimestamp > 3600_000L))) {
                Log.d(TAG, "Saved AI conversation is expired or untimestamped legacy. Purging on startup.");
                clearSavedConversation(context);
            }
        } catch (Exception ignored) {}
    }

    private void saveConversationToPrefs(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(AiSummaryEngine.PREFS_NAME, Context.MODE_PRIVATE);
            if (recordedTurns == null || recordedTurns.isEmpty()) {
                clearSavedConversation(context);
                return;
            }

            JSONArray turnsArray = new JSONArray();
            int startIdx = Math.max(0, recordedTurns.size() - 6);
            for (int i = startIdx; i < recordedTurns.size(); i++) {
                ChatTurn turn = recordedTurns.get(i);
                JSONObject obj = new JSONObject();
                obj.put("isUser", turn.isUser);
                obj.put("text", turn.text);
                obj.put("hasVoiceReplay", turn.hasVoiceReplay);
                if (turn.items != null && !turn.items.isEmpty()) {
                    JSONArray itemsArr = new JSONArray();
                    for (AiSummaryEngine.AiPointItem item : turn.items) {
                        JSONObject itemObj = new JSONObject();
                        itemObj.put("text", item.text);
                        itemObj.put("timestampStr", item.timestampStr);
                        itemObj.put("timestampMs", item.timestampMs);
                        itemObj.put("hasTimestamp", item.hasTimestamp);
                        itemsArr.put(itemObj);
                    }
                    obj.put("items", itemsArr);
                }
                if (turn.lensBoxes != null && !turn.lensBoxes.isEmpty()) {
                    JSONArray lbArr = new JSONArray();
                    for (AiSummaryEngine.LensBoxItem lb : turn.lensBoxes) {
                        JSONObject lbObj = new JSONObject();
                        lbObj.put("ymin", lb.ymin);
                        lbObj.put("xmin", lb.xmin);
                        lbObj.put("ymax", lb.ymax);
                        lbObj.put("xmax", lb.xmax);
                        lbObj.put("originalText", lb.originalText != null ? lb.originalText : "");
                        lbObj.put("translatedText", lb.translatedText != null ? lb.translatedText : "");
                        lbObj.put("location", lb.locationHint != null ? lb.locationHint : "");
                        lbArr.put(lbObj);
                    }
                    obj.put("lensBoxes", lbArr);
                }
                if (turn.suggestedQuestions != null && !turn.suggestedQuestions.isEmpty()) {
                    JSONArray qArr = new JSONArray();
                    for (String q : turn.suggestedQuestions) {
                        qArr.put(q);
                    }
                    obj.put("suggestedQuestions", qArr);
                }
                turnsArray.put(obj);
            }

            JSONArray lastQArr = new JSONArray();
            for (String q : lastSuggestedQuestions) {
                lastQArr.put(q);
            }

            prefs.edit()
                    .putString("ai_last_video_title", lastVideoTitle != null ? lastVideoTitle : "")
                    .putString("ai_last_video_id", lastVideoId != null ? lastVideoId : "")
                    .putString("ai_saved_conversation", turnsArray.toString())
                    .putString("ai_saved_suggested_questions", lastQArr.toString())
                    .putLong("ai_saved_conversation_timestamp", System.currentTimeMillis())
                    .remove("ai_last_transcript")
                    .apply();
            Log.d(TAG, "Conversation saved to SharedPreferences (" + turnsArray.length() + " turns) for video: " + lastVideoTitle + " [id: " + lastVideoId + "]");
        } catch (Exception e) {
            Log.e(TAG, "Error saving conversation to SharedPreferences", e);
        }
    }

    private boolean loadConversationFromPrefs(Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(AiSummaryEngine.PREFS_NAME, Context.MODE_PRIVATE);
            long savedTimestamp = prefs.getLong("ai_saved_conversation_timestamp", 0);
            long now = System.currentTimeMillis();
            if (prefs.contains("ai_saved_conversation") && (savedTimestamp == 0 || (now - savedTimestamp > 3600_000L))) {
                Log.d(TAG, "Saved AI conversation is expired or untimestamped legacy. Purging old conversation from prefs.");
                clearSavedConversation(context);
                return false;
            }

            String savedTitle = prefs.getString("ai_last_video_title", "");
            String savedId = prefs.getString("ai_last_video_id", "");
            String savedTranscript = prefs.getString("ai_last_transcript", "");
            String savedJson = prefs.getString("ai_saved_conversation", "");
            String savedQJson = prefs.getString("ai_saved_suggested_questions", "");

            if (savedJson == null || savedJson.isEmpty() || "[]".equals(savedJson)) {
                return false;
            }

            lastVideoTitle = savedTitle;
            lastVideoId = savedId;
            lastTranscript = savedTranscript;

            recordedTurns.clear();
            conversationHistory.clear();
            lastSuggestedQuestions.clear();

            JSONArray turnsArray = new JSONArray(savedJson);
            for (int i = 0; i < turnsArray.length(); i++) {
                JSONObject obj = turnsArray.getJSONObject(i);
                boolean isUser = obj.optBoolean("isUser", false);
                String text = obj.optString("text", "");

                List<AiSummaryEngine.AiPointItem> items = new ArrayList<>();
                if (obj.has("items")) {
                    JSONArray itemsArr = obj.getJSONArray("items");
                    for (int j = 0; j < itemsArr.length(); j++) {
                        JSONObject itemObj = itemsArr.getJSONObject(j);
                        String itemText = itemObj.optString("text", "");
                        String tStr = itemObj.optString("timestampStr", null);
                        long tMs = itemObj.optLong("timestampMs", -1);
                        items.add(new AiSummaryEngine.AiPointItem(tStr, tMs, itemText));
                    }
                }

                List<AiSummaryEngine.LensBoxItem> lensBoxes = new ArrayList<>();
                if (obj.has("lensBoxes")) {
                    JSONArray lbArr = obj.getJSONArray("lensBoxes");
                    for (int j = 0; j < lbArr.length(); j++) {
                        JSONObject lbObj = lbArr.getJSONObject(j);
                        int ymin = lbObj.optInt("ymin", 0);
                        int xmin = lbObj.optInt("xmin", 0);
                        int ymax = lbObj.optInt("ymax", 0);
                        int xmax = lbObj.optInt("xmax", 0);
                        String orig = lbObj.optString("originalText", "");
                        String trans = lbObj.optString("translatedText", "");
                        String loc = lbObj.optString("location", "");
                        lensBoxes.add(new AiSummaryEngine.LensBoxItem(ymin, xmin, ymax, xmax, orig, trans, loc));
                    }
                }

                List<String> suggested = new ArrayList<>();
                if (obj.has("suggestedQuestions")) {
                    JSONArray qArr = obj.getJSONArray("suggestedQuestions");
                    for (int j = 0; j < qArr.length(); j++) {
                        suggested.add(qArr.getString(j));
                    }
                }

                recordedTurns.add(new ChatTurn(isUser, text, items, suggested, lensBoxes, obj.optBoolean("hasVoiceReplay", false)));
                conversationHistory.add(new AiSummaryEngine.ChatMessage(isUser ? "user" : "assistant", text));
            }

            if (savedQJson != null && !savedQJson.isEmpty()) {
                JSONArray qArr = new JSONArray(savedQJson);
                for (int j = 0; j < qArr.length(); j++) {
                    lastSuggestedQuestions.add(qArr.getString(j));
                }
            }

            askedQuestionsSet.clear();
            for (ChatTurn turn : recordedTurns) {
                if (turn.isUser && turn.text != null && !turn.text.trim().isEmpty()) {
                    askedQuestionsSet.add(normalizeTitle(turn.text));
                }
            }

            Log.d(TAG, "Successfully loaded conversation from SharedPreferences (" + recordedTurns.size() + " turns) for video: " + lastVideoTitle + " [id: " + lastVideoId + "]");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Error loading conversation from SharedPreferences", e);
            return false;
        }
    }

    private void detectVideoAndLoadTranscript(Context context) {
        String detectedTitle = resolveCurrentTitle(context);
        String detectedId = resolveCurrentVideoId(context, detectedTitle);
        currentVideoTitle = detectedTitle;
        currentVideoId = detectedId;
        textVideoTitle.setText("📺 " + currentVideoTitle);

        SharedPreferences prefs = context.getSharedPreferences(AiSummaryEngine.PREFS_NAME, Context.MODE_PRIVATE);
        int provider = prefs.getInt(AiSummaryEngine.KEY_AI_PROVIDER, 0);
        String model = prefs.getString(AiSummaryEngine.KEY_GEMINI_MODEL, AiSummaryEngine.DEFAULT_GEMINI_MODEL);
        String providerName = provider == 1 ? "OpenRouter" : ("Gemini (" + model + ")");

        // Try loading saved conversation from SharedPreferences if in-memory list is empty
        if (recordedTurns.isEmpty()) {
            loadConversationFromPrefs(context);
        }

        // Check if it is the SAME video as the previous conversation
        boolean isSame = isSameVideo(detectedTitle, detectedId, lastVideoTitle, lastVideoId) && !recordedTurns.isEmpty();

        if (isSame) {
            Log.d(TAG, "Reopening same video (" + detectedTitle + " [id: " + detectedId + "]): restoring " + recordedTurns.size() + " conversation turns");
            currentTranscript = lastTranscript;
            setTranscriptButtonsLoading(false);
            if (isValidVideoId(lastVideoId) && !isValidVideoId(currentVideoId)) {
                currentVideoId = lastVideoId;
            }
            if (!YouTubeCaptionFetcher.isGenericPlaceholderTitle(detectedTitle)) {
                lastVideoTitle = detectedTitle;
                currentVideoTitle = detectedTitle;
            } else if (!YouTubeCaptionFetcher.isGenericPlaceholderTitle(lastVideoTitle)) {
                currentVideoTitle = lastVideoTitle;
                if (textVideoTitle != null) textVideoTitle.setText("📺 " + currentVideoTitle);
            }
            if (isValidVideoId(currentVideoId) && availableSubtitleTracks.isEmpty()) {
                List<YouTubeCaptionFetcher.CaptionTrackMeta> cachedTracks = YouTubeCaptionFetcher.getCachedAvailableTracks(currentVideoId);
                if (cachedTracks != null) {
                    availableSubtitleTracks.clear();
                    availableSubtitleTracks.addAll(cachedTracks);
                }
            }
            updateSubtitleBadges();
            restoreSavedConversation(context);
            if (btnAiReset != null) btnAiReset.setVisibility(View.VISIBLE);
            textStatus.setText("✨ " + providerName + " • Conversación reanudada (" + (conversationHistory.size() / 2) + " respuestas)");
            if (currentTranscript.isEmpty() && isValidVideoId(currentVideoId)) {
                final int resumeGen = videoGeneration;
                final String resumeVideoId = currentVideoId;
                fetcherExecutor.execute(() -> {
                    String realTitle = YouTubeCaptionFetcher.isGenericPlaceholderTitle(currentVideoTitle)
                            ? YouTubeCaptionFetcher.resolveVideoTitleById(resumeVideoId)
                            : null;
                    List<YouTubeCaptionFetcher.CaptionTrackMeta> tracks = YouTubeCaptionFetcher.fetchAvailableTracks(resumeVideoId);
                    VotTrack track = YouTubeCaptionFetcher.fetchTrack(resumeVideoId, "original");
                    StringBuilder sb = new StringBuilder();
                    String tLang = "";
                    if (track != null && track.cues != null) {
                        for (VotCue cue : track.cues) {
                            if (cue.originalText != null && !cue.originalText.trim().isEmpty()) {
                                sb.append(cue.originalText.trim()).append(" ");
                            }
                        }
                        if (track.languageCode != null) tLang = track.languageCode;
                    }
                    final String loadedTranscript = sb.toString().trim();
                    final String loadedLang = tLang;
                    final String resolvedTitle = (realTitle != null && !realTitle.isEmpty()) ? realTitle : YouTubeCaptionFetcher.getCachedVideoTitle(resumeVideoId);
                    mainHandler.post(() -> {
                        if (!isShowing || resumeGen != videoGeneration) return;
                        if (!loadedTranscript.isEmpty()) {
                            currentTranscript = loadedTranscript;
                            lastTranscript = loadedTranscript;
                            currentTrackLang = loadedLang;
                        }
                        if (tracks != null && !tracks.isEmpty() && availableSubtitleTracks.isEmpty()) {
                            availableSubtitleTracks.addAll(tracks);
                            updateSubtitleBadges();
                        }
                        if (resolvedTitle != null && !resolvedTitle.isEmpty() && YouTubeCaptionFetcher.isGenericPlaceholderTitle(currentVideoTitle)) {
                            currentVideoTitle = resolvedTitle;
                            lastVideoTitle = resolvedTitle;
                            if (textVideoTitle != null) textVideoTitle.setText("📺 " + currentVideoTitle);
                            saveConversationToPrefs(context);
                        }
                    });
                });
            }
            return;
        }

        // Different video: clean slate
        final int gen = ++videoGeneration;
        Log.d(TAG, "New video detected (" + detectedTitle + " [id: " + detectedId + "]): resetting previous AI conversation history");
        stopHoldRepeat();
        stopVoiceInput();
        currentThinkingView = null;
        hideLensOverlay();
        lastVideoTitle = detectedTitle;
        lastVideoId = detectedId;
        lastTranscript = "";
        currentTranscript = "";
        currentTrackLang = "";
        availableSubtitleTracks.clear();
        selectedSubtitleTrack = null;
        updateSubtitleBadges();
        conversationHistory.clear();
        recordedTurns.clear();
        lastSuggestedQuestions.clear();
        askedQuestionsSet.clear();
        if (containerAiChips != null) containerAiChips.removeAllViews();
        if (textAiWelcome != null) textAiWelcome.setVisibility(View.VISIBLE);
        if (layoutSuggestedSection != null) layoutSuggestedSection.setVisibility(View.GONE);
        if (btnAiReset != null) btnAiReset.setVisibility(View.GONE);
        saveConversationToPrefs(context);

        setTranscriptButtonsLoading(true);
        boolean isEnLang = "en".equalsIgnoreCase(uiLanguage);
        textStatus.setText(isEnLang ? "⏳ Searching subtitles with " + providerName + "..." : "⏳ Buscando subtítulos con " + providerName + "...");

        fetcherExecutor.execute(() -> {
            String transcript = "";
            String trackLang = "";
            YouTubeCaptionFetcher.CaptionTrackMeta chosenMeta = null;
            List<YouTubeCaptionFetcher.CaptionTrackMeta> tracks = new ArrayList<>();
            String resolvedTitle = null;
            String videoId = currentVideoId;
            try {
                // First check if VotManager already has a track matching THIS video
                VotTrack cachedTrack = com.nitsutech.omnitv.vot.VotManager.getInstance(context).getCurrentTrack();
                if (cachedTrack != null && cachedTrack.cues != null && !cachedTrack.cues.isEmpty()
                        && isValidVideoId(currentVideoId) && currentVideoId.equalsIgnoreCase(cachedTrack.videoId)) {
                    StringBuilder sb = new StringBuilder();
                    for (VotCue cue : cachedTrack.cues) {
                        if (cue.originalText != null && !cue.originalText.trim().isEmpty()) {
                            sb.append(cue.originalText.trim()).append(" ");
                        }
                    }
                    transcript = sb.toString().trim();
                    if (cachedTrack.languageCode != null) {
                        trackLang = cachedTrack.languageCode;
                    }
                }

                if (!isValidVideoId(videoId) && !YouTubeCaptionFetcher.isGenericPlaceholderTitle(currentVideoTitle)) {
                    videoId = YouTubeCaptionFetcher.resolveVideoId(currentVideoTitle);
                }

                if (isValidVideoId(videoId)) {
                    tracks = YouTubeCaptionFetcher.fetchAvailableTracks(videoId);
                    resolvedTitle = YouTubeCaptionFetcher.getCachedVideoTitle(videoId);
                    if ((resolvedTitle == null || resolvedTitle.isEmpty()) && YouTubeCaptionFetcher.isGenericPlaceholderTitle(currentVideoTitle)) {
                        resolvedTitle = YouTubeCaptionFetcher.resolveVideoTitleById(videoId);
                    }
                }

                // Default: fetch the subtitles corresponding to the original audio!
                if (transcript.isEmpty() && isValidVideoId(videoId)) {
                    VotTrack track = YouTubeCaptionFetcher.fetchTrack(videoId, "original");
                    if (track != null && track.cues != null && !track.cues.isEmpty()) {
                        StringBuilder sb = new StringBuilder();
                        for (VotCue cue : track.cues) {
                            if (cue.originalText != null && !cue.originalText.trim().isEmpty()) {
                                sb.append(cue.originalText.trim()).append(" ");
                            }
                        }
                        transcript = sb.toString().trim();
                        trackLang = track.languageCode;
                    }
                }

                // Match chosenMeta from tracks list
                if (tracks != null && !tracks.isEmpty()) {
                    if (!trackLang.isEmpty()) {
                        for (YouTubeCaptionFetcher.CaptionTrackMeta m : tracks) {
                            if (m.languageCode.equalsIgnoreCase(trackLang)) {
                                if (chosenMeta == null || (!m.isAutoGenerated && chosenMeta.isAutoGenerated)) {
                                    chosenMeta = m;
                                }
                            }
                        }
                    }
                    if (chosenMeta == null) {
                        for (YouTubeCaptionFetcher.CaptionTrackMeta m : tracks) {
                            if (m.isOriginalAudio && !m.isAutoGenerated) {
                                chosenMeta = m;
                                break;
                            }
                        }
                    }
                    if (chosenMeta == null) {
                        for (YouTubeCaptionFetcher.CaptionTrackMeta m : tracks) {
                            if (m.isOriginalAudio) {
                                chosenMeta = m;
                                break;
                            }
                        }
                    }
                    if (chosenMeta == null && !tracks.isEmpty()) {
                        chosenMeta = tracks.get(0);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Could not fetch transcript for video: " + currentVideoTitle, e);
            }

            final String finalTranscript = transcript;
            final String finalTrackLang = trackLang;
            final YouTubeCaptionFetcher.CaptionTrackMeta finalMeta = chosenMeta;
            final List<YouTubeCaptionFetcher.CaptionTrackMeta> finalTracks = tracks;
            final String finalResolvedVideoId = videoId;
            final String finalResolvedTitle = resolvedTitle;
            mainHandler.post(() -> {
                if (!isShowing || gen != videoGeneration) return;
                setTranscriptButtonsLoading(false);
                if (isValidVideoId(finalResolvedVideoId)) {
                    currentVideoId = finalResolvedVideoId;
                    lastVideoId = finalResolvedVideoId;
                }
                if (finalResolvedTitle != null && !finalResolvedTitle.trim().isEmpty()
                        && (YouTubeCaptionFetcher.isGenericPlaceholderTitle(currentVideoTitle)
                        || "Video actual en pantalla".equals(currentVideoTitle))) {
                    currentVideoTitle = finalResolvedTitle.trim();
                    lastVideoTitle = currentVideoTitle;
                    if (textVideoTitle != null) {
                        textVideoTitle.setText("📺 " + currentVideoTitle);
                    }
                }
                currentTranscript = finalTranscript;
                lastTranscript = finalTranscript;
                currentTrackLang = finalTrackLang;
                selectedSubtitleTrack = finalMeta;
                availableSubtitleTracks.clear();
                if (finalTracks != null) {
                    availableSubtitleTracks.addAll(finalTracks);
                }
                updateSubtitleBadges();
                saveConversationToPrefs(context);

                // Auto-detect default chat language for this new video
                String detectedChatLang = detectLanguage(finalTrackLang, finalTranscript, currentVideoTitle);
                setChatLanguage(detectedChatLang);

                boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                if (!finalTranscript.isEmpty()) {
                    int wordCount = finalTranscript.split("\\s+").length;
                    String trackCode = finalMeta != null ? finalMeta.languageCode.toUpperCase() : finalTrackLang.toUpperCase();
                    String trackName = finalMeta != null && finalMeta.name != null && !finalMeta.name.isEmpty() ? finalMeta.name : trackCode;
                    textStatus.setText("✨ " + providerName + " • " + (isEn ? "Subtitles: " : "Subtítulos: ") + trackName + " (" + wordCount + (isEn ? " words)" : " palabras)"));
                } else {
                    textStatus.setText("✨ " + providerName + " • " + I18n.get(context, R.string.ai_transcript_ready_no_subtitles));
                }
            });
        });
    }

    private void restoreSavedConversation(Context context) {
        if (containerAiChips == null) return;
        containerAiChips.removeAllViews();
        if (textAiWelcome != null) textAiWelcome.setVisibility(View.GONE);

        for (ChatTurn turn : recordedTurns) {
            if (turn.isUser) {
                addUserQuestionCard(context, turn.text);
            } else {
                appendChips(context, turn.items, turn.text, false, turn.lensBoxes, turn.suggestedQuestions, turn.hasVoiceReplay);
            }
        }

        if (btnAiReset != null) {
            btnAiReset.setVisibility(!recordedTurns.isEmpty() ? View.VISIBLE : View.GONE);
        }

        renderSuggestedQuestions(context, lastSuggestedQuestions);

        // Auto-scroll to bottom of conversation
        scrollContent.post(() -> scrollContent.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void addUserQuestionCard(Context context, String questionText) {
        float density = context.getResources().getDisplayMetrics().density;
        int p14 = (int) (14 * density);
        int p10 = (int) (10 * density);
        int mb8 = (int) (8 * density);

        LinearLayout userCard = new LinearLayout(context);
        userCard.setOrientation(LinearLayout.VERTICAL);
        userCard.setBackgroundResource(R.drawable.pill_youtube_tv);
        userCard.setPadding(p14, p10, p14, p10);
        userCard.setFocusable(true);
        userCard.setClickable(true);
        userCard.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) centerViewInScrollView(v);
        });
        LinearLayout.LayoutParams userParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        userParams.topMargin = mb8;
        userParams.bottomMargin = mb8;
        userCard.setLayoutParams(userParams);

        TextView tvUser = new TextView(context);
        tvUser.setText("💬 " + questionText);
        tvUser.setTextColor(0xFF8AB4F8);
        tvUser.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tvUser.setTypeface(tvUser.getTypeface(), android.graphics.Typeface.BOLD);
        userCard.addView(tvUser);
        containerAiChips.addView(userCard);
    }

    public void executeCustomQuery(Context context, String question) {
        mainHandler.postDelayed(() -> {
            if (isShowing) {
                executePrompt(context, question, false);
            }
        }, 500);
    }

    private void executePrompt(Context context, String question, boolean isNewConversation) {
        final boolean promptWasVoice = nextPromptWasVoice;
        nextPromptWasVoice = false;
        if (isNewConversation) {
            conversationHistory.clear();
            recordedTurns.clear();
            if (containerAiChips != null) containerAiChips.removeAllViews();
            if (textAiWelcome != null) textAiWelcome.setVisibility(View.GONE);
        }

        // Clean number prefix from question if clicked from suggested pills
        String cleanQuestion = question.replaceAll("^[0-9]+[.)-]\\s*", "").trim();
        if (cleanQuestion.isEmpty()) return;

        askedQuestionsSet.add(normalizeTitle(cleanQuestion));

        float density = context.getResources().getDisplayMetrics().density;
        int p14 = (int) (14 * density);
        int mb10 = (int) (10 * density);

        if (containerAiChips != null) {
            if (textAiWelcome != null) textAiWelcome.setVisibility(View.GONE);
            addUserQuestionCard(context, cleanQuestion);
            recordedTurns.add(new ChatTurn(true, cleanQuestion, null, null));
        }

        // Hide suggested questions while thinking
        if (layoutSuggestedSection != null) {
            layoutSuggestedSection.setVisibility(View.GONE);
        }

        // Inline Thinking Chip with Progress Indicator
        if (containerAiChips != null) {
            if (currentThinkingView != null) {
                containerAiChips.removeView(currentThinkingView);
            }
            LinearLayout thinkingCard = new LinearLayout(context);
            thinkingCard.setOrientation(LinearLayout.HORIZONTAL);
            thinkingCard.setGravity(Gravity.CENTER_VERTICAL);
            thinkingCard.setBackgroundResource(R.drawable.card_chip_content);
            thinkingCard.setPadding(p14, p14, p14, p14);
            LinearLayout.LayoutParams tParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            tParams.bottomMargin = mb10;
            thinkingCard.setLayoutParams(tParams);

            ProgressBar miniProgress = new ProgressBar(context);
            miniProgress.setIndeterminate(true);
            int pSize = (int) (22 * density);
            LinearLayout.LayoutParams progParams = new LinearLayout.LayoutParams(pSize, pSize);
            progParams.rightMargin = (int) (12 * density);
            miniProgress.setLayoutParams(progParams);

            TextView tvThinking = new TextView(context);
            boolean isEn = "en".equalsIgnoreCase(uiLanguage);
            tvThinking.setText(isEn ? "✨ Analyzing video..." : "✨ Analizando video...");
            tvThinking.setTextColor(0xFFCCCCCC);
            tvThinking.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);

            thinkingCard.addView(miniProgress);
            thinkingCard.addView(tvThinking);
            containerAiChips.addView(thinkingCard);
            currentThinkingView = thinkingCard;

            scrollContent.post(() -> centerViewInScrollView(thinkingCard));
        }

        final int queryGen = videoGeneration;
        AiSummaryEngine.getInstance().queryAi(context, currentVideoTitle, currentTranscript,
                new ArrayList<>(conversationHistory), cleanQuestion, chatLanguage, new AiSummaryEngine.AiCallback() {
                    @Override
                    public void onSuccess(String rawAnswer, List<AiSummaryEngine.AiPointItem> items, List<String> suggestedQuestions) {
                        if (!isShowing || queryGen != videoGeneration) return;

                        if (currentThinkingView != null && containerAiChips != null) {
                            containerAiChips.removeView(currentThinkingView);
                            currentThinkingView = null;
                        }

                        // Save turns to history and persistent memory
                        conversationHistory.add(new AiSummaryEngine.ChatMessage("user", cleanQuestion));
                        conversationHistory.add(new AiSummaryEngine.ChatMessage("assistant", rawAnswer));
                        recordedTurns.add(new ChatTurn(false, rawAnswer, items, suggestedQuestions, null, promptWasVoice));
                        lastSuggestedQuestions = new ArrayList<>(suggestedQuestions != null ? suggestedQuestions : Collections.emptyList());

                        if (btnAiReset != null) btnAiReset.setVisibility(View.VISIBLE);
                        saveConversationToPrefs(context);

                        appendChips(context, items, rawAnswer, true, null, suggestedQuestions, promptWasVoice);
                        renderSuggestedQuestions(context, suggestedQuestions);
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (!isShowing || queryGen != videoGeneration) return;

                        if (currentThinkingView != null && containerAiChips != null) {
                            containerAiChips.removeView(currentThinkingView);
                            currentThinkingView = null;
                        }

                        if (containerAiChips != null) {
                            LinearLayout errCard = new LinearLayout(context);
                            errCard.setOrientation(LinearLayout.VERTICAL);
                            errCard.setBackgroundResource(R.drawable.card_chip_content);
                            errCard.setPadding(p14, p14, p14, p14);
                            TextView tvErr = new TextView(context);
                            tvErr.setText("❌ " + errorMessage);
                            tvErr.setTextColor(0xFFFF6B6B);
                            tvErr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                            errCard.addView(tvErr);
                            containerAiChips.addView(errCard);
                            scrollContent.post(() -> centerViewInScrollView(errCard));
                        }
                    }
                });
    }

    private void appendChips(Context context, List<AiSummaryEngine.AiPointItem> items, String fallbackRawAnswer, boolean autoFocusFirst) {
        appendChips(context, items, fallbackRawAnswer, autoFocusFirst, null, null);
    }

    private void appendChips(Context context, List<AiSummaryEngine.AiPointItem> items, String fallbackRawAnswer, boolean autoFocusFirst, List<AiSummaryEngine.LensBoxItem> lensBoxes) {
        appendChips(context, items, fallbackRawAnswer, autoFocusFirst, lensBoxes, null);
    }

    private void appendChips(Context context, List<AiSummaryEngine.AiPointItem> items, String fallbackRawAnswer, boolean autoFocusFirst, List<AiSummaryEngine.LensBoxItem> lensBoxes, List<String> suggestedQuestionsForTurn) {
        appendChips(context, items, fallbackRawAnswer, autoFocusFirst, lensBoxes, suggestedQuestionsForTurn, false);
    }

    private void appendChips(Context context, List<AiSummaryEngine.AiPointItem> items, String fallbackRawAnswer, boolean autoFocusFirst, List<AiSummaryEngine.LensBoxItem> lensBoxes, List<String> suggestedQuestionsForTurn, boolean hasVoiceReplay) {
        if (containerAiChips == null) return;
        if (textAiWelcome != null) textAiWelcome.setVisibility(View.GONE);

        if ((items == null || items.isEmpty()) && (fallbackRawAnswer == null || fallbackRawAnswer.trim().isEmpty())) {
            return;
        }

        List<AiSummaryEngine.AiPointItem> renderList = items;
        if (renderList == null || renderList.isEmpty()) {
            renderList = new ArrayList<>();
            renderList.add(new AiSummaryEngine.AiPointItem(null, -1, fallbackRawAnswer));
        }

        float density = context.getResources().getDisplayMetrics().density;
        int p14 = (int) (14 * density);
        int p8 = (int) (8 * density);
        int p3 = (int) (3 * density);
        int mb10 = (int) (10 * density);
        int mb6 = (int) (6 * density);
        boolean hasLens = lensBoxes != null && !lensBoxes.isEmpty();

        View firstNewCard = null;

        for (int i = 0; i < renderList.size(); i++) {
            AiSummaryEngine.AiPointItem item = renderList.get(i);

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.card_chip_content);
            card.setPadding(p14, p14, p14, p14);
            card.setFocusable(true);
            card.setClickable(true);

            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            cardParams.bottomMargin = mb10;
            card.setLayoutParams(cardParams);

            if (hasLens && i == 0) {
                // Interactive Lens header banner
                LinearLayout lensHeader = new LinearLayout(context);
                lensHeader.setOrientation(LinearLayout.HORIZONTAL);
                lensHeader.setGravity(Gravity.CENTER_VERTICAL);
                lensHeader.setBackgroundResource(R.drawable.badge_timestamp);
                lensHeader.setPadding(p8, p3, p8, p3);
                LinearLayout.LayoutParams lensParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                lensParams.bottomMargin = mb6;
                lensHeader.setLayoutParams(lensParams);

                boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                TextView tvLensBadge = new TextView(context);
                tvLensBadge.setText(isEn
                        ? "👁️ Lens: " + lensBoxes.size() + " translations (OK to toggle)"
                        : "👁️ Lens: " + lensBoxes.size() + " traducciones (OK para activar/ocultar)");
                tvLensBadge.setTextColor(0xFF8AB4F8);
                tvLensBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tvLensBadge.setTypeface(tvLensBadge.getTypeface(), Typeface.BOLD);
                lensHeader.addView(tvLensBadge);
                card.addView(lensHeader);

                card.setOnClickListener(v -> toggleLensOverlay(lensBoxes, context));
            }

            if (item.hasTimestamp) {
                // Top header row with timestamp badge
                LinearLayout headerRow = new LinearLayout(context);
                headerRow.setOrientation(LinearLayout.HORIZONTAL);
                headerRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                headerParams.bottomMargin = mb6;
                headerRow.setLayoutParams(headerParams);

                TextView badge = new TextView(context);
                badge.setText("⏱️ " + item.timestampStr);
                badge.setBackgroundResource(R.drawable.badge_timestamp);
                badge.setPadding(p8, p3, p8, p3);
                badge.setTextColor(0xFF8AB4F8);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);

                TextView hint = new TextView(context);
                hint.setText("   •   Presiona OK para reproducir aquí");
                hint.setTextColor(0xFF9AA0A6);
                hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);

                headerRow.addView(badge);
                headerRow.addView(hint);
                card.addView(headerRow);

                TextView tvText = new TextView(context);
                tvText.setText(item.text);
                tvText.setTextColor(0xFFFFFFFF);
                tvText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tvText.setLineSpacing(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 3, context.getResources().getDisplayMetrics()), 1.0f);
                card.addView(tvText);

                card.setOnClickListener(v -> {
                    MediaNotificationListener.seekToPosition(item.timestampMs);
                    Toast.makeText(context, "⏩ Saltando a " + item.timestampStr + "...", Toast.LENGTH_SHORT).show();
                });
            } else {
                TextView tvText = new TextView(context);
                tvText.setText(hasLens ? item.text : "•  " + item.text);
                tvText.setTextColor(0xFFEEEEEE);
                tvText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tvText.setLineSpacing(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 3, context.getResources().getDisplayMetrics()), 1.0f);
                card.addView(tvText);
            }

            card.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    centerViewInScrollView(v);
                }
            });

            containerAiChips.addView(card);
            if (firstNewCard == null) {
                firstNewCard = card;
            }
        }

        appendEmbeddedTurnQuestions(context, suggestedQuestionsForTurn, hasVoiceReplay);

        if (autoFocusFirst && firstNewCard != null) {
            final View target = firstNewCard;
            mainHandler.post(() -> {
                target.requestFocus();
                centerViewInScrollView(target);
            });
        }
    }

    private void appendEmbeddedTurnQuestions(Context context, List<String> turnQuestions, boolean includeVoiceReplay) {
        if (containerAiChips == null || ((!includeVoiceReplay) && (turnQuestions == null || turnQuestions.isEmpty()))) return;
        float density = context.getResources().getDisplayMetrics().density;
        int mb8 = (int) (8 * density);
        int p10 = (int) (10 * density);
        int p14 = (int) (14 * density);
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rowParams.topMargin = mb8;
        rowParams.bottomMargin = mb8;
        row.setLayoutParams(rowParams);

        if (includeVoiceReplay) {
            // Keep voice input as the first action, followed by this response's three questions.
            TextView btnVoiceReplay = new TextView(context);
            btnVoiceReplay.setBackgroundResource(R.drawable.pill_youtube_tv);
            btnVoiceReplay.setText(isEn ? "🎙️ Talk again" : "🎙️ Hablar de nuevo");
            btnVoiceReplay.setTextColor(0xFF8AB4F8);
            btnVoiceReplay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            btnVoiceReplay.setTypeface(btnVoiceReplay.getTypeface(), Typeface.BOLD);
            btnVoiceReplay.setPadding(p14, p10, p14, p10);
            btnVoiceReplay.setFocusable(true);
            btnVoiceReplay.setClickable(true);
            LinearLayout.LayoutParams voiceLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            voiceLp.bottomMargin = (int) (6 * density);
            btnVoiceReplay.setLayoutParams(voiceLp);
            btnVoiceReplay.setOnClickListener(v -> toggleVoiceInput(context));
            btnVoiceReplay.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) centerViewInScrollView(v);
            });
            row.addView(btnVoiceReplay);
        }

        if (turnQuestions != null) for (String q : turnQuestions) {
            if (q == null || q.trim().isEmpty()) continue;
            final String cleanQ = q.replaceAll("^[0-9]+[.)-]\\s*", "").trim();
            TextView btnQ = new TextView(context);
            btnQ.setBackgroundResource(R.drawable.pill_youtube_tv);
            btnQ.setText("💡 " + cleanQ);
            btnQ.setTextColor(0xFFDDDDDD);
            btnQ.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            btnQ.setPadding(p14, p10, p14, p10);
            btnQ.setFocusable(true);
            btnQ.setClickable(true);

            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            btnLp.bottomMargin = (int) (6 * density);
            btnQ.setLayoutParams(btnLp);

            btnQ.setOnClickListener(v -> executePrompt(context, cleanQ, false));
            btnQ.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) centerViewInScrollView(v);
            });
            row.addView(btnQ);
        }

        containerAiChips.addView(row);
    }

    private void renderSuggestedQuestions(Context context, List<String> rawSuggestedQuestions) {
        if (layoutSuggestedSection == null) return;
        layoutSuggestedSection.setVisibility(View.GONE);
        btnSuggested1.setVisibility(View.GONE);
        btnSuggested2.setVisibility(View.GONE);
        btnSuggested3.setVisibility(View.GONE);
    }

    private List<String> filterDeduplicatedQuestions(List<String> rawList) {
        if (rawList == null) return Collections.emptyList();
        List<String> filtered = new ArrayList<>();
        for (String q : rawList) {
            if (q == null || q.trim().isEmpty()) continue;
            String clean = q.replaceAll("^[0-9]+[.)-]\\s*", "").trim();
            String norm = normalizeTitle(clean);
            if (norm.isEmpty()) continue;

            boolean isDuplicate = false;
            for (String asked : askedQuestionsSet) {
                if (norm.equals(asked)) {
                    isDuplicate = true;
                    break;
                }
                if (norm.length() >= 8 && asked.length() >= 8) {
                    if (norm.contains(asked) || asked.contains(norm)) {
                        isDuplicate = true;
                        break;
                    }
                }
            }
            if (!isDuplicate) {
                for (String added : filtered) {
                    String normAdded = normalizeTitle(added);
                    if (norm.equals(normAdded)) {
                        isDuplicate = true;
                        break;
                    }
                }
            }
            if (!isDuplicate) {
                filtered.add(clean);
            }
        }
        return filtered;
    }

    public void toggleVoiceInput(Context context) {
        if (isListening) {
            stopVoiceInput();
        } else {
            startVoiceInput(context);
        }
    }

    public void stopVoiceInput() {
        if (!isListening) return;
        isListening = false;
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
            } catch (Exception ignored) {}
        }
        updateMicButtonState(false);
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);
        updateListeningCardText(isEn ? "⏳ Processing query..." : "⏳ Procesando pregunta...");
    }

    public void startVoiceInput(Context context) {
        if (isListening) return;

        if (context.checkCallingOrSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, "⚠️ Permiso de micrófono requerido (RECORD_AUDIO)", Toast.LENGTH_LONG).show();
            Log.w(TAG, "RECORD_AUDIO permission not granted");
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "⚠️ Reconocimiento de voz no disponible en este sistema", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            if (speechRecognizer != null) {
                try {
                    speechRecognizer.destroy();
                } catch (Exception ignored) {}
                speechRecognizer = null;
            }

            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.getApplicationContext());
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    Log.d(TAG, "SpeechRecognizer onReadyForSpeech");
                    boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                    updateListeningCardText(isEn ? "🎙️ Listening... Speak now into the mic" : "🎙️ Escuchando... Habla ahora al micrófono");
                }

                @Override
                public void onBeginningOfSpeech() {
                    Log.d(TAG, "SpeechRecognizer onBeginningOfSpeech");
                    boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                    updateListeningCardText(isEn ? "🎙️ Detecting voice..." : "🎙️ Detectando voz...");
                }

                @Override
                public void onRmsChanged(float rmsdB) {}

                @Override
                public void onBufferReceived(byte[] buffer) {}

                @Override
                public void onEndOfSpeech() {
                    Log.d(TAG, "SpeechRecognizer onEndOfSpeech");
                    boolean isEn = "en".equalsIgnoreCase(uiLanguage);
                    updateListeningCardText(isEn ? "⏳ Processing query..." : "⏳ Procesando pregunta...");
                }

                @Override
                public void onError(int error) {
                    Log.w(TAG, "SpeechRecognizer onError: " + error);
                    isListening = false;
                    updateMicButtonState(false);
                    removeListeningCard();

                    String msg;
                    switch (error) {
                        case SpeechRecognizer.ERROR_NO_MATCH:
                        case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                            msg = "🎙️ No se detectó ninguna pregunta. Presiona [🎙️ Hablar] para reintentar.";
                            break;
                        case SpeechRecognizer.ERROR_AUDIO:
                            msg = "🎙️ Error de audio en el micrófono.";
                            break;
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                            msg = "🎙️ Permiso de micrófono insuficiente.";
                            break;
                        default:
                            msg = "🎙️ Escucha finalizada (código " + error + ").";
                            break;
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onResults(Bundle results) {
                    isListening = false;
                    updateMicButtonState(false);
                    removeListeningCard();

                    ArrayList<String> matches = results != null ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (matches != null && !matches.isEmpty()) {
                        String recognized = matches.get(0).trim();
                        if (!recognized.isEmpty()) {
                            Log.d(TAG, "Speech recognition result: " + recognized);
                            nextPromptWasVoice = true;
                            executePrompt(context, recognized, false);
                        }
                    } else {
                        Toast.makeText(context, "🎙️ No se reconoció texto. Prueba hablar más cerca.", Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> matches = partialResults != null ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    if (matches != null && !matches.isEmpty()) {
                        String partial = matches.get(0).trim();
                        if (!partial.isEmpty()) {
                            updateListeningCardText("🎙️ \"" + partial + "...\"");
                        }
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {}
            });

            Intent recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES");
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);

            isListening = true;
            updateMicButtonState(true);
            showListeningCard(context);
            speechRecognizer.startListening(recognizerIntent);
            Log.d(TAG, "SpeechRecognizer started listening successfully");
        } catch (Exception e) {
            Log.e(TAG, "Error initializing or starting SpeechRecognizer", e);
            isListening = false;
            updateMicButtonState(false);
            removeListeningCard();
            Toast.makeText(context, "Error al iniciar micrófono: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void updateMicButtonState(boolean listening) {
        if (btnAiMic != null) {
            boolean isEn = "en".equalsIgnoreCase(uiLanguage);
            if (listening) {
                btnAiMic.setText(isEn ? "🔴 Listening..." : "🔴 Escuchando...");
                btnAiMic.setTextColor(0xFFFF6B6B);
            } else {
                btnAiMic.setText(isEn ? "🎙️ Talk" : "🎙️ Hablar");
                btnAiMic.setTextColor(0xFF8AB4F8);
            }
        }
    }

    private void showListeningCard(Context context) {
        if (containerAiChips == null) return;
        removeListeningCard();

        float density = context.getResources().getDisplayMetrics().density;
        int p14 = (int) (14 * density);
        int mb10 = (int) (10 * density);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.card_chip_content);
        card.setPadding(p14, p14, p14, p14);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = mb10;
        card.setLayoutParams(params);

        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        int pSize = (int) (22 * density);
        LinearLayout.LayoutParams progParams = new LinearLayout.LayoutParams(pSize, pSize);
        progParams.rightMargin = (int) (12 * density);
        spinner.setLayoutParams(progParams);

        TextView tv = new TextView(context);
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);
        tv.setText(isEn ? "🎙️ Listening... Speak into the remote control mic" : "🎙️ Escuchando... Habla al micrófono del control remoto");
        tv.setTextColor(0xFF8AB4F8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);

        card.addView(spinner);
        card.addView(tv);

        containerAiChips.addView(card);
        currentListeningCard = card;
        textListeningStatus = tv;

        scrollContent.post(() -> centerViewInScrollView(card));
    }

    private void updateListeningCardText(String text) {
        mainHandler.post(() -> {
            if (textListeningStatus != null && currentListeningCard != null) {
                textListeningStatus.setText(text);
            }
        });
    }

    private void removeListeningCard() {
        if (currentListeningCard != null && containerAiChips != null) {
            containerAiChips.removeView(currentListeningCard);
            currentListeningCard = null;
            textListeningStatus = null;
        }
    }

    private void centerViewInScrollView(View v) {
        if (scrollContent == null || v == null) return;
        int[] vLoc = new int[2];
        int[] svLoc = new int[2];
        v.getLocationOnScreen(vLoc);
        scrollContent.getLocationOnScreen(svLoc);
        int targetY = vLoc[1] - svLoc[1] + scrollContent.getScrollY() - (scrollContent.getHeight() - v.getHeight()) / 2;
        scrollContent.smoothScrollTo(0, Math.max(0, targetY));
    }

    public boolean isSubtitlesDialogOpen() {
        return dialogSubtitlesOverlay != null && dialogSubtitlesOverlay.getVisibility() == View.VISIBLE;
    }

    private void toggleSubtitlesPanel(Context context) {
        if (isSubtitlesDialogOpen()) {
            closeSubtitlesDialog();
        } else {
            openSubtitlesDialog(context);
        }
    }

    private void openSubtitlesDialog(Context context) {
        if (dialogSubtitlesOverlay == null) return;
        if (panelAiVisionOptions != null) panelAiVisionOptions.setVisibility(View.GONE);
        dialogSubtitlesOverlay.setVisibility(View.VISIBLE);
        if (availableSubtitleTracks != null && !availableSubtitleTracks.isEmpty()) {
            renderSubtitleTracks(context);
        } else {
            fetchSubtitleTracksAsync(context);
        }
    }

    private void closeSubtitlesDialog() {
        if (dialogSubtitlesOverlay != null) {
            dialogSubtitlesOverlay.setVisibility(View.GONE);
        }
        if (btnPillSubtitles != null) {
            btnPillSubtitles.requestFocus();
        } else if (btnPillSummary != null) {
            btnPillSummary.requestFocus();
        }
    }

    private void retryFetchSubtitleTracks(Context context) {
        fetchSubtitleTracksAsync(context);
    }

    private void fetchSubtitleTracksAsync(Context context) {
        if (layoutSubtitlesLoading != null) layoutSubtitlesLoading.setVisibility(View.VISIBLE);
        if (layoutSubtitlesEmpty != null) layoutSubtitlesEmpty.setVisibility(View.GONE);

        fetcherExecutor.execute(() -> {
            String videoId = currentVideoId;
            if (!isValidVideoId(videoId)) {
                videoId = YouTubeCaptionFetcher.resolveVideoId(currentVideoTitle);
                if (isValidVideoId(videoId)) {
                    currentVideoId = videoId;
                    lastVideoId = videoId;
                }
            }

            List<YouTubeCaptionFetcher.CaptionTrackMeta> tracks = new ArrayList<>();
            if (isValidVideoId(videoId)) {
                tracks = YouTubeCaptionFetcher.fetchAvailableTracks(videoId);
            }

            final List<YouTubeCaptionFetcher.CaptionTrackMeta> finalTracks = tracks;
            mainHandler.post(() -> {
                if (!isShowing) return;
                if (layoutSubtitlesLoading != null) layoutSubtitlesLoading.setVisibility(View.GONE);
                availableSubtitleTracks.clear();
                if (finalTracks != null) availableSubtitleTracks.addAll(finalTracks);
                renderSubtitleTracks(context);
            });
        });
    }

    private void renderSubtitleTracks(Context context) {
        if (containerSubtitleTracks == null) return;
        containerSubtitleTracks.removeAllViews();

        if (availableSubtitleTracks == null || availableSubtitleTracks.isEmpty()) {
            if (layoutSubtitlesEmpty != null) layoutSubtitlesEmpty.setVisibility(View.VISIBLE);
            if (btnRetrySubtitles != null) btnRetrySubtitles.requestFocus();
            return;
        }

        if (layoutSubtitlesEmpty != null) layoutSubtitlesEmpty.setVisibility(View.GONE);

        float density = context.getResources().getDisplayMetrics().density;
        int p14 = (int) (14 * density);
        int p10 = (int) (10 * density);
        int mb6 = (int) (6 * density);
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);

        View firstFocusView = null;
        View activeFocusView = null;

        for (final YouTubeCaptionFetcher.CaptionTrackMeta track : availableSubtitleTracks) {
            TextView btnTrack = new TextView(context);
            btnTrack.setFocusable(true);
            btnTrack.setClickable(true);
            btnTrack.setBackgroundResource(R.drawable.pill_youtube_tv);
            btnTrack.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            btnTrack.setPadding(p14, p10, p14, p10);
            btnTrack.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.bottomMargin = mb6;
            btnTrack.setLayoutParams(lp);

            boolean isCurrent = (selectedSubtitleTrack != null && selectedSubtitleTrack.baseUrl.equals(track.baseUrl))
                    || (selectedSubtitleTrack == null && track.languageCode.equalsIgnoreCase(currentTrackLang));

            String flag = getLanguageFlag(track.languageCode);
            String displayName = track.name != null && !track.name.isEmpty() ? track.name : track.languageCode.toUpperCase();
            String autoTag = track.isAutoGenerated ? (isEn ? " [Auto]" : " [Auto]") : "";
            String origTag = track.isOriginalAudio ? (isEn ? " [Original Audio]" : " [Audio Original]") : "";
            String checkMark = isCurrent ? "✓ " : "   ";

            btnTrack.setText(checkMark + flag + " " + displayName + origTag + autoTag);
            btnTrack.setTextColor(isCurrent ? 0xFF8AB4F8 : 0xFFFFFFFF);
            if (isCurrent) {
                btnTrack.setTypeface(null, Typeface.BOLD);
                activeFocusView = btnTrack;
            }

            btnTrack.setOnClickListener(v -> selectSubtitleTrack(context, track));
            containerSubtitleTracks.addView(btnTrack);

            if (firstFocusView == null) {
                firstFocusView = btnTrack;
            }
        }

        View targetToFocus = activeFocusView != null ? activeFocusView : firstFocusView;
        if (targetToFocus != null) {
            targetToFocus.requestFocus();
        }
    }

    private void selectSubtitleTrack(Context context, YouTubeCaptionFetcher.CaptionTrackMeta track) {
        if (track == null) return;
        boolean isEn = "en".equalsIgnoreCase(uiLanguage);

        if (selectedSubtitleTrack != null && selectedSubtitleTrack.baseUrl.equals(track.baseUrl) && !currentTranscript.isEmpty()) {
            Toast.makeText(context, isEn ? "Track already active" : "Pista ya seleccionada", Toast.LENGTH_SHORT).show();
            closeSubtitlesDialog();
            return;
        }

        if (layoutSubtitlesLoading != null) {
            layoutSubtitlesLoading.setVisibility(View.VISIBLE);
            if (txtSubtitlesLoadingMsg != null) {
                txtSubtitlesLoadingMsg.setText((isEn ? "Loading subtitles in " : "Cargando subtítulos en ") + track.name + "...");
            }
        }
        setTranscriptButtonsLoading(true);

        fetcherExecutor.execute(() -> {
            VotTrack downloaded = YouTubeCaptionFetcher.fetchTrack(currentVideoId, track);
            String transcript = "";
            if (downloaded != null && downloaded.cues != null && !downloaded.cues.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (VotCue cue : downloaded.cues) {
                    if (cue.originalText != null && !cue.originalText.trim().isEmpty()) {
                        sb.append(cue.originalText.trim()).append(" ");
                    }
                }
                transcript = sb.toString().trim();
            }

            final String newTranscript = transcript;
            mainHandler.post(() -> {
                if (!isShowing) return;
                setTranscriptButtonsLoading(false);
                if (layoutSubtitlesLoading != null) layoutSubtitlesLoading.setVisibility(View.GONE);
                closeSubtitlesDialog();

                if (!newTranscript.isEmpty()) {
                    currentTranscript = newTranscript;
                    lastTranscript = newTranscript;
                    currentTrackLang = track.languageCode;
                    selectedSubtitleTrack = track;
                    saveConversationToPrefs(context);
                    updateSubtitleBadges();

                    int wordCount = newTranscript.split("\\s+").length;
                    String msg = String.format(java.util.Locale.getDefault(),
                            I18n.get(context, R.string.ai_subtitles_changed),
                            track.name, wordCount);
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();

                    // Update status line
                    SharedPreferences prefs = context.getSharedPreferences(AiSummaryEngine.PREFS_NAME, Context.MODE_PRIVATE);
                    int provider = prefs.getInt(AiSummaryEngine.KEY_AI_PROVIDER, 0);
                    String model = prefs.getString(AiSummaryEngine.KEY_GEMINI_MODEL, AiSummaryEngine.DEFAULT_GEMINI_MODEL);
                    String providerName = provider == 1 ? "OpenRouter" : ("Gemini (" + model + ")");
                    textStatus.setText("✨ " + providerName + " • " + (isEn ? "Subtitles: " : "Subtítulos: ") + track.languageCode.toUpperCase() + " (" + wordCount + (isEn ? " words)" : " palabras)"));

                    // Refocus summary pill so user can instantly run a new summary
                    if (btnPillSummary != null) {
                        btnPillSummary.requestFocus();
                    }
                } else {
                    Toast.makeText(context, isEn ? "Could not load subtitles for this track" : "No se pudieron cargar los subtítulos de esta pista", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void updateSubtitleBadges() {
        String code = selectedSubtitleTrack != null ? selectedSubtitleTrack.languageCode.toUpperCase() : (!currentTrackLang.isEmpty() ? currentTrackLang.toUpperCase() : "--");
        if (btnPillSubtitles != null) {
            Context ctx = overlayView != null ? overlayView.getContext() : ButtonMappingService.instance;
            String base = ctx != null ? I18n.get(ctx, R.string.ai_pill_subtitles) : "💬 Subtitles";
            btnPillSubtitles.setText(base + (!"--".equals(code) ? " (" + code + ")" : ""));
        }
    }

    private String getLanguageFlag(String langCode) {
        if (langCode == null) return "🌐";
        String code = langCode.toLowerCase();
        if (code.startsWith("es")) return "🇪🇸";
        if (code.startsWith("en")) return "🇬🇧";
        if (code.startsWith("pt")) return "🇧🇷";
        if (code.startsWith("fr")) return "🇫🇷";
        if (code.startsWith("de")) return "🇩🇪";
        if (code.startsWith("it")) return "🇮🇹";
        if (code.startsWith("ja")) return "🇯🇵";
        if (code.startsWith("ko")) return "🇰🇷";
        if (code.startsWith("zh")) return "🇨🇳";
        if (code.startsWith("ru")) return "🇷🇺";
        if (code.startsWith("hi")) return "🇮🇳";
        if (code.startsWith("ar")) return "🇸🇦";
        return "🌐";
    }
}
