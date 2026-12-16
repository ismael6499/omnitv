package com.nitsutech.omnitv;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.service.notification.NotificationListenerService;
import android.util.Log;
import java.util.List;
import java.util.Locale;

public class MediaNotificationListener extends NotificationListenerService {
    private static final String TAG = "MediaNotifListener";
    public static MediaNotificationListener instance;
    public static volatile String activeTitle = "";
    public static volatile String activeMediaId = "";

    private MediaSessionManager mediaSessionManager;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChangedListener = 
        new MediaSessionManager.OnActiveSessionsChangedListener() {
            @Override
            public void onActiveSessionsChanged(List<MediaController> controllers) {
                Log.d(TAG, "onActiveSessionsChanged: count=" + (controllers != null ? controllers.size() : 0));
                attachControllers(controllers);
            }
        };

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        Log.d(TAG, "MediaNotificationListener connected successfully!");
        setupMediaSessionListener();
        try {
            com.nitsutech.omnitv.vot.VotManager vot =
                    com.nitsutech.omnitv.vot.VotManager.getInstance(this);
            if (vot.isEnabled()) {
                vot.ensurePlaybackMonitor();
                syncActiveMediaSessionToVot(vot);
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to restore VOT after media listener reconnect", e);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (instance == this) instance = null;
        if (mediaSessionManager != null) {
            try {
                mediaSessionManager.removeOnActiveSessionsChangedListener(sessionsChangedListener);
            } catch (Exception ignored) {}
        }
    }

    public void setupMediaSessionListener() {
        try {
            mediaSessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mediaSessionManager != null) {
                ComponentName cn = new ComponentName(this, MediaNotificationListener.class);
                mediaSessionManager.addOnActiveSessionsChangedListener(sessionsChangedListener, cn);
                List<MediaController> controllers = mediaSessionManager.getActiveSessions(cn);
                attachControllers(controllers);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error setting up MediaSessionManager listener", e);
        }
    }

    private void attachControllers(List<MediaController> controllers) {
        if (controllers == null) return;
        for (final MediaController controller : controllers) {
            if (controller == null) continue;
            final String pkg = controller.getPackageName();
            Log.d(TAG, "Active MediaController: pkg=" + pkg + ", tag=" + controller.getTag());

            // Check current metadata
            MediaMetadata curMeta = controller.getMetadata();
            if (curMeta != null) {
                String rawTitle = extractTitleFromMetadata(curMeta);
                String mediaId = extractMediaIdFromMetadata(curMeta);
                String cleanId = extractCleanVideoId(mediaId);
                String resolvedTitle = rawTitle;
                if (cleanId != null) {
                    String cachedTitle = com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.getCachedVideoTitle(cleanId);
                    if (cachedTitle != null && !cachedTitle.isEmpty()) {
                        resolvedTitle = cachedTitle;
                    } else if (com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.isGenericPlaceholderTitle(rawTitle)) {
                        resolveTitleInBackground(pkg, cleanId, curMeta);
                    }
                }
                if (resolvedTitle != null && !resolvedTitle.trim().isEmpty()) {
                    if (!resolvedTitle.trim().equals(activeTitle) && (mediaId == null || mediaId.trim().isEmpty())) {
                        activeMediaId = "";
                    }
                    activeTitle = resolvedTitle.trim();
                }
                String artist = extractArtistFromMetadata(curMeta);
                long duration = curMeta.getLong(MediaMetadata.METADATA_KEY_DURATION);
                if (mediaId != null && !mediaId.trim().isEmpty()) {
                    activeMediaId = mediaId.trim();
                }
                ButtonMappingService svc = ButtonMappingService.instance;
                if (svc != null) {
                    svc.onStreamingVideoChanged(pkg, activeTitle, artist, duration, activeMediaId);
                }
                try {
                    com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().onVideoChanged(activeTitle, activeMediaId);
                } catch (Exception ignored) {}
            }

            // Existing sessions do not necessarily emit a playback callback
            // after listener reconnection, so deliver their current state now.
            PlaybackState currentState = controller.getPlaybackState();
            ButtonMappingService currentService = ButtonMappingService.instance;
            if (currentState != null && currentService != null) {
                currentService.onStreamingPlaybackStateChanged(
                        pkg, currentState.getState(), currentState.getPosition());
            }
            
            controller.registerCallback(new MediaController.Callback() {
                @Override
                public void onMetadataChanged(MediaMetadata metadata) {
                    if (metadata != null) {
                        String rawTitle = extractTitleFromMetadata(metadata);
                        String mediaId = extractMediaIdFromMetadata(metadata);
                        String cleanId = extractCleanVideoId(mediaId);
                        String prevTitle = activeTitle;
                        String prevMediaId = activeMediaId;
                        String resolvedTitle = rawTitle;
                        if (cleanId != null) {
                            String cachedTitle = com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.getCachedVideoTitle(cleanId);
                            if (cachedTitle != null && !cachedTitle.isEmpty()) {
                                resolvedTitle = cachedTitle;
                            } else if (com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.isGenericPlaceholderTitle(rawTitle)) {
                                resolveTitleInBackground(pkg, cleanId, metadata);
                            }
                        }
                        if (resolvedTitle != null && !resolvedTitle.trim().isEmpty()) {
                            activeTitle = resolvedTitle.trim();
                        }
                        String artist = extractArtistFromMetadata(metadata);
                        long duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
                        if (mediaId != null && !mediaId.trim().isEmpty()) {
                            activeMediaId = mediaId.trim();
                        } else if (resolvedTitle != null && !resolvedTitle.trim().equals(prevTitle)) {
                            activeMediaId = "";
                        }
                        Log.d(TAG, "MediaController metadataChanged [" + pkg + "]: title='" + activeTitle + "', artist='" + artist + "', dur=" + duration + ", mediaId=" + activeMediaId);

                        ButtonMappingService svc = ButtonMappingService.instance;
                        if (svc != null) {
                            svc.onStreamingVideoChanged(pkg, activeTitle, artist, duration, activeMediaId);
                        }
                        try {
                            com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().onVideoChanged(activeTitle, activeMediaId);
                        } catch (Exception ignored) {}
                    }
                }

                @Override
                public void onPlaybackStateChanged(PlaybackState state) {
                    if (state != null) {
                        Log.d(TAG, "MediaController playbackStateChanged [" + pkg + "]: state=" + state.getState() + ", pos=" + state.getPosition());
                        if (state.getState() == PlaybackState.STATE_PLAYING) {
                            resetFrameStepState();
                        }
                        ButtonMappingService svc = ButtonMappingService.instance;
                        if (svc != null) {
                            svc.onStreamingPlaybackStateChanged(pkg, state.getState(), state.getPosition());
                        }
                    }
                }
            });
        }
    }

    private static long lastSteppedFrameIndex = -1;
    private static long lastStepTimestamp = 0;

    public static void resetFrameStepState() {
        lastSteppedFrameIndex = -1;
        lastStepTimestamp = 0;
    }

    public static boolean stepActiveMediaFrame(int direction, double frameDurationMs) {
        return stepActiveMediaFrameByCount(direction, frameDurationMs);
    }

    public static boolean stepActiveMediaFrameByCount(int frameDeltaCount, double frameDurationMs) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null) {
                            String pkg = mc.getPackageName();
                            if (pkg != null && (pkg.contains("smarttube") || pkg.contains("youtube"))) {
                                long curPos = mc.getPlaybackState().getPosition();
                                long now = android.os.SystemClock.elapsedRealtime();
                                long targetFrameIndex;

                                if (lastStepTimestamp > 0 && (now - lastStepTimestamp) < 1500 && lastSteppedFrameIndex >= 0) {
                                    long expectedPos = Math.round(lastSteppedFrameIndex * frameDurationMs);
                                    if (Math.abs(curPos - expectedPos) > (frameDurationMs * 6)) {
                                        long baseFrame = Math.round(curPos / frameDurationMs);
                                        targetFrameIndex = baseFrame + frameDeltaCount;
                                    } else {
                                        targetFrameIndex = lastSteppedFrameIndex + frameDeltaCount;
                                    }
                                } else {
                                    long baseFrame = Math.round(curPos / frameDurationMs);
                                    targetFrameIndex = baseFrame + frameDeltaCount;
                                }

                                if (targetFrameIndex < 0) targetFrameIndex = 0;
                                lastSteppedFrameIndex = targetFrameIndex;
                                lastStepTimestamp = now;

                                long newPos = Math.round(targetFrameIndex * frameDurationMs + (frameDurationMs / 2.0));
                                Log.d(TAG, "Stepping " + frameDeltaCount + " frames in " + pkg + " [targetFrame=" + targetFrameIndex + ", dur=" + frameDurationMs + "ms] from " + curPos + " to " + newPos);
                                mc.getTransportControls().seekTo(newPos);
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error stepping active media frame by count: " + frameDeltaCount, e);
        }
        return false;
    }

