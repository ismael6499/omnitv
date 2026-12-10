package com.nitsutech.omnitv;

import android.content.Context;
import android.content.Intent;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP/1.1 LAN server for OmniTV remote control and configuration.
 * Protected by X-OmniTV-Token (or Authorization: Bearer) header and advertised via _omnitv._tcp. mDNS.
 */
public final class OmniHttpServer {
    private static final String TAG = "OmniHttpServer";
    public static final String MDNS_SERVICE_TYPE = "_omnitv._tcp.";

    private final Context context;
    private final int port;
    private final ExecutorService workers = Executors.newCachedThreadPool();

    private volatile boolean running;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private NsdManager nsdManager;
    private NsdManager.RegistrationListener registrationListener;

    public OmniHttpServer(Context context, int port) {
        this.context = context.getApplicationContext();
        this.port = RemoteApiManager.clampPort(port);
    }

    public int getPort() {
        return port;
    }

    public boolean isRunning() {
        return running;
    }

    public void start() {
        if (running) return;
        RemoteApiManager.ensureToken(context);
        running = true;
        acceptThread = new Thread(this::acceptLoop, "omnitv-http");
        acceptThread.setDaemon(true);
        acceptThread.start();
        registerMdns();
    }

    public void stop() {
        running = false;
        unregisterMdns();
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
            serverSocket = null;
        }
        workers.shutdownNow();
    }

    private void registerMdns() {
        try {
            nsdManager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
            if (nsdManager == null) return;
            NsdServiceInfo info = new NsdServiceInfo();
            String safeModel = (Build.MODEL != null ? Build.MODEL : "AndroidTV").replaceAll("[^A-Za-z0-9_-]", "");
            if (safeModel.isEmpty()) safeModel = "AndroidTV";
            info.setServiceName("OmniTV-" + safeModel);
            info.setServiceType(MDNS_SERVICE_TYPE);
            info.setPort(port);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                info.setAttribute("ver", "1.1.0");
                info.setAttribute("model", Build.MODEL != null ? Build.MODEL : "AndroidTV");
            }
            registrationListener = new NsdManager.RegistrationListener() {
                @Override
                public void onServiceRegistered(NsdServiceInfo serviceInfo) {
                    Log.d(TAG, "mDNS registered: " + serviceInfo.getServiceName() + " on port " + port);
                }

                @Override
                public void onRegistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                    Log.w(TAG, "mDNS registration failed: " + errorCode);
                }

                @Override
                public void onServiceUnregistered(NsdServiceInfo serviceInfo) {
                }

                @Override
                public void onUnregistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                }
            };
            nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener);
        } catch (Exception e) {
            Log.w(TAG, "Failed to register _omnitv._tcp. mDNS", e);
        }
    }

    private void unregisterMdns() {
        if (nsdManager != null && registrationListener != null) {
            try {
                nsdManager.unregisterService(registrationListener);
            } catch (Exception ignored) {
            }
        }
        registrationListener = null;
    }

    private void acceptLoop() {
        try {
            serverSocket = new ServerSocket(port);
            Log.d(TAG, "OmniHttpServer listening on port " + port);
            while (running) {
                Socket client = serverSocket.accept();
                workers.execute(() -> handleClient(client));
            }
        } catch (IOException e) {
            if (running) {
                Log.e(TAG, "Server accept loop error on port " + port, e);
            }
        }
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(8000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;

            String method = parts[0].toUpperCase(Locale.ROOT);
            String rawTarget = parts[1];
            int contentLength = 0;
            Map<String, String> headers = new HashMap<>();
            String headerLine;
            while ((headerLine = readLine(in)) != null && !headerLine.isEmpty()) {
                int colon = headerLine.indexOf(':');
                if (colon > 0) {
                    String name = headerLine.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                    String val = headerLine.substring(colon + 1).trim();
                    headers.put(name, val);
                    if ("content-length".equals(name)) {
                        try {
                            contentLength = Integer.parseInt(val);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }

            String body = "";
            if (contentLength > 0 && contentLength <= 256 * 1024) {
                byte[] buf = new byte[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = in.read(buf, read, contentLength - read);
                    if (n < 0) break;
                    read += n;
                }
                body = new String(buf, 0, read, StandardCharsets.UTF_8);
            }

            String path = rawTarget;
            int qIdx = rawTarget.indexOf('?');
            if (qIdx >= 0) {
                path = rawTarget.substring(0, qIdx);
            }

            route(method, path, headers, body, out);
        } catch (Exception ignored) {
        }
    }

    private void route(
            String method,
            String path,
            Map<String, String> headers,
            String body,
            OutputStream out) throws IOException {
        if ("GET".equals(method) && "/api/ping".equals(path)) {
            JSONObject ping = new JSONObject();
            try {
                ping.put("ok", true);
                ping.put("service", "omnitv");
                ping.put("version", "1.2.5");
                ping.put("model", Build.MODEL != null ? Build.MODEL : "Android TV");
                ping.put("port", port);
                ping.put("authRequired", true);
            } catch (Exception ignored) {
            }
            writeJson(out, 200, ping.toString());
            return;
        }

        String token = extractToken(headers);
        if (!RemoteApiManager.verifyToken(context, token)) {
            writeJson(out, 401, errorJson("UNAUTHORIZED"));
            return;
        }

        ButtonMappingService service = ButtonMappingService.instance;
        if (service == null) {
            writeJson(out, 503, errorJson("SERVICE_UNAVAILABLE"));
            return;
        }

        if ("GET".equals(method) && "/api/state".equals(path)) {
            writeJson(out, 200, service.buildRemoteStateJson().toString());
        } else if ("GET".equals(method) && "/api/config".equals(path)) {
            writeJson(out, 200, service.buildRemoteConfigJson().toString());
        } else if ("POST".equals(method) && "/api/config".equals(path)) {
            JSONObject req = parseJsonObj(body);
            JSONObject res = service.applyRemoteConfigJson(req);
            writeJson(out, 200, res.toString());
        } else if ("POST".equals(method) && "/api/brightness".equals(path)) {
            JSONObject req = parseJsonObj(body);
            int pct = req.has("pct") ? req.optInt("pct", -1) : -1;
            Boolean enabled = req.has("enabled") ? req.optBoolean("enabled") : null;
            Integer mode = req.has("mode") ? req.optInt("mode") : null;
            boolean showHud = req.optBoolean("showHud", false);
            JSONObject res = service.applyUnifiedBrightnessRemote(pct, enabled, mode, showHud);
            writeJson(out, 200, res.toString());
        } else if ("POST".equals(method) && "/api/blue-light".equals(path)) {
            JSONObject req = parseJsonObj(body);
            int pct = req.has("pct") ? req.optInt("pct", -1) : -1;
            Boolean enabled = req.has("enabled") ? req.optBoolean("enabled") : null;
            JSONObject res = service.applyBlueLightRemote(pct, enabled);
            writeJson(out, 200, res.toString());
        } else if ("POST".equals(method) && "/api/sleep-timer".equals(path)) {
            JSONObject req = parseJsonObj(body);
            int minutes = Math.max(0, Math.min(360, req.optInt("minutes", 0)));
            Intent i = new Intent(context, SleepTimerService.class);
            if (minutes > 0) {
                i.setAction("ACTION_START_TIMER");
                i.putExtra("minutes", minutes);
            } else {
                i.setAction("ACTION_CANCEL_TIMER");
            }
            context.startService(i);
            JSONObject res = service.buildRemoteStateJson();
            try {
                res.put("ok", true);
                res.put("sleepTimerMinutesSet", minutes);
                if (minutes > 0) {
                    res.put("sleepTimerRemainingSec", minutes * 60);
                } else {
                    res.put("sleepTimerRemainingSec", 0);
                }
            } catch (Exception ignored) {
            }
            writeJson(out, 200, res.toString());
        } else if ("POST".equals(method) && "/api/action".equals(path)) {
            JSONObject req = parseJsonObj(body);
            String action = req.optString("action", "").trim();
            if (action.isEmpty()) {
                writeJson(out, 400, errorJson("MISSING_ACTION"));
                return;
            }
            JSONObject res = service.executeRemoteAction(action, req);
            boolean ok = res.optBoolean("ok", false);
            writeJson(out, ok ? 200 : 400, res.toString());
        } else {
            writeJson(out, 404, errorJson("NOT_FOUND"));
        }
    }

    private static String extractToken(Map<String, String> headers) {
        String direct = headers.get("x-omnitv-token");
        if (direct != null && !direct.trim().isEmpty()) {
            return direct.trim();
        }
        String auth = headers.get("authorization");
        if (auth != null) {
            String trimmed = auth.trim();
            if (trimmed.length() > 7 && trimmed.substring(0, 7).equalsIgnoreCase("Bearer ")) {
                return trimmed.substring(7).trim();
            }
        }
        return "";
    }

    private static JSONObject parseJsonObj(String body) {
        try {
            if (body != null && !body.trim().isEmpty()) {
                return new JSONObject(body);
            }
        } catch (Exception ignored) {
        }
        return new JSONObject();
    }

    private static String errorJson(String code) {
        JSONObject obj = new JSONObject();
        try {
            obj.put("ok", false);
            obj.put("error", code);
        } catch (Exception ignored) {
        }
        return obj.toString();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int prev = -1;
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (prev == '\r') baos.write('\r');
            if (b != '\r') baos.write(b);
            prev = b;
        }
        if (b == -1 && baos.size() == 0) return null;
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeJson(OutputStream out, int code, String json) throws IOException {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        String header = "HTTP/1.1 " + code + " " + statusText(code) + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));
        out.write(data);
        out.flush();
    }

    private static String statusText(int code) {
        switch (code) {
            case 200: return "OK";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 503: return "Service Unavailable";
            default: return "Error";
        }
    }
}
