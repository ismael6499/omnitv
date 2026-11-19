package com.nitsutech.omnitv.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AiSummaryEngine {
    private static final String TAG = "AiSummaryEngine";
    public static final String PREFS_NAME = "overlay_prefs";

    public static final String KEY_AI_PROVIDER = "ai_provider"; // 0: Gemini Direct, 1: OpenRouter
    public static final String KEY_GEMINI_KEY = "ai_gemini_key";
    public static final String KEY_GEMINI_MODEL = "ai_gemini_model";
    public static final String KEY_OPENROUTER_KEY = "vot_openrouter_key"; // Shared with VOT
    public static final String KEY_OPENROUTER_MODEL = "ai_openrouter_model";
    public static final String KEY_GEMINI_VISION_MODEL = "ai_gemini_vision_model";
    public static final String KEY_OPENROUTER_VISION_MODEL = "ai_openrouter_vision_model";
    public static final String OPENROUTER_AUTO_FREE_BEST = "@auto:free-best";

    public static final String DEFAULT_GEMINI_MODEL = "gemini-4-hydrogen";
    public static final String DEFAULT_GEMINI_VISION_MODEL = "gemini-4-hydrogen";
    public static final String DEFAULT_OPENROUTER_MODEL = "google/gemini-2.0-flash-001";
    public static final String DEFAULT_OPENROUTER_VISION_MODEL = "google/gemini-2.0-flash-001";
    public static final String KEY_CACHED_GEMINI_MODELS = "cached_gemini_models_v2";
    public static final String KEY_CACHED_OPENROUTER_MODELS = "cached_openrouter_models_v1";
    public static final String KEY_REJECTED_OPENROUTER_MODELS = "rejected_openrouter_models_v1";
    public static final String KEY_OPENROUTER_LAST_WORKING_MODEL = "ai_openrouter_last_working_model";
    public static final String KEY_OPENROUTER_VISION_LAST_WORKING_MODEL = "ai_openrouter_vision_last_working_model";

    public static final String KEY_AI_VOICE_TRIGGER_MODE = "ai_voice_trigger_mode"; // 0: Both, 1: Mic only, 2: Hold OK only, 3: Disabled
    public static final String KEY_AI_VOICE_HOLD_DURATION_MS = "ai_voice_hold_duration_ms"; // Default 800
    public static final String KEY_AI_VOICE_INTERACTION_MODE = "ai_voice_interaction_mode"; // 0: Toggle, 1: Push-to-Talk

    public static final int VOICE_TRIGGER_BOTH = 0;
    public static final int VOICE_TRIGGER_MIC_ONLY = 1;
    public static final int VOICE_TRIGGER_HOLD_OK_ONLY = 2;
    public static final int VOICE_TRIGGER_DISABLED = 3;

    public static final int DEFAULT_VOICE_HOLD_DURATION_MS = 800;
    public static final int[] VOICE_HOLD_DURATIONS_MS = {500, 600, 700, 800, 1000, 1200, 1500};

    public static final int VOICE_MODE_TOGGLE = 0;
    public static final int VOICE_MODE_PUSH_TO_TALK = 1;

    /** In-memory set of models that failed temporarily (timeout, 5xx) during this session so they are not re-attempted immediately. */
    private static final Set<String> sessionFailedModels = Collections.synchronizedSet(new HashSet<>());

    public static void rememberSessionFailedModel(String modelId) {
        if (modelId != null && !modelId.trim().isEmpty()) {
            sessionFailedModels.add(modelId.trim());
        }
    }

    public static boolean isSessionFailed(String modelId) {
        return modelId != null && sessionFailedModels.contains(modelId.trim());
    }

    public static void clearSessionFailedModels() {
        sessionFailedModels.clear();
    }

    /** Records endpoints OpenRouter explicitly rejected so automatic selection can skip them permanently. */
    public static void rememberRejectedOpenRouterModel(SharedPreferences prefs, String modelId) {
        if (prefs == null || modelId == null || modelId.trim().isEmpty()) return;
        try {
            JSONArray rejected = new JSONArray(prefs.getString(KEY_REJECTED_OPENROUTER_MODELS, "[]"));
            for (int i = 0; i < rejected.length(); i++) if (modelId.equals(rejected.optString(i))) return;
            rejected.put(modelId);
            prefs.edit().putString(KEY_REJECTED_OPENROUTER_MODELS, rejected.toString()).apply();
        } catch (Exception ignored) {
            prefs.edit().putString(KEY_REJECTED_OPENROUTER_MODELS,
                    new JSONArray().put(modelId).toString()).apply();
        }
    }

    public static List<String> getRejectedOpenRouterModels(SharedPreferences prefs) {
        List<String> list = new ArrayList<>();
        if (prefs == null) return list;
        try {
            JSONArray rejected = new JSONArray(prefs.getString(KEY_REJECTED_OPENROUTER_MODELS, "[]"));
            for (int i = 0; i < rejected.length(); i++) {
                String id = rejected.optString(i, "").trim();
                if (!id.isEmpty() && !list.contains(id)) list.add(id);
            }
        } catch (Exception ignored) { }
        return list;
    }

    public static void removeRejectedOpenRouterModel(SharedPreferences prefs, String modelId) {
        if (prefs == null || modelId == null || modelId.trim().isEmpty()) return;
        try {
            JSONArray rejected = new JSONArray(prefs.getString(KEY_REJECTED_OPENROUTER_MODELS, "[]"));
            JSONArray newArr = new JSONArray();
            for (int i = 0; i < rejected.length(); i++) {
                String id = rejected.optString(i, "").trim();
                if (!id.isEmpty() && !id.equals(modelId)) newArr.put(id);
            }
            prefs.edit().putString(KEY_REJECTED_OPENROUTER_MODELS, newArr.toString()).apply();
            sessionFailedModels.remove(modelId.trim());
        } catch (Exception ignored) { }
    }

    public static boolean isOpenRouterModelRejected(SharedPreferences prefs, String modelId) {
        if (prefs == null || modelId == null) return false;
        try {
            JSONArray rejected = new JSONArray(prefs.getString(KEY_REJECTED_OPENROUTER_MODELS, "[]"));
            for (int i = 0; i < rejected.length(); i++) if (modelId.equals(rejected.optString(i))) return true;
        } catch (Exception ignored) { }
        return false;
    }

    public static void clearRejectedOpenRouterModels(SharedPreferences prefs) {
        if (prefs != null) {
            prefs.edit()
                    .remove(KEY_REJECTED_OPENROUTER_MODELS)
                    .remove(KEY_OPENROUTER_LAST_WORKING_MODEL)
                    .remove(KEY_OPENROUTER_VISION_LAST_WORKING_MODEL)
                    .apply();
        }
        clearSessionFailedModels();
    }

    public static void rememberOpenRouterRejectionIfEndpoint(SharedPreferences prefs, int responseCode, String body, String modelId) {
        if (isOpenRouterEndpointRejection(responseCode, body)) rememberRejectedOpenRouterModel(prefs, modelId);
    }

    public static boolean isOpenRouterEndpointRejection(int responseCode, String body) {
        if (body == null) return false;
        String message = body.toLowerCase(java.util.Locale.ROOT);
        if (responseCode == 429 && (message.contains("rate-limit")
                || message.contains("rate limit") || message.contains("temporarily unavailable")
                || message.contains("quota"))) return true;
        if (responseCode == 400 && (message.contains("not support") || message.contains("tool")
                || message.contains("modality") || message.contains("invalid model")
                || message.contains("does not support"))) return true;
        if (responseCode == 404) return true;
        if (responseCode != 403) return false;
        return message.contains("agentic harness")
                || (message.contains("endpoint") && (message.contains("not available")
                || message.contains("not allowed") || message.contains("not found")))
                || message.contains("no endpoints found");
    }

    public static boolean shouldRetryOpenRouterWithNextFreeModel(int responseCode, String body) {
        return isOpenRouterEndpointRejection(responseCode, body) || responseCode == 408
                || responseCode == 429
                || responseCode == 500 || responseCode == 502 || responseCode == 503 || responseCode == 504;
    }

    public static class OpenRouterModel {
        public final String id;
        public final String name;
        public final boolean free;
        public final boolean vision;
        public final double intelligenceIndex;
        public OpenRouterModel(String id, String name, boolean free, boolean vision) {
            this(id, name, free, vision, Double.NaN);
        }
        public OpenRouterModel(String id, String name, boolean free, boolean vision, double intelligenceIndex) {
            this.id = id; this.name = name; this.free = free; this.vision = vision;
            this.intelligenceIndex = intelligenceIndex;
        }
        public String label() {
            String score = Double.isNaN(intelligenceIndex) ? "N/D" : String.format(java.util.Locale.US, "%.1f", intelligenceIndex);
            return (free ? "🆓 " : "💳 ") + "AA " + score + " · " + name + (vision ? "  ·  👁" : "") + "\n" + id;
        }
    }

    public static List<OpenRouterModel> getAvailableOpenRouterModels(Context context, boolean vision) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return getAvailableOpenRouterModels(prefs, vision);
    }

    public static List<OpenRouterModel> getAvailableOpenRouterModels(SharedPreferences prefs, boolean vision) {
        String cached = prefs.getString(KEY_CACHED_OPENROUTER_MODELS, "");
        List<OpenRouterModel> models = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(cached);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null || (vision && !o.optBoolean("vision"))) continue;
                String id = o.optString("id");
                if (isOpenRouterModelRejected(prefs, id)) continue;
                models.add(new OpenRouterModel(id, o.optString("name"),
                        o.optBoolean("free"), o.optBoolean("vision"), o.optDouble("intelligenceIndex", Double.NaN)));
            }
        } catch (Exception ignored) { }
        return models;
    }

    public static OpenRouterModel getBestFreeOpenRouterModel(SharedPreferences prefs, boolean vision) {
        OpenRouterModel best = getNextFreeOpenRouterModel(prefs, vision, new HashSet<>());
        if (best != null) return best;
        String fallback = vision ? "google/gemma-4-26b-a4b-it:free" : "inclusionai/ling-3.1-flash";
        if (isOpenRouterModelRejected(prefs, fallback)) fallback = vision
                ? "google/gemma-4-31b-it:free" : "google/gemma-4-26b-a4b-it:free";
        return new OpenRouterModel(fallback, fallback, true, vision);
    }

    public static OpenRouterModel getNextFreeOpenRouterModel(SharedPreferences prefs, boolean vision,
                                                              Set<String> excludedIds) {
        List<OpenRouterModel> models = getAvailableOpenRouterModels(prefs, vision);
        OpenRouterModel bestScored = null;
        OpenRouterModel firstFree = null;
        for (OpenRouterModel model : models) {
            if (!model.free || isSessionFailed(model.id) || (excludedIds != null && excludedIds.contains(model.id))) continue;
            if (firstFree == null) firstFree = model;
            if (!Double.isNaN(model.intelligenceIndex)
                    && (bestScored == null || model.intelligenceIndex > bestScored.intelligenceIndex)) {
                bestScored = model;
            }
        }
        if (bestScored != null) return bestScored;
        if (firstFree != null) return firstFree;
        String[] fallbacks = vision
                ? new String[]{"google/gemma-4-26b-a4b-it:free", "google/gemma-4-31b-it:free"}
                : new String[]{"inclusionai/ling-3.1-flash", "google/gemma-4-26b-a4b-it:free"};
        for (String fallback : fallbacks) {
            if (!isOpenRouterModelRejected(prefs, fallback)
                    && !isSessionFailed(fallback)
                    && (excludedIds == null || !excludedIds.contains(fallback)))
                return new OpenRouterModel(fallback, fallback, true, vision);
        }
        return null;
    }

    public static String resolveOpenRouterModel(SharedPreferences prefs, String configured, boolean vision) {
        if (OPENROUTER_AUTO_FREE_BEST.equals(configured)) {
            String lastWorking = prefs.getString(vision ? KEY_OPENROUTER_VISION_LAST_WORKING_MODEL : KEY_OPENROUTER_LAST_WORKING_MODEL, "").trim();
            if (!lastWorking.isEmpty() && !isOpenRouterModelRejected(prefs, lastWorking) && !isSessionFailed(lastWorking)) {
                return lastWorking;
            }
            return getBestFreeOpenRouterModel(prefs, vision).id;
        }
        return configured;
    }

    public static void fetchAvailableOpenRouterModelsAsync(Context context, Runnable onComplete) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        Executors.newSingleThreadExecutor().execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://openrouter.ai/api/v1/models?sort=intelligence-high-to-low");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET"); conn.setConnectTimeout(10000); conn.setReadTimeout(20000);
                String key = prefs.getString(KEY_OPENROUTER_KEY, "").trim();
                if (!key.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + key);
                if (conn.getResponseCode() == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder body = new StringBuilder(); String line;
                    while ((line = reader.readLine()) != null) body.append(line);
                    reader.close();
                    JSONArray data = new JSONObject(body.toString()).optJSONArray("data");
                    JSONArray valid = new JSONArray();
                    List<OpenRouterModel> parsed = new ArrayList<>();
                    if (data != null) for (int i = 0; i < data.length(); i++) {
                        JSONObject m = data.optJSONObject(i);
                        if (m == null) continue;
                        String id = m.optString("id", "").trim();
                        String name = m.optString("name", id).trim();
                        JSONObject arch = m.optJSONObject("architecture");
                        JSONArray inputs = arch != null ? arch.optJSONArray("input_modalities") : null;
                        JSONArray outputs = arch != null ? arch.optJSONArray("output_modalities") : null;
                        boolean textIn = hasValue(inputs, "text");
                        boolean textOut = hasValue(outputs, "text");
                        if (id.isEmpty() || !textIn || !textOut) continue;
                        boolean image = hasValue(inputs, "image");
                        JSONObject pricing = m.optJSONObject("pricing");
                        boolean free = pricing != null && isZero(pricing.optString("prompt", ""))
                                && isZero(pricing.optString("completion", ""))
                                && isZero(pricing.optString("request", "0"))
                                && (!image || isZero(pricing.optString("image", "0")));
                        JSONObject benchmarks = m.optJSONObject("benchmarks");
                        JSONObject artificialAnalysis = benchmarks != null ? benchmarks.optJSONObject("artificial_analysis") : null;
                        double intelligence = artificialAnalysis != null
                                ? artificialAnalysis.optDouble("intelligence_index", Double.NaN) : Double.NaN;
                        OpenRouterModel model = new OpenRouterModel(id, name, free, image, intelligence);
                        parsed.add(model);
                    }
                    // The API returns models by intelligence score; stable sorting groups free first
                    // while preserving that score order within the free and paid groups.
                    parsed.sort((a, b) -> a.free == b.free ? 0 : (a.free ? -1 : 1));
                    for (OpenRouterModel m : parsed) valid.put(new JSONObject().put("id", m.id)
                            .put("name", m.name).put("free", m.free).put("vision", m.vision)
                            .put("intelligenceIndex", Double.isNaN(m.intelligenceIndex) ? JSONObject.NULL : m.intelligenceIndex));
                    if (valid.length() > 0) prefs.edit().putString(KEY_CACHED_OPENROUTER_MODELS, valid.toString()).apply();
                }
            } catch (Exception e) { Log.w(TAG, "Could not refresh OpenRouter model catalog", e); }
            finally {
                if (conn != null) conn.disconnect();
                if (onComplete != null) new Handler(Looper.getMainLooper()).post(onComplete);
            }
        });
    }

    private static boolean hasValue(JSONArray arr, String wanted) {
        if (arr == null) return false;
        for (int i = 0; i < arr.length(); i++) if (wanted.equalsIgnoreCase(arr.optString(i))) return true;
        return false;
    }

    private static boolean isZero(String price) {
        try { return Double.parseDouble(price) == 0d; } catch (Exception e) { return false; }
    }

    public static List<String> getAvailableGeminiModels(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String cached = prefs.getString(KEY_CACHED_GEMINI_MODELS, "");
        List<String> list = new ArrayList<>();
        if (!cached.isEmpty()) {
            String[] parts = cached.split(",");
            for (String p : parts) {
                String trimmed = p.trim();
                if (!trimmed.isEmpty() && !list.contains(trimmed)) {
                    list.add(trimmed);
                }
            }
        }
        if (list.isEmpty()) {
            list.add("gemini-4-hydrogen");
            list.add("gemini-4-neon");
            list.add("gemini-4-carbon");
            list.add("gemini-4-argon");
            list.add("gemini-3.8-flash");
            list.add("gemini-3.5-flash-lite");
            list.add("gemini-3.5-flash");
            list.add("gemini-2.5-flash");
        }
        return list;
    }

    private static boolean isSupportedGeminiChatModel(String name) {
        if (name == null || name.isEmpty()) return false;
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (!lower.startsWith("gemini-") && !lower.startsWith("gemma-")) return false;
        String[] excluded = {
                "tts", "image", "robotics", "computer-use", "transcribe",
                "live", "omni", "nano-banana", "lyria", "deep-research", "embedding", "aqa"
        };
        for (String token : excluded) {
            if (lower.contains(token)) return false;
        }
        return true;
    }

    private static int parseFamilyVersionScore(String lowerName, String prefix) {
        if (lowerName == null || !lowerName.startsWith(prefix)) return -1;
        String rest = lowerName.substring(prefix.length());
        int i = 0;
        while (i < rest.length() && Character.isDigit(rest.charAt(i))) i++;
        if (i == 0) return -1;
        int major = Integer.parseInt(rest.substring(0, i));
        int minor = 0;
        if (i < rest.length() && rest.charAt(i) == '.') {
            int j = i + 1;
            while (j < rest.length() && Character.isDigit(rest.charAt(j))) j++;
            if (j > i + 1) {
                minor = Integer.parseInt(rest.substring(i + 1, j));
            }
        }
        return major * 100 + Math.min(99, minor);
    }

    public static boolean supportsGeminiVision(String name) {
        if (name == null) return false;
        String lower = name.trim().toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("gemini-")) return true;
        return parseFamilyVersionScore(lower, "gemma-") >= 300;
    }

    private static int getGeminiModelSortRank(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("gemini-")) {
            int ver = parseFamilyVersionScore(lower, "gemini-");
            if (ver > 0) {
                int subTier;
                if (lower.contains("hydrogen")) subTier = 0;
                else if (lower.contains("neon")) subTier = 1;
                else if (lower.contains("carbon")) subTier = 2;
                else if (lower.contains("argon")) subTier = 3;
                else if (lower.contains("flash-lite")) subTier = 4;
                else if (lower.contains("flash")) subTier = 5;
                else if (lower.contains("pro")) subTier = 6;
                else subTier = 7;
                return (100000 - ver * 10) + subTier;
            }
            return 100000 + (lower.contains("-latest") ? 0 : 10);
        }
        if (lower.startsWith("gemma-")) {
            int ver = parseFamilyVersionScore(lower, "gemma-");
            return 200000 - Math.max(0, ver);
        }
        return 300000;
    }

    /** Configures fast low-latency thinking settings compatible with each Gemini generation. */
    public static void applyGeminiThinkingConfig(JSONObject genConfig, String model) {
        if (genConfig == null || model == null) return;
        String lower = model.trim().toLowerCase(java.util.Locale.ROOT);
        try {
            int ver = parseFamilyVersionScore(lower, "gemini-");
            if (ver >= 300) {
                String level = lower.startsWith("gemini-3.5-flash-lite") ? "minimal" : "low";
                genConfig.put("thinkingConfig", new JSONObject().put("thinkingLevel", level));
            } else if (lower.equals("gemini-2.5-flash") || lower.equals("gemini-2.5-flash-lite")) {
                genConfig.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
            }
        } catch (Exception ignored) { }
    }

    /** Extracts non-thought text content from Gemini candidate parts. */
    public static String extractGeminiPartsText(JSONArray partsArr) {
        if (partsArr == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < partsArr.length(); i++) {
            JSONObject part = partsArr.optJSONObject(i);
            if (part == null || part.optBoolean("thought", false)) continue;
            String text = part.optString("text", "");
            if (!text.isEmpty()) sb.append(text);
        }
        return sb.toString();
    }

    public static void fetchAvailableGeminiModelsAsync(Context context, Runnable onComplete) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String apiKey = prefs.getString(KEY_GEMINI_KEY, "").trim();
        if (apiKey.isEmpty()) return;

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<String> validModels = new ArrayList<>();
                String pageToken = null;
                for (int page = 0; page < 5; page++) {
                    String endpoint = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key="
                            + java.net.URLEncoder.encode(apiKey, "UTF-8");
                    if (pageToken != null && !pageToken.isEmpty()) {
                        endpoint += "&pageToken=" + java.net.URLEncoder.encode(pageToken, "UTF-8");
                    }
                    URL url = new URL(endpoint);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(12000);

                    if (conn.getResponseCode() != 200) {
                        conn.disconnect();
                        break;
                    }
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    reader.close();
                    conn.disconnect();

                    JSONObject obj = new JSONObject(sb.toString());
                    JSONArray models = obj.optJSONArray("models");
                    if (models != null) {
                        for (int i = 0; i < models.length(); i++) {
                            JSONObject m = models.getJSONObject(i);
                            String name = m.optString("name", "");
                            if (name.startsWith("models/")) name = name.substring("models/".length());
                            JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                            boolean canGenerate = false;
                            if (methods != null) {
                                for (int j = 0; j < methods.length(); j++) {
                                    if ("generateContent".equals(methods.optString(j))) {
                                        canGenerate = true;
                                        break;
                                    }
                                }
                            }
                            if (canGenerate && isSupportedGeminiChatModel(name) && !validModels.contains(name)) {
                                validModels.add(name);
                            }
                        }
                    }
                    pageToken = obj.optString("nextPageToken", "").trim();
                    if (pageToken.isEmpty()) break;
                }

                if (!validModels.isEmpty()) {
                    validModels.sort((a, b) -> {
                        int cmp = Integer.compare(getGeminiModelSortRank(a), getGeminiModelSortRank(b));
                        return cmp != 0 ? cmp : a.compareTo(b);
                    });

                    StringBuilder cacheSb = new StringBuilder();
                    for (int i = 0; i < validModels.size(); i++) {
                        if (i > 0) cacheSb.append(",");
                        cacheSb.append(validModels.get(i));
                    }
                    prefs.edit().putString(KEY_CACHED_GEMINI_MODELS, cacheSb.toString()).apply();
                    Log.d(TAG, "Cached " + validModels.size() + " live Gemini models from API");
                }
            } catch (Exception e) {
                Log.w(TAG, "Could not fetch models dynamically: " + e.getMessage());
            }

            if (onComplete != null) {
                new Handler(Looper.getMainLooper()).post(onComplete);
            }
        });
    }

    public static final String DELIMITER_QUESTIONS = "---SUGGESTED_QUESTIONS---";
    public static final String DELIMITER_LENS_BOXES = "---LENS_BOXES---";
    public static final String DELIMITER_OBJECTS = "---DETECTED_OBJECTS---";

    private static final String SYSTEM_PROMPT =
            "Eres el asistente de inteligencia artificial de YouTube integrado en OmniTV para Smart TVs.\n"
            + "Tu objetivo es ayudar al usuario a comprender, resumir y explorar videos de YouTube y pantallas de TV de manera visual, clara y estructurada.\n\n"
            + "PAUTAS DE RESPUESTA:\n"
            + "1. Responde SIEMPRE en español conciso, claro y directo.\n"
            + "2. Estructura la información en puntos o tarjetas breves (1 o 2 oraciones por punto). No uses párrafos largos de texto corrido.\n"
            + "3. TIMESTAMPS: Cuando el usuario pida 'Puntos Clave', 'Momentos' o un resumen cronológico, inicia cada punto clave con su marca de tiempo exacta entre corchetes, por ejemplo:\n"
            + "   [01:23] Título o momento: explicación breve de lo que ocurre.\n"
            + "   [04:50] Otro punto relevante: detalle conciso.\n"
            + "   Si la transcripción no tiene marcas de tiempo, inicia cada punto con viñeta simple.\n"
            + "4. Al final de CADA una de tus respuestas, agrega OBLIGATORIAMENTE la línea exacta '" + DELIMITER_QUESTIONS + "' y justo debajo EXACTAMENTE 3 preguntas de seguimiento atractivas y relevantes para que el usuario pueda seguir explorando con su control remoto, una por línea numerada:\n"
            + "1. [Pregunta corta 1]\n"
            + "2. [Pregunta corta 2]\n"
            + "3. [Pregunta corta 3]\n\n"
            + "REGLA ESTRICTA DE NO REPETICIÓN:\n"
            + "- NUNCA repitas preguntas, temas o aspectos que el usuario ya haya preguntado o que ya hayas respondido en turnos anteriores de la conversación.\n"
            + "- Formula SIEMPRE 3 preguntas COMPLETAMENTE NUEVAS, frescas e intrigantes sobre aspectos aún no explorados del video o la escena.";

    public static String getSystemPrompt(String chatLang) {
        boolean isEnglish = "en".equalsIgnoreCase(chatLang);
        if (isEnglish) {
            return "You are the YouTube & TV AI assistant integrated into OmniTV for Smart TVs.\n"
                    + "Your goal is to help the user understand, summarize, and explore YouTube videos and TV screens in a visual, clear, and structured way.\n\n"
                    + "RESPONSE GUIDELINES:\n"
                    + "1. ALWAYS respond in clear, concise, and direct ENGLISH.\n"
                    + "2. Structure information into short bullet points or cards (1 or 2 sentences per point). Do not use long walls of text.\n"
                    + "3. TIMESTAMPS: When the user asks for 'Key Points', 'Moments', or chronological summaries, start each key point with its exact timestamp in brackets, e.g.:\n"
                    + "   [01:23] Title or moment: brief explanation.\n"
                    + "   [04:50] Another relevant point: concise detail.\n"
                    + "   If the transcript does not have timestamps, start each point with a simple bullet.\n"
                    + "4. At the very end of EVERY response, MUST include the exact line '" + DELIMITER_QUESTIONS + "' and right below EXACTLY 3 engaging follow-up questions for the user to explore with their TV remote, one per numbered line:\n"
                    + "1. [Short question 1]\n"
                    + "2. [Short question 2]\n"
                    + "3. [Short question 3]\n\n"
                    + "STRICT NON-REPETITION RULE:\n"
                    + "- NEVER repeat questions, topics, or aspects previously asked or answered in earlier turns.\n"
                    + "- Formulate 3 completely new, fresh questions about unexplored aspects.";
        } else {
            return SYSTEM_PROMPT;
        }
    }

    private static String getSystemPromptWithWebSearch(SharedPreferences prefs, String chatLang) {
        String prompt = getSystemPrompt(chatLang);
        if (!prefs.getBoolean("ai_web_search_enabled", true)) return prompt;
        boolean isEnglish = "en".equalsIgnoreCase(chatLang);
        return prompt + (isEnglish
                ? "\n\nWEB SEARCH: A real-time web search tool is available. Search proactively whenever the supplied video title, transcript, or conversation does not contain enough information to answer, whenever you are uncertain, and whenever the question asks about external facts, names, groups, or current information—even if the user did not explicitly say 'search'. Never conclude that something does not exist just because it is absent from the transcript or your internal knowledge; search first. If the search returns no reliable evidence, say that no reliable results were found rather than claiming the subject does not exist. Never claim you cannot browse while this tool is available. Summarize what the search found and cite the source URLs returned by the tool."
                : "\n\nBÚSQUEDA WEB: Tienes disponible una herramienta de búsqueda web en tiempo real. Busca proactivamente cuando el título, la transcripción o la conversación no contengan información suficiente para responder, cuando tengas dudas o cuando la consulta trate de datos externos, nombres, grupos o información actual, aunque el usuario no diga explícitamente «busca». No concluyas que algo no existe solo porque no aparece en la transcripción o en tu conocimiento interno: primero busca en la web. Si la búsqueda no encuentra evidencia confiable, di que no encontraste resultados confiables en vez de afirmar que el tema no existe. No digas que no puedes navegar mientras esta herramienta esté disponible. Resume los resultados y cita las URL de las fuentes devueltas por la herramienta.");
    }

    private static String appendOpenRouterCitations(String answer, JSONObject message, String chatLang) {
        JSONArray annotations = message.optJSONArray("annotations");
        if (annotations == null || annotations.length() == 0) return answer;
        java.util.LinkedHashMap<String, String> sources = new java.util.LinkedHashMap<>();
        for (int i = 0; i < annotations.length(); i++) {
            JSONObject annotation = annotations.optJSONObject(i);
            if (annotation == null) continue;
            JSONObject citation = annotation.optJSONObject("url_citation");
            if (citation == null && "url_citation".equals(annotation.optString("type"))) citation = annotation;
            if (citation == null) continue;
            String url = citation.optString("url", "").trim();
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue;
            String title = citation.optString("title", "").trim();
            sources.put(url, title.isEmpty() ? url : title + " — " + url);
        }
        if (sources.isEmpty()) return answer;
        boolean isEnglish = "en".equalsIgnoreCase(chatLang);
        StringBuilder result = new StringBuilder(answer != null ? answer : "");
        result.append("\n\n🔗 ").append(isEnglish ? "Web sources:" : "Fuentes web:").append('\n');
        int count = 0;
        for (String source : sources.values()) {
            if (count++ >= 5) break;
            result.append("• ").append(source).append('\n');
        }
        return result.toString();
    }

    public static class ChatMessage {
        public final String role; // "user" or "model" / "assistant"
        public final String content;

        public ChatMessage(String role, String content) {
            this.role = role;
            this.content = content;
        }
    }

    public static class AiPointItem {
        public final String timestampStr;
        public final long timestampMs;
        public final String text;
        public final boolean hasTimestamp;

        public AiPointItem(String timestampStr, long timestampMs, String text) {
            this.timestampStr = timestampStr;
            this.timestampMs = timestampMs;
            this.text = text != null ? text.trim() : "";
            this.hasTimestamp = timestampStr != null && !timestampStr.isEmpty() && timestampMs >= 0;
        }
    }

    public interface AiCallback {
        void onSuccess(String rawAnswer, List<AiPointItem> items, List<String> suggestedQuestions);
        void onError(String errorMessage);
    }

    public static class LensBoxItem {
        public final int ymin;
        public final int xmin;
        public final int ymax;
        public final int xmax;
        public final String originalText;
        public final String translatedText;
        public final String locationHint;

        public LensBoxItem(int ymin, int xmin, int ymax, int xmax, String originalText, String translatedText, String locationHint) {
            this.ymin = ymin;
            this.xmin = xmin;
            this.ymax = ymax;
            this.xmax = xmax;
            this.originalText = originalText != null ? originalText.trim() : "";
            this.translatedText = translatedText != null ? translatedText.trim() : "";
            this.locationHint = locationHint != null ? locationHint.trim() : "";
        }
    }

    public static class VisionResult {
        public final String rawAnswer;
        public final List<String> detectedObjects;
        public final List<LensBoxItem> lensBoxes;
        public final List<String> suggestedQuestions;

        public VisionResult(String rawAnswer, List<String> detectedObjects, List<LensBoxItem> lensBoxes, List<String> suggestedQuestions) {
            this.rawAnswer = rawAnswer != null ? rawAnswer.trim() : "";
            this.detectedObjects = detectedObjects != null ? detectedObjects : new ArrayList<>();
            this.lensBoxes = lensBoxes != null ? lensBoxes : new ArrayList<>();
            this.suggestedQuestions = suggestedQuestions != null ? suggestedQuestions : new ArrayList<>();
        }
    }

    public interface VisionCallback {
        void onSuccess(VisionResult result);
        void onError(String errorMessage);
    }

    private static AiSummaryEngine instance;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static synchronized AiSummaryEngine getInstance() {
        if (instance == null) {
            instance = new AiSummaryEngine();
        }
        return instance;
    }

    public void queryAi(Context context, String videoTitle, String transcript,
                        List<ChatMessage> conversationHistory, String currentQuestion,
                        AiCallback callback) {
        queryAi(context, videoTitle, transcript, conversationHistory, currentQuestion, "es", callback);
    }

    public void queryAi(Context context, String videoTitle, String transcript,
                        List<ChatMessage> conversationHistory, String currentQuestion,
                        String chatLang, AiCallback callback) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int provider = prefs.getInt(KEY_AI_PROVIDER, 0); // Default: Gemini Direct

        executor.execute(() -> {
            try {
                if (provider == 0) {
                    callGeminiDirect(prefs, videoTitle, transcript, conversationHistory, currentQuestion, chatLang, callback);
                } else {
                    callOpenRouter(prefs, videoTitle, transcript, conversationHistory, currentQuestion, chatLang, callback);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error executing AI query", e);
                postError(callback, "Error: " + e.getMessage());
            }
        });
    }

    private void callGeminiDirect(SharedPreferences prefs, String videoTitle, String transcript,
                                  List<ChatMessage> history, String currentQuestion,
                                  String chatLang, AiCallback callback) {
        String apiKey = prefs.getString(KEY_GEMINI_KEY, "").trim();
        if (apiKey.isEmpty()) {
            postError(callback, "⚠️ Clave de Gemini no configurada.\nConfigúrala en el menú o vía ADB.");
            return;
        }

        String model = prefs.getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL).trim();
        if (model.isEmpty()) model = DEFAULT_GEMINI_MODEL;

        try {
            String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey;
            URL url = new URL(endpoint);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setConnectTimeout(25000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);

            JSONObject body = new JSONObject();

            // Generation config with low/minimal thinking for fast TV response
            JSONObject genConfig = new JSONObject();
            genConfig.put("temperature", 0.7);
            genConfig.put("maxOutputTokens", 4096);
            applyGeminiThinkingConfig(genConfig, model);
            body.put("generationConfig", genConfig);

            // Google Search Grounding tool (if enabled in preferences or requested; skip for Gemma models)
            boolean webSearchEnabled = prefs.getBoolean("ai_web_search_enabled", true);
            if (webSearchEnabled && !model.toLowerCase(java.util.Locale.ROOT).startsWith("gemma-")) {
                JSONArray toolsArr = new JSONArray();
                JSONObject googleSearchTool = new JSONObject();
                googleSearchTool.put("googleSearch", new JSONObject());
                toolsArr.put(googleSearchTool);
                body.put("tools", toolsArr);
            }

            // System instruction
            JSONObject systemInstruction = new JSONObject();
            JSONArray sysParts = new JSONArray();
            JSONObject sysPart = new JSONObject();
            sysPart.put("text", getSystemPromptWithWebSearch(prefs, chatLang));
            sysParts.put(sysPart);
            systemInstruction.put("parts", sysParts);
            body.put("systemInstruction", systemInstruction);

            // Contents array
            JSONArray contents = new JSONArray();

            // First turn: inject video context
            StringBuilder initialPrompt = new StringBuilder();
            if (videoTitle != null && !videoTitle.trim().isEmpty()) {
                initialPrompt.append("Título del video: \"").append(videoTitle.trim()).append("\"\n\n");
            }
            if (transcript != null && !transcript.trim().isEmpty()) {
                String safeTranscript = transcript;
                if (safeTranscript.length() > 80000) {
                    safeTranscript = safeTranscript.substring(0, 80000) + "\n...[transcripción truncada]";
                }
                initialPrompt.append("Transcripción del video:\n\"\"\"\n").append(safeTranscript).append("\n\"\"\"\n\n");
            }

            // If we have history, build turns
            if (history != null && !history.isEmpty()) {
                for (int i = 0; i < history.size(); i++) {
                    ChatMessage msg = history.get(i);
                    JSONObject turn = new JSONObject();
                    turn.put("role", "assistant".equals(msg.role) ? "model" : "user");
                    JSONArray parts = new JSONArray();
                    JSONObject part = new JSONObject();

                    if (i == 0 && "user".equals(msg.role)) {
                        part.put("text", initialPrompt.toString() + "Pregunta: " + msg.content);
                    } else {
                        part.put("text", msg.content);
                    }
                    parts.put(part);
                    turn.put("parts", parts);
                    contents.put(turn);
                }

                // Current question
                JSONObject curTurn = new JSONObject();
                curTurn.put("role", "user");
                JSONArray curParts = new JSONArray();
                JSONObject curPart = new JSONObject();
                StringBuilder qBuilder = new StringBuilder(currentQuestion);
                StringBuilder prevQuestions = new StringBuilder();
                for (ChatMessage m : history) {
                    if ("user".equals(m.role) && m.content != null && !m.content.trim().isEmpty()) {
                        if (prevQuestions.length() > 0) prevQuestions.append("; ");
                        prevQuestions.append(m.content.trim());
                    }
                }
                if (prevQuestions.length() > 0) {
                    qBuilder.append("\n\n(Instrucción importante para '").append(DELIMITER_QUESTIONS).append("': Las 3 preguntas sugeridas al final deben ser completamente nuevas y distintas a las ya consultadas: ")
                            .append(prevQuestions.toString())
                            .append(")");
                }
                curPart.put("text", qBuilder.toString());
                curParts.put(curPart);
                curTurn.put("parts", curParts);
                contents.put(curTurn);
            } else {
                // First question
                JSONObject turn = new JSONObject();
                turn.put("role", "user");
                JSONArray parts = new JSONArray();
                JSONObject part = new JSONObject();
                part.put("text", initialPrompt.toString() + "Instrucción / Pregunta:\n" + currentQuestion);
                parts.put(part);
                turn.put("parts", parts);
                contents.put(turn);
            }

            body.put("contents", contents);

            byte[] jsonBytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(jsonBytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBytes);
                os.flush();
            }

            int responseCode = conn.getResponseCode();
            InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            br.close();

            if (responseCode != 200) {
                Log.e(TAG, "Gemini API error code: " + responseCode + " - " + sb.toString());
                String errMessage = parseGeminiError(sb.toString(), responseCode);
                postError(callback, errMessage);
                return;
            }

            JSONObject resJson = new JSONObject(sb.toString());
            JSONArray candidates = resJson.optJSONArray("candidates");
            if (candidates != null && candidates.length() > 0) {
                JSONObject first = candidates.getJSONObject(0);
                JSONObject contentObj = first.optJSONObject("content");
                if (contentObj != null) {
                    JSONArray partsArr = contentObj.optJSONArray("parts");
                    String fullText = extractGeminiPartsText(partsArr);
                    if (!fullText.isEmpty()) {

                        // Extract Grounding metadata / web search citations
                        JSONObject groundingMeta = first.optJSONObject("groundingMetadata");
                        if (groundingMeta != null) {
                            JSONArray webSearchQueries = groundingMeta.optJSONArray("webSearchQueries");
                            JSONArray searchChunks = groundingMeta.optJSONArray("groundingChunks");
                            if (searchChunks != null && searchChunks.length() > 0) {
                                StringBuilder sourcesSb = new StringBuilder();
                                boolean isEn = "en".equalsIgnoreCase(chatLang);
                                sourcesSb.append("\n\n").append(isEn ? "🔗 Web Sources & References:" : "🔗 Fuentes y Referencias Web:").append("\n");
                                for (int c = 0; c < Math.min(searchChunks.length(), 4); c++) {
                                    JSONObject chunk = searchChunks.optJSONObject(c);
                                    if (chunk != null) {
                                        JSONObject web = chunk.optJSONObject("web");
                                        if (web != null) {
                                            String uri = web.optString("uri", "");
                                            String title = web.optString("title", uri);
                                            sourcesSb.append("• ").append(title).append("\n");
                                        }
                                    }
                                }
                                fullText = fullText + sourcesSb.toString();
                            }
                        }

                        parseAndDeliver(fullText, callback);
                        return;
                    }
                }
            }

            postError(callback, "Gemini no devolvió texto en la respuesta.");
        } catch (Exception e) {
            Log.e(TAG, "Exception calling Gemini Direct", e);
            postError(callback, "Error de conexión con Gemini: " + e.getMessage());
        }
    }

    private void callOpenRouter(SharedPreferences prefs, String videoTitle, String transcript,
                                List<ChatMessage> history, String currentQuestion,
                                String chatLang, AiCallback callback) {
        String apiKey = prefs.getString(KEY_OPENROUTER_KEY, "").trim();
        if (apiKey.isEmpty()) {
            postError(callback, "⚠️ Clave de OpenRouter no configurada.\nConfigúrala en el menú o vía ADB.");
            return;
        }

        String model = resolveOpenRouterModel(prefs,
                prefs.getString(KEY_OPENROUTER_MODEL, DEFAULT_OPENROUTER_MODEL).trim(), false);
        if (model.isEmpty()) model = DEFAULT_OPENROUTER_MODEL;
        boolean automatic = OPENROUTER_AUTO_FREE_BEST.equals(
                prefs.getString(KEY_OPENROUTER_MODEL, DEFAULT_OPENROUTER_MODEL).trim());
        callOpenRouterAttempt(prefs, videoTitle, transcript, history, currentQuestion, chatLang,
                callback, model, automatic, new HashSet<>());
    }

    private void callOpenRouterAttempt(SharedPreferences prefs, String videoTitle, String transcript,
                                       List<ChatMessage> history, String currentQuestion,
                                       String chatLang, AiCallback callback, String model, boolean automatic,
                                       Set<String> attemptedModels) {
        attemptedModels.add(model);
        String apiKey = prefs.getString(KEY_OPENROUTER_KEY, "").trim();
        try {
            URL url = new URL("https://openrouter.ai/api/v1/chat/completions");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            conn.setRequestProperty("HTTP-Referer", "https://github.com/ismael6499/omnitv");
            conn.setRequestProperty("X-Title", "OmniTV AI Summary");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(30000);
            conn.setDoOutput(true);

            JSONObject body = new JSONObject();
            body.put("model", model);

            JSONArray messages = new JSONArray();

            // System prompt
            JSONObject sysMsg = new JSONObject();
            sysMsg.put("role", "system");
            sysMsg.put("content", getSystemPromptWithWebSearch(prefs, chatLang));
            messages.put(sysMsg);

            // First turn: inject video context
            StringBuilder initialPrompt = new StringBuilder();
            if (videoTitle != null && !videoTitle.trim().isEmpty()) {
                initialPrompt.append("Título del video: \"").append(videoTitle.trim()).append("\"\n\n");
            }
            if (transcript != null && !transcript.trim().isEmpty()) {
                String safeTranscript = transcript;
                if (safeTranscript.length() > 60000) {
                    safeTranscript = safeTranscript.substring(0, 60000) + "\n...[transcripción truncada]";
                }
                initialPrompt.append("Transcripción del video:\n\"\"\"\n").append(safeTranscript).append("\n\"\"\"\n\n");
            }

            if (history != null && !history.isEmpty()) {
                for (int i = 0; i < history.size(); i++) {
                    ChatMessage msg = history.get(i);
                    JSONObject m = new JSONObject();
                    m.put("role", msg.role);
                    if (i == 0 && "user".equals(msg.role)) {
                        m.put("content", initialPrompt.toString() + "Pregunta: " + msg.content);
                    } else {
                        m.put("content", msg.content);
                    }
                    messages.put(m);
                }

                JSONObject cur = new JSONObject();
                cur.put("role", "user");
                StringBuilder qBuilder = new StringBuilder(currentQuestion);
                StringBuilder prevQuestions = new StringBuilder();
                for (ChatMessage m : history) {
                    if ("user".equals(m.role) && m.content != null && !m.content.trim().isEmpty()) {
                        if (prevQuestions.length() > 0) prevQuestions.append("; ");
                        prevQuestions.append(m.content.trim());
                    }
                }
                if (prevQuestions.length() > 0) {
                    qBuilder.append("\n\n(Instrucción importante para '").append(DELIMITER_QUESTIONS).append("': Las 3 preguntas sugeridas al final deben ser completamente nuevas y distintas a las ya consultadas: ")
                            .append(prevQuestions.toString())
                            .append(")");
                }
                cur.put("content", qBuilder.toString());
                messages.put(cur);
            } else {
                JSONObject m = new JSONObject();
                m.put("role", "user");
                m.put("content", initialPrompt.toString() + "Instrucción / Pregunta:\n" + currentQuestion);
                messages.put(m);
            }

            body.put("messages", messages);

            // OpenRouter does not inherit Gemini's Google Search grounding configuration.
            // Send its server-side search tool explicitly when the Web toggle is enabled.
            if (prefs.getBoolean("ai_web_search_enabled", true)) {
                JSONArray tools = new JSONArray();
                JSONObject webSearchTool = new JSONObject();
                webSearchTool.put("type", "openrouter:web_search");
                JSONObject parameters = new JSONObject();
                parameters.put("engine", "auto");
                parameters.put("max_results", 5);
                parameters.put("max_total_results", 10);
                parameters.put("max_uses", 2);
                parameters.put("search_context_size", "medium");
                webSearchTool.put("parameters", parameters);
                tools.put(webSearchTool);
                body.put("tools", tools);
                body.put("max_tool_calls", 4);
            }

            byte[] jsonBytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(jsonBytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBytes);
                os.flush();
            }

            int responseCode = conn.getResponseCode();
            InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            br.close();

            if (responseCode != 200) {
                if (automatic && shouldRetryOpenRouterWithNextFreeModel(responseCode, sb.toString())) {
                    if (isOpenRouterEndpointRejection(responseCode, sb.toString())) {
                        rememberRejectedOpenRouterModel(prefs, model);
                    } else {
                        rememberSessionFailedModel(model);
                    }
                    if (model.equals(prefs.getString(KEY_OPENROUTER_LAST_WORKING_MODEL, ""))) {
                        prefs.edit().remove(KEY_OPENROUTER_LAST_WORKING_MODEL).apply();
                    }
                    OpenRouterModel next = getNextFreeOpenRouterModel(prefs, false, attemptedModels);
                    if (next != null) {
                        String nextModel = next.id;
                        Log.w(TAG, "OpenRouter text rejected " + model + "; retrying with " + nextModel);
                        conn.disconnect();
                        callOpenRouterAttempt(prefs, videoTitle, transcript, history, currentQuestion,
                                chatLang, callback, nextModel, automatic, attemptedModels);
                        return;
                    }
                    postError(callback, "OpenRouter no pudo usar los modelos de texto gratuitos disponibles. Elegí otro modelo o pulsa «Reintentar modelos rechazados» en la configuración.");
                    return;
                }
                Log.e(TAG, "OpenRouter API error: " + responseCode + " - " + sb.toString());
                postError(callback, "Error OpenRouter (" + responseCode + "): " + sb.toString());
                return;
            }

            JSONObject resJson = new JSONObject(sb.toString());
            JSONArray choices = resJson.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
                if (msg != null) {
                    if (automatic) {
                        prefs.edit().putString(KEY_OPENROUTER_LAST_WORKING_MODEL, model).apply();
                    }
                    String fullText = appendOpenRouterCitations(msg.optString("content", ""), msg, chatLang);
                    parseAndDeliver(fullText, callback);
                    return;
                }
            }

            postError(callback, "OpenRouter no devolvió contenido.");
        } catch (Exception e) {
            Log.e(TAG, "Exception calling OpenRouter with model " + model, e);
            rememberSessionFailedModel(model);
            if (model.equals(prefs.getString(KEY_OPENROUTER_LAST_WORKING_MODEL, ""))) {
                prefs.edit().remove(KEY_OPENROUTER_LAST_WORKING_MODEL).apply();
            }
            OpenRouterModel next = automatic ? getNextFreeOpenRouterModel(prefs, false, attemptedModels) : null;
            if (next != null) {
                Log.w(TAG, "OpenRouter text request failed for " + model + "; retrying with " + next.id);
                callOpenRouterAttempt(prefs, videoTitle, transcript, history, currentQuestion,
                        chatLang, callback, next.id, automatic, attemptedModels);
                return;
            }
            postError(callback, "No se pudo completar la consulta con los modelos gratuitos disponibles de OpenRouter.");
        }
    }

    private void parseAndDeliver(String rawText, AiCallback callback) {
        String answer = rawText;
        List<String> questions = new ArrayList<>();

        if (rawText.contains(DELIMITER_QUESTIONS)) {
            int idx = rawText.indexOf(DELIMITER_QUESTIONS);
            answer = rawText.substring(0, idx).trim();
            String qBlock = rawText.substring(idx + DELIMITER_QUESTIONS.length()).trim();

            String[] lines = qBlock.split("\n");
            for (String l : lines) {
                String clean = l.trim().replaceAll("^[0-9]+[.)-]\\s*", "").trim();
                if (!clean.isEmpty()) {
                    questions.add(clean);
                }
            }
        }

        // Fallback default suggestions if AI didn't format delimiter properly
        if (questions.isEmpty()) {
            questions.add("¿Cuáles son las conclusiones principales?");
            questions.add("¿Qué detalles o ejemplos destacados dio?");
            questions.add("¿Qué recomendaciones o consejos brinda?");
        }

        final String finalAnswer = answer;
        final List<AiPointItem> items = parseContentItems(answer);
        final List<String> finalQuestions = questions;
        mainHandler.post(() -> callback.onSuccess(finalAnswer, items, finalQuestions));
    }

    public static List<AiPointItem> parseContentItems(String answer) {
        List<AiPointItem> items = new ArrayList<>();
        if (answer == null || answer.trim().isEmpty()) return items;

        java.util.regex.Pattern tsPattern = java.util.regex.Pattern.compile("(?:\\[|\\()?\\b(\\d{1,2}:\\d{2}(?::\\d{2})?)\\b(?:\\]|\\))?[\\s*:-]*(.*)$");
        String[] lines = answer.split("\n");
        StringBuilder currentBlock = new StringBuilder();
        String currentTs = null;
        long currentTsMs = -1;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                if (currentBlock.length() > 0) {
                    items.add(new AiPointItem(currentTs, currentTsMs, cleanMarkdown(currentBlock.toString().trim())));
                    currentBlock.setLength(0);
                    currentTs = null;
                    currentTsMs = -1;
                }
                continue;
            }

            boolean isBullet = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") || line.matches("^[0-9]+[.)-]\\s*.*");
            java.util.regex.Matcher m = tsPattern.matcher(line);

            if (m.find() && (isBullet || m.start() < 6)) {
                if (currentBlock.length() > 0) {
                    items.add(new AiPointItem(currentTs, currentTsMs, cleanMarkdown(currentBlock.toString().trim())));
                    currentBlock.setLength(0);
                }
                currentTs = m.group(1);
                currentTsMs = parseTimestampToMs(currentTs);
                String rest = m.group(2);
                currentBlock.append(rest != null ? rest.trim() : "");
            } else if (isBullet) {
                if (currentBlock.length() > 0) {
                    items.add(new AiPointItem(currentTs, currentTsMs, cleanMarkdown(currentBlock.toString().trim())));
                    currentBlock.setLength(0);
                    currentTs = null;
                    currentTsMs = -1;
                }
                currentBlock.append(line.replaceFirst("^[-*•0-9.)]+\\s*", ""));
            } else {
                if (currentBlock.length() > 0) currentBlock.append(" ");
                currentBlock.append(line);
            }
        }

        if (currentBlock.length() > 0) {
            items.add(new AiPointItem(currentTs, currentTsMs, cleanMarkdown(currentBlock.toString().trim())));
        }

        if (items.isEmpty()) {
            items.add(new AiPointItem(null, -1, cleanMarkdown(answer.trim())));
        }
        return items;
    }

    public static long parseTimestampToMs(String ts) {
        if (ts == null) return -1;
        try {
            String[] parts = ts.split(":");
            if (parts.length == 2) {
                long m = Long.parseLong(parts[0].trim());
                long s = Long.parseLong(parts[1].trim());
                return (m * 60 + s) * 1000L;
            } else if (parts.length == 3) {
                long h = Long.parseLong(parts[0].trim());
                long m = Long.parseLong(parts[1].trim());
                long s = Long.parseLong(parts[2].trim());
                return (h * 3600 + m * 60 + s) * 1000L;
            }
        } catch (Exception ignored) {}
        return -1;
    }

    public static String cleanMarkdown(String text) {
        if (text == null) return "";
        return text.replace("**", "").replace("__", "").trim();
    }

    private String parseGeminiError(String errorJson, int code) {
        try {
            JSONObject obj = new JSONObject(errorJson);
            JSONObject err = obj.optJSONObject("error");
            if (err != null) {
                String msg = err.optString("message", "");
                if (code == 400 || code == 403) {
                    return "Error de clave API de Gemini (" + code + "): " + msg;
                }
                return "Gemini API (" + code + "): " + msg;
            }
        } catch (Exception ignored) {}
        return "Error (" + code + ") al contactar Gemini.";
    }

    private void postError(AiCallback callback, String errorMsg) {
        mainHandler.post(() -> callback.onError(errorMsg));
    }

    public void askAiVision(Context context, Bitmap screenshot, String prompt, String chatLang, VisionCallback callback) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        int provider = prefs.getInt(KEY_AI_PROVIDER, 0);

        executor.execute(() -> {
            try {
                if (provider == 0) {
                    callGeminiVision(prefs, screenshot, prompt, chatLang, callback);
                } else {
                    callOpenRouterVision(prefs, screenshot, prompt, chatLang, callback);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error executing AI vision request", e);
                mainHandler.post(() -> callback.onError("Error de visión: " + e.getMessage()));
            }
        });
    }

    private void callGeminiVision(SharedPreferences prefs, Bitmap screenshot, String prompt, String chatLang, VisionCallback callback) {
        String apiKey = prefs.getString(KEY_GEMINI_KEY, "").trim();
        if (apiKey.isEmpty()) {
            mainHandler.post(() -> callback.onError("⚠️ Clave de Gemini no configurada.\nConfigúrala en el menú o vía ADB."));
            return;
        }

        String model = prefs.getString(KEY_GEMINI_VISION_MODEL, DEFAULT_GEMINI_VISION_MODEL).trim();
        if (model.isEmpty()) model = DEFAULT_GEMINI_MODEL;

        try {
            String base64Data = bitmapToBase64Jpeg(screenshot);
            if (base64Data.isEmpty()) {
                mainHandler.post(() -> callback.onError("Error al codificar captura de pantalla."));
                return;
            }

            String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey;
            URL url = new URL(endpoint);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setConnectTimeout(25000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);

            JSONObject body = new JSONObject();

            JSONObject genConfig = new JSONObject();
            genConfig.put("temperature", 0.4);
            genConfig.put("maxOutputTokens", 4096);
            applyGeminiThinkingConfig(genConfig, model);
            body.put("generationConfig", genConfig);

            JSONObject systemInstruction = new JSONObject();
            JSONArray sysParts = new JSONArray();
            JSONObject sysPart = new JSONObject();
            sysPart.put("text", getSystemPrompt(chatLang));
            sysParts.put(sysPart);
            systemInstruction.put("parts", sysParts);
            body.put("systemInstruction", systemInstruction);

            JSONArray contents = new JSONArray();
            JSONObject turn = new JSONObject();
            turn.put("role", "user");
            JSONArray parts = new JSONArray();

            JSONObject textPart = new JSONObject();
            textPart.put("text", prompt);
            parts.put(textPart);

            JSONObject imgPart = new JSONObject();
            JSONObject inlineData = new JSONObject();
            inlineData.put("mimeType", "image/jpeg");
            inlineData.put("data", base64Data);
            imgPart.put("inlineData", inlineData);
            parts.put(imgPart);

            turn.put("parts", parts);
            contents.put(turn);
            body.put("contents", contents);

            byte[] jsonBytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(jsonBytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBytes);
                os.flush();
            }

            int responseCode = conn.getResponseCode();
            InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            br.close();

            if (responseCode != 200) {
                Log.e(TAG, "Gemini Vision error: " + responseCode + " - " + sb.toString());
                String errMessage = parseGeminiError(sb.toString(), responseCode);
                mainHandler.post(() -> callback.onError(errMessage));
                return;
            }

            JSONObject resJson = new JSONObject(sb.toString());
            JSONArray candidates = resJson.optJSONArray("candidates");
            if (candidates != null && candidates.length() > 0) {
                JSONObject first = candidates.getJSONObject(0);
                JSONObject contentObj = first.optJSONObject("content");
                if (contentObj != null) {
                    JSONArray partsArr = contentObj.optJSONArray("parts");
                    String fullText = extractGeminiPartsText(partsArr);
                    if (!fullText.isEmpty()) {
                        parseVisionResponse(fullText, callback);
                        return;
                    }
                }
            }

            mainHandler.post(() -> callback.onError("Gemini no devolvió respuesta para la imagen."));
        } catch (Exception e) {
            Log.e(TAG, "Exception in callGeminiVision", e);
            mainHandler.post(() -> callback.onError("Error al conectar con Gemini Visión: " + e.getMessage()));
        }
    }

    private void callOpenRouterVision(SharedPreferences prefs, Bitmap screenshot, String prompt, String chatLang, VisionCallback callback) {
        String apiKey = prefs.getString(KEY_OPENROUTER_KEY, "").trim();
        if (apiKey.isEmpty()) {
            mainHandler.post(() -> callback.onError("⚠️ Clave de OpenRouter no configurada.\nConfigúrala en el menú o vía ADB."));
            return;
        }

        String model = resolveOpenRouterModel(prefs,
                prefs.getString(KEY_OPENROUTER_VISION_MODEL, DEFAULT_OPENROUTER_VISION_MODEL).trim(), true);
        if (model.isEmpty()) model = DEFAULT_OPENROUTER_MODEL;
        boolean automatic = OPENROUTER_AUTO_FREE_BEST.equals(
                prefs.getString(KEY_OPENROUTER_VISION_MODEL, DEFAULT_OPENROUTER_VISION_MODEL).trim());
        callOpenRouterVisionAttempt(prefs, screenshot, prompt, chatLang, callback, model, automatic, new HashSet<>());
    }

    private void callOpenRouterVisionAttempt(SharedPreferences prefs, Bitmap screenshot, String prompt,
                                            String chatLang, VisionCallback callback, String model,
                                            boolean automatic, Set<String> attemptedModels) {
        attemptedModels.add(model);
        String apiKey = prefs.getString(KEY_OPENROUTER_KEY, "").trim();
        try {
            String base64Data = bitmapToBase64Jpeg(screenshot);
            if (base64Data.isEmpty()) {
                mainHandler.post(() -> callback.onError("Error al codificar captura de pantalla."));
                return;
            }

            URL url = new URL("https://openrouter.ai/api/v1/chat/completions");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            conn.setRequestProperty("HTTP-Referer", "https://github.com/ismael6499/omnitv");
            conn.setRequestProperty("X-Title", "OmniTV AI Vision");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(30000);
            conn.setDoOutput(true);

            JSONObject body = new JSONObject();
            body.put("model", model);

            JSONArray messages = new JSONArray();

            JSONObject sysMsg = new JSONObject();
            sysMsg.put("role", "system");
            sysMsg.put("content", getSystemPrompt(chatLang));
            messages.put(sysMsg);

            JSONObject userMsg = new JSONObject();
            userMsg.put("role", "user");
            JSONArray contentArr = new JSONArray();

            JSONObject textObj = new JSONObject();
            textObj.put("type", "text");
            textObj.put("text", prompt);
            contentArr.put(textObj);

            JSONObject imgObj = new JSONObject();
            imgObj.put("type", "image_url");
            JSONObject imgUrlObj = new JSONObject();
            imgUrlObj.put("url", "data:image/jpeg;base64," + base64Data);
            imgObj.put("image_url", imgUrlObj);
            contentArr.put(imgObj);

            userMsg.put("content", contentArr);
            messages.put(userMsg);
            body.put("messages", messages);

            byte[] jsonBytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(jsonBytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBytes);
                os.flush();
            }

            int responseCode = conn.getResponseCode();
            InputStream is = (responseCode >= 200 && responseCode < 300) ? conn.getInputStream() : conn.getErrorStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append("\n");
            }
            br.close();

            if (responseCode != 200) {
                if (automatic && shouldRetryOpenRouterWithNextFreeModel(responseCode, sb.toString())) {
                    if (isOpenRouterEndpointRejection(responseCode, sb.toString())) {
                        rememberRejectedOpenRouterModel(prefs, model);
                    } else {
                        rememberSessionFailedModel(model);
                    }
                    if (model.equals(prefs.getString(KEY_OPENROUTER_VISION_LAST_WORKING_MODEL, ""))) {
                        prefs.edit().remove(KEY_OPENROUTER_VISION_LAST_WORKING_MODEL).apply();
                    }
                    OpenRouterModel next = getNextFreeOpenRouterModel(prefs, true, attemptedModels);
                    if (next != null) {
                        String nextModel = next.id;
                        Log.w(TAG, "OpenRouter Vision rejected " + model + "; retrying with " + nextModel);
                        conn.disconnect();
                        callOpenRouterVisionAttempt(prefs, screenshot, prompt, chatLang, callback,
                                nextModel, automatic, attemptedModels);
                        return;
                    }
                    Log.w(TAG, "No untried compatible OpenRouter vision models remain after rejecting " + model);
                    mainHandler.post(() -> callback.onError("OpenRouter no pudo usar los modelos de imagen gratuitos disponibles. Elegí otro modelo o pulsa «Reintentar modelos rechazados» en la configuración."));
                    return;
                }
                Log.e(TAG, "OpenRouter Vision error: " + responseCode + " - " + sb.toString());
                mainHandler.post(() -> callback.onError("Error OpenRouter Visión (" + responseCode + "): " + sb.toString()));
                return;
            }

            JSONObject resJson = new JSONObject(sb.toString());
            JSONArray choices = resJson.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
                if (msg != null) {
                    if (automatic) {
                        prefs.edit().putString(KEY_OPENROUTER_VISION_LAST_WORKING_MODEL, model).apply();
                    }
                    String fullText = msg.optString("content", "");
                    parseVisionResponse(fullText, callback);
                    return;
                }
            }

            mainHandler.post(() -> callback.onError("OpenRouter no devolvió contenido para la imagen."));
        } catch (Exception e) {
            Log.e(TAG, "Exception in callOpenRouterVision", e);
            rememberSessionFailedModel(model);
            if (model.equals(prefs.getString(KEY_OPENROUTER_VISION_LAST_WORKING_MODEL, ""))) {
                prefs.edit().remove(KEY_OPENROUTER_VISION_LAST_WORKING_MODEL).apply();
            }
            OpenRouterModel next = automatic ? getNextFreeOpenRouterModel(prefs, true, attemptedModels) : null;
            if (next != null) {
                Log.w(TAG, "OpenRouter Vision request failed for " + model + "; retrying with " + next.id);
                callOpenRouterVisionAttempt(prefs, screenshot, prompt, chatLang, callback, next.id, automatic, attemptedModels);
                return;
            }
            mainHandler.post(() -> callback.onError("No se pudo completar la consulta de imagen con los modelos gratuitos disponibles de OpenRouter."));
        }
    }

    private void parseVisionResponse(String rawText, VisionCallback callback) {
        String answer = rawText != null ? rawText.trim() : "";
        List<String> questions = new ArrayList<>();
        List<LensBoxItem> lensBoxes = new ArrayList<>();
        List<String> objects = new ArrayList<>();

        // 1. Extract suggested questions if present
        if (answer.contains(DELIMITER_QUESTIONS)) {
            int idx = answer.indexOf(DELIMITER_QUESTIONS);
            String qBlock = answer.substring(idx + DELIMITER_QUESTIONS.length()).trim();
            answer = answer.substring(0, idx).trim();

            String[] lines = qBlock.split("\n");
            for (String l : lines) {
                String clean = l.trim().replaceAll("^[0-9]+[.)-]\\s*", "").trim();
                if (!clean.isEmpty()) {
                    questions.add(clean);
                }
            }
        }

        // 2. Extract Lens boxes if present
        if (answer.contains(DELIMITER_LENS_BOXES)) {
            int idx = answer.indexOf(DELIMITER_LENS_BOXES);
            String boxBlock = answer.substring(idx + DELIMITER_LENS_BOXES.length()).trim();
            answer = answer.substring(0, idx).trim();

            java.util.regex.Pattern p = java.util.regex.Pattern.compile("\\[(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\]");
            String[] lines = boxBlock.split("\n");
            for (String l : lines) {
                l = l.trim();
                if (l.isEmpty()) continue;
                java.util.regex.Matcher m = p.matcher(l);
                if (m.find()) {
                    try {
                        int ymin = Integer.parseInt(m.group(1));
                        int xmin = Integer.parseInt(m.group(2));
                        int ymax = Integer.parseInt(m.group(3));
                        int xmax = Integer.parseInt(m.group(4));

                        String orig = "";
                        String trans = "";
                        String loc = "";

                        String[] parts = l.split("\\|");
                        for (String part : parts) {
                            part = part.trim();
                            if (part.toLowerCase().startsWith("original:")) {
                                orig = part.substring(9).trim();
                            } else if (part.toLowerCase().startsWith("translated:")) {
                                trans = part.substring(11).trim();
                            } else if (part.toLowerCase().startsWith("location:")) {
                                loc = part.substring(9).trim();
                            }
                        }

                        if (!trans.isEmpty()) {
                            // Filter 1: Ignore if translation is identical to original (already in target language)
                            String normOrig = orig.toLowerCase().replaceAll("[^a-z0-9]", "");
                            String normTrans = trans.toLowerCase().replaceAll("[^a-z0-9]", "");
                            if (!normOrig.isEmpty() && normOrig.equals(normTrans)) {
                                continue;
                            }

                            // Filter 2: Ignore timestamps (e.g. 03:10, 23:05, 18:27) or pure numbers/stats
                            if (orig.matches("^\\d{1,2}:\\d{2}(:\\d{2})?$") || trans.matches("^\\d{1,2}:\\d{2}(:\\d{2})?$")) {
                                continue;
                            }
                            if (orig.matches("^[0-9\\s.,kKmMbBpP%+-]+$") || trans.matches("^[0-9\\s.,kKmMbBpP%+-]+$")) {
                                continue;
                            }

                            // Filter 3: Ignore Android system UI notifications (e.g. wireless debugging, battery)
                            String lowerOrig = orig.toLowerCase();
                            String lowerTrans = trans.toLowerCase();
                            if (lowerOrig.contains("wireless debugging") || lowerTrans.contains("wireless debugging")
                                    || lowerOrig.contains("press & hold") || lowerTrans.contains("press & hold")) {
                                continue;
                            }

                            lensBoxes.add(new LensBoxItem(ymin, xmin, ymax, xmax, orig, trans, loc));
                        }
                    } catch (Exception ignored) {}
                }
            }
        }

        // 3. Extract detected objects if present
        if (answer.contains(DELIMITER_OBJECTS)) {
            int idx = answer.indexOf(DELIMITER_OBJECTS);
            String objBlock = answer.substring(idx + DELIMITER_OBJECTS.length()).trim();
            answer = answer.substring(0, idx).trim();

            String[] lines = objBlock.split("\n");
            for (String l : lines) {
                String clean = l.trim().replaceAll("^[-*•0-9.)]+\\s*", "").trim();
                if (!clean.isEmpty()) {
                    objects.add(clean);
                }
            }
        }

        if (questions.isEmpty()) {
            questions.add("¿Qué más detalles puedes explicar de esta imagen?");
            questions.add("¿Cuál es el contexto o significado principal?");
            questions.add("¿Qué recomendaciones o conclusiones ofrece?");
        }

        List<LensBoxItem> cleanBoxes = deduplicateLensBoxes(lensBoxes);
        VisionResult result = new VisionResult(answer, objects, cleanBoxes, questions);
        mainHandler.post(() -> callback.onSuccess(result));
    }

    private static List<LensBoxItem> deduplicateLensBoxes(List<LensBoxItem> rawBoxes) {
        if (rawBoxes == null || rawBoxes.size() <= 1) return rawBoxes != null ? rawBoxes : new ArrayList<>();
        List<LensBoxItem> clean = new ArrayList<>();

        for (LensBoxItem candidate : rawBoxes) {
            String candOrig = candidate.originalText != null ? candidate.originalText.trim() : "";
            String candTrans = candidate.translatedText != null ? candidate.translatedText.trim() : "";
            if (candOrig.isEmpty() && candTrans.isEmpty()) continue;

            String candOrigNorm = candOrig.toLowerCase().replaceAll("[^a-z0-9]", "");
            String candTransNorm = candTrans.toLowerCase().replaceAll("[^a-z0-9]", "");

            int cY1 = (candidate.ymin + candidate.ymax) / 2;
            int cX1 = (candidate.xmin + candidate.xmax) / 2;

            boolean isDuplicate = false;

            for (int i = 0; i < clean.size(); i++) {
                LensBoxItem existing = clean.get(i);
                String existOrig = existing.originalText != null ? existing.originalText.trim() : "";
                String existTrans = existing.translatedText != null ? existing.translatedText.trim() : "";

                String existOrigNorm = existOrig.toLowerCase().replaceAll("[^a-z0-9]", "");
                String existTransNorm = existTrans.toLowerCase().replaceAll("[^a-z0-9]", "");

                int cY2 = (existing.ymin + existing.ymax) / 2;
                int cX2 = (existing.xmin + existing.xmax) / 2;

                int dy = Math.abs(cY1 - cY2);
                int dx = Math.abs(cX1 - cX2);

                boolean sameOrig = !candOrigNorm.isEmpty() && !existOrigNorm.isEmpty()
                        && (candOrigNorm.equals(existOrigNorm) || candOrigNorm.contains(existOrigNorm) || existOrigNorm.contains(candOrigNorm));
                boolean sameTrans = !candTransNorm.isEmpty() && !existTransNorm.isEmpty()
                        && (candTransNorm.equals(existTransNorm) || candTransNorm.contains(existTransNorm) || existTransNorm.contains(candTransNorm));

                int interYmin = Math.max(candidate.ymin, existing.ymin);
                int interXmin = Math.max(candidate.xmin, existing.xmin);
                int interYmax = Math.min(candidate.ymax, existing.ymax);
                int interXmax = Math.min(candidate.xmax, existing.xmax);

                boolean overlaps = (interYmin < interYmax) && (interXmin < interXmax);
                boolean spatiallyClose = (dy < 70 && dx < 140);

                if ((sameOrig || sameTrans) && (spatiallyClose || overlaps)) {
                    if (candTrans.length() > existTrans.length()) {
                        clean.set(i, candidate);
                    }
                    isDuplicate = true;
                    break;
                } else if (overlaps && dy < 45 && dx < 60) {
                    if (candTrans.length() > existTrans.length()) {
                        clean.set(i, candidate);
                    }
                    isDuplicate = true;
                    break;
                }
            }

            if (!isDuplicate) {
                clean.add(candidate);
            }
        }
        return clean;
    }

    private static String bitmapToBase64Jpeg(Bitmap bitmap) {
        if (bitmap == null) return "";
        try {
            int origW = bitmap.getWidth();
            int origH = bitmap.getHeight();
            int targetW = 1280;
            int targetH = 720;
            if (origW > 0 && origH > 0) {
                float ratio = Math.min((float) targetW / origW, (float) targetH / origH);
                if (ratio < 1.0f) {
                    targetW = Math.round(origW * ratio);
                    targetH = Math.round(origH * ratio);
                } else {
                    targetW = origW;
                    targetH = origH;
                }
            }
            Bitmap scaled = (targetW != origW || targetH != origH)
                    ? Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
                    : bitmap;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, baos);
            if (scaled != bitmap) {
                scaled.recycle();
            }
            byte[] bytes = baos.toByteArray();
            return Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.e(TAG, "Error encoding bitmap to Base64", e);
            return "";
        }
    }
}