    public static void pauseAllActiveMedia(Context context) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null && mc.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) {
                            Log.d(TAG, "Pausing media via MediaController: " + mc.getPackageName());
                            mc.getTransportControls().pause();
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error pausing media via MediaController", e);
        }
    }

    public static boolean isMediaPlaying() {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null) {
                            if (mc.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) {
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static boolean togglePlayPause(Context context) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null && mc.getTransportControls() != null) {
                            int state = mc.getPlaybackState().getState();
                            if (state == PlaybackState.STATE_PLAYING) {
                                Log.d(TAG, "Toggling play/pause: pausing " + mc.getPackageName());
                                mc.getTransportControls().pause();
                                return false;
                            } else {
                                Log.d(TAG, "Toggling play/pause: playing " + mc.getPackageName());
                                mc.getTransportControls().play();
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error toggling media via MediaController", e);
        }
        try {
            if (context != null) {
                android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    long now = android.os.SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                    return true;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Fallback play/pause failed", e);
        }
        return false;
    }

    public static boolean toggleSubtitles(Context context) {
        boolean handled = false;
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc != null) {
                            if (mc.getPlaybackState() != null) {
                                List<PlaybackState.CustomAction> customActions = mc.getPlaybackState().getCustomActions();
                                if (customActions != null) {
                                    for (PlaybackState.CustomAction ca : customActions) {
                                        if (ca != null && ca.getAction() != null) {
                                            String a = ca.getAction().toLowerCase(Locale.US);
                                            CharSequence name = ca.getName();
                                            String n = (name != null) ? name.toString().toLowerCase(Locale.US) : "";
                                            if (a.contains("subtitle") || a.contains("caption") ||
                                                n.contains("subtitle") || n.contains("subtítulo") || n.contains("subtitulos") || n.contains("caption")) {
                                                Log.d(TAG, "Triggering MediaController CustomAction for subtitles: " + ca.getAction());
                                                mc.getTransportControls().sendCustomAction(ca, null);
                                                handled = true;
                                            }
                                        }
                                    }
                                }
                            }
                            long now = android.os.SystemClock.uptimeMillis();
                            mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_CAPTIONS, 0));
                            mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_CAPTIONS, 0));
                            handled = true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error toggling subtitles via MediaController", e);
        }

        try {
            if (context != null) {
                android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    long now = android.os.SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_CAPTIONS, 0));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_CAPTIONS, 0));
                    handled = true;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error toggling subtitles via AudioManager", e);
        }
        return handled;
    }

    public static boolean skipToPrevious(Context context) {
        boolean handled = false;
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getTransportControls() != null) {
                            Log.d(TAG, "Calling skipToPrevious on " + mc.getPackageName());
                            mc.getTransportControls().skipToPrevious();
                            long now = android.os.SystemClock.uptimeMillis();
                            mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0));
                            mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0));
                            handled = true;
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in skipToPrevious via MediaController", e);
        }

        try {
            if (!handled && context != null) {
                android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    long now = android.os.SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0));
                    handled = true;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in skipToPrevious via AudioManager", e);
        }
        return handled;
    }

    public static boolean skipToNext(Context context) {
        boolean handled = false;
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getTransportControls() != null) {
                            Log.d(TAG, "Calling skipToNext on " + mc.getPackageName());
                            mc.getTransportControls().skipToNext();
                            long now = android.os.SystemClock.uptimeMillis();
                            mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_NEXT, 0));
                            mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_NEXT, 0));
                            handled = true;
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in skipToNext via MediaController", e);
        }

        try {
            if (!handled && context != null) {
                android.media.AudioManager am = (android.media.AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    long now = android.os.SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_NEXT, 0));
                    am.dispatchMediaKeyEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_NEXT, 0));
                    handled = true;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in skipToNext via AudioManager", e);
        }
        return handled;
    }

    public static float togglePlaybackSpeed(Context context) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc == null) continue;
                        PlaybackState ps = mc.getPlaybackState();
                        if (ps != null) {
                            List<PlaybackState.CustomAction> customActions = ps.getCustomActions();
                            if (customActions != null) {
                                for (PlaybackState.CustomAction ca : customActions) {
                                    if (ca != null && ca.getAction() != null) {
                                        String a = ca.getAction().toLowerCase(Locale.US);
                                        if (a.contains("speed") || a.contains("rate") || a.contains("velocidad")) {
                                            Log.d(TAG, "Triggering MediaController CustomAction for speed: " + ca.getAction());
                                            mc.getTransportControls().sendCustomAction(ca, null);
                                            return ps.getPlaybackSpeed();
                                        }
                                    }
                                }
                            }
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                float curSpeed = ps.getPlaybackSpeed();
                                if (curSpeed <= 0f) curSpeed = 1.0f;
                                SharedPreferences prefs = context != null ? context.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE) : null;
                                float customSpeed = prefs != null ? prefs.getFloat("custom_playback_speed", 1.5f) : 1.5f;
                                if (customSpeed <= 1.0f) customSpeed = 1.5f;
                                float targetSpeed = (curSpeed > 1.05f) ? 1.0f : customSpeed;
                                Log.d(TAG, "Setting playback speed on " + mc.getPackageName() + " from " + curSpeed + " to " + targetSpeed);
                                mc.getTransportControls().setPlaybackSpeed(targetSpeed);
                                long now = android.os.SystemClock.uptimeMillis();
                                mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0));
                                mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP,   android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0));
                                return targetSpeed;
                            }
                        }
                        long now = android.os.SystemClock.uptimeMillis();
                        mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0));
                        mc.dispatchMediaButtonEvent(new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_UP,   android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0));
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error toggling playback speed via MediaController", e);
        }
        return -1f;
    }

    public static boolean setPlaybackSpeed(float speed) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc == null) continue;
                        String pkg = mc.getPackageName();
                        if (pkg != null && (pkg.contains("smarttube") || pkg.contains("youtube") || pkg.contains("netflix") || pkg.contains("disney"))) {
                            Log.d(TAG, "Explicitly setting playback speed on " + pkg + " to " + speed);
                            mc.getTransportControls().setPlaybackSpeed(speed);
                            return true;
                        }
                    }
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getTransportControls() != null) {
                            mc.getTransportControls().setPlaybackSpeed(speed);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error setting playback speed to " + speed, e);
        }
        return false;
    }

    public static float getCurrentPlaybackSpeed() {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null) {
                            float s = mc.getPlaybackState().getPlaybackSpeed();
                            if (s > 0f) return s;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return 1.0f;
    }

    public static long getActiveMediaPosition() {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null && !controllers.isEmpty()) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null) {
                            return mc.getPlaybackState().getPosition();
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return -1;
    }

    public static boolean seekActiveMediaBy(long deltaMs) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null) {
                            String pkg = mc.getPackageName();
                            if (pkg != null && (pkg.contains("smarttube") || pkg.contains("youtube"))) {
                                long curPos = mc.getPlaybackState().getPosition();
                                long newPos = Math.max(0, curPos + deltaMs);
                                Log.d(TAG, "Seeking " + pkg + " from " + curPos + " to " + newPos + " (delta: " + deltaMs + "ms)");
                                mc.getTransportControls().seekTo(newPos);
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error seeking active media via MediaController", e);
        }
        return false;
    }

    public static boolean seekToPosition(long positionMs) {
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getPlaybackState() != null) {
                            String pkg = mc.getPackageName();
                            if (pkg != null && (pkg.contains("smarttube") || pkg.contains("youtube") || pkg.contains("netflix") || pkg.contains("disney"))) {
                                Log.d(TAG, "Seeking " + pkg + " to absolute position: " + positionMs + "ms");
                                mc.getTransportControls().seekTo(positionMs);
                                return true;
                            }
                        }
                    }
                    for (MediaController mc : controllers) {
                        if (mc != null && mc.getTransportControls() != null) {
                            mc.getTransportControls().seekTo(positionMs);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error seeking to position " + positionMs, e);
        }
        return false;
    }

    public static String extractCleanVideoId(String input) {
        if (input == null || input.trim().isEmpty()) return null;
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("([a-zA-Z0-9_-]{11})");
        java.util.regex.Matcher m = p.matcher(input.trim());
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private static void resolveTitleInBackground(final String pkg, final String cleanVideoId, final MediaMetadata meta) {
        if (cleanVideoId == null || cleanVideoId.isEmpty()) return;
        final String artist = extractArtistFromMetadata(meta);
        final long duration = meta != null ? meta.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0;
        new Thread(() -> {
            String realTitle = com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.resolveVideoTitleById(cleanVideoId);
            if (realTitle != null && !realTitle.isEmpty()) {
                if (cleanVideoId.equalsIgnoreCase(extractCleanVideoId(activeMediaId))) {
                    activeTitle = realTitle;
                }
                ButtonMappingService svc = ButtonMappingService.instance;
                if (svc != null) {
                    svc.onStreamingVideoChanged(pkg, realTitle, artist, duration, cleanVideoId);
                }
                try {
                    com.nitsutech.omnitv.ai.AiSummaryOverlay.getInstance().onVideoTitleResolved(cleanVideoId, realTitle);
                } catch (Exception ignored) {}
            }
        }).start();
    }

    public static String extractTitleFromMetadata(MediaMetadata meta) {
        if (meta == null) return null;
        String fallback = null;
        String[] keys = {
                MediaMetadata.METADATA_KEY_DISPLAY_TITLE,
                MediaMetadata.METADATA_KEY_TITLE,
                MediaMetadata.METADATA_KEY_ALBUM
        };
        for (String key : keys) {
            String val = meta.getString(key);
            if (val != null && !val.trim().isEmpty()) {
                String trimmed = val.trim();
                if (!com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.isGenericPlaceholderTitle(trimmed)) {
                    return trimmed;
                }
                if (fallback == null) fallback = trimmed;
            }
        }
        if (meta.getDescription() != null) {
            CharSequence cs = meta.getDescription().getTitle();
            if (cs != null && !cs.toString().trim().isEmpty()) {
                String trimmed = cs.toString().trim();
                if (!com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.isGenericPlaceholderTitle(trimmed)) {
                    return trimmed;
                }
                if (fallback == null) fallback = trimmed;
            }
            cs = meta.getDescription().getDescription();
            if (cs != null && !cs.toString().trim().isEmpty()) {
                String s = cs.toString().trim();
                int commaIdx = s.indexOf(",");
                if (commaIdx > 2) {
                    s = s.substring(0, commaIdx).trim();
                }
                if (!com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.isGenericPlaceholderTitle(s)) {
                    return s;
                }
                if (fallback == null) fallback = s;
            }
        }
        return fallback;
    }

    public static String extractArtistFromMetadata(MediaMetadata meta) {
        if (meta == null) return null;
        String a = meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a != null && !a.trim().isEmpty()) return a.trim();
        a = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        if (a != null && !a.trim().isEmpty()) return a.trim();
        if (meta.getDescription() != null && meta.getDescription().getSubtitle() != null) {
            return meta.getDescription().getSubtitle().toString().trim();
        }
        return null;
    }

    public static String extractMediaIdFromMetadata(MediaMetadata meta) {
        if (meta == null) return null;
        String id = meta.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        if (id != null && !id.trim().isEmpty()) return id.trim();
        if (meta.getDescription() != null && meta.getDescription().getMediaId() != null) {
            return meta.getDescription().getMediaId().trim();
        }
        return null;
    }

    public static class LiveVideoInfo {
        public String title = "";
        public String mediaId = "";
        public String artist = "";
        public String pkg = "";
    }

    public static LiveVideoInfo getLiveVideoInfo(Context context) {
        LiveVideoInfo info = new LiveVideoInfo();
        info.title = activeTitle != null ? activeTitle : "";
        info.mediaId = activeMediaId != null ? activeMediaId : "";
        try {
            if (instance != null && instance.mediaSessionManager != null) {
                ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
                List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        if (mc == null) continue;
                        String pkg = mc.getPackageName();
                        PlaybackState ps = mc.getPlaybackState();
                        boolean isPlaying = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                        MediaMetadata mm = mc.getMetadata();
                        if (mm != null) {
                            String t = extractTitleFromMetadata(mm);
                            String id = extractMediaIdFromMetadata(mm);
                            String a = extractArtistFromMetadata(mm);
                            if (t != null && !t.isEmpty()) {
                                String cleanId = extractCleanVideoId(id);
                                if (cleanId != null) {
                                    String cachedTitle = com.nitsutech.omnitv.vot.YouTubeCaptionFetcher.getCachedVideoTitle(cleanId);
                                    if (cachedTitle != null && !cachedTitle.isEmpty()) {
                                        t = cachedTitle;
                                    }
                                }
                                info.title = t;
                                info.mediaId = id != null ? id : "";
                                info.artist = a != null ? a : "";
                                info.pkg = pkg != null ? pkg : "";
                                activeTitle = t;
                                activeMediaId = (id != null && !id.isEmpty()) ? id : "";
                                if (isPlaying) break; // Priority on playing session
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error fetching live video info", e);
        }
        return info;
    }

    /** Resyncs VOT with the active YouTube/SmartTube session when VOT is enabled after playback began. */
    public static void syncActiveMediaSessionToVot(com.nitsutech.omnitv.vot.VotManager manager) {
        if (manager == null || instance == null || instance.mediaSessionManager == null) return;
        try {
            ComponentName cn = new ComponentName(instance, MediaNotificationListener.class);
            List<MediaController> controllers = instance.mediaSessionManager.getActiveSessions(cn);
            if (controllers == null) return;
            MediaController selected = null;
            for (MediaController controller : controllers) {
                if (controller == null) continue;
                String pkg = controller.getPackageName();
                if (pkg == null || (!pkg.contains("smarttube") && !pkg.contains("youtube"))) continue;
                if (selected == null) selected = controller;
                PlaybackState state = controller.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                    selected = controller;
                    break;
                }
            }
            if (selected == null) return;
            String pkg = selected.getPackageName();
            MediaMetadata metadata = selected.getMetadata();
            PlaybackState state = selected.getPlaybackState();
            if (metadata != null) {
                String title = extractTitleFromMetadata(metadata);
                if (title != null && !title.trim().isEmpty()) {
                    String artist = extractArtistFromMetadata(metadata);
                    String mediaId = extractMediaIdFromMetadata(metadata);
                    long duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    activeTitle = title.trim();
                    if (mediaId != null) activeMediaId = mediaId;
                    Log.d(TAG, "Resyncing VOT with active session: pkg=" + pkg + ", title='" + title + "', mediaId=" + mediaId);
                    manager.onVideoChanged(pkg, title, artist, duration, mediaId);
                }
            }
            if (state != null) {
                manager.onPlaybackStateChanged(pkg, state.getState(), state.getPosition());
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to sync active media session to VOT", e);
        }
    }
}
