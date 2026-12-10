package com.nitsutech.omnitv;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Triggers or stops Google TV Streamer's BLE GATT Find My Remote sound directly in the background
 * without opening TV Settings or interrupting playback.
 */
public final class RemoteFinderHelper {
    private static final String TAG = "RemoteFinderHelper";

    private static final UUID SERVICE_UUID = UUID.fromString("18030001-5a21-4f05-bc7d-af01f617b664");
    private static final UUID CHARACTERISTIC_UUID = UUID.fromString("18030002-5a21-4f05-bc7d-af01f617b664");
    private static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private static final int ALERT_DURATION_VALUE = 300;
    private static final long CONNECT_TIMEOUT_MS = 10_000L;
    private static final long RING_TIMEOUT_MS = 31_000L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final List<BluetoothGatt> ACTIVE_GATTS = new ArrayList<>();
    private static final Map<BluetoothGatt, FmrGattCallback> CALLBACK_BY_GATT = new HashMap<>();
    private static Runnable pendingCleanupRunnable;
    private static volatile boolean discoveredServiceSupport;
    private static volatile boolean ringing;
    private static volatile long ringingUntilMs;

    public static final class TriggerResult {
        public final boolean ok;
        public final String error;
        public final int deviceCount;

        TriggerResult(boolean ok, String error, int deviceCount) {
            this.ok = ok;
            this.error = error;
            this.deviceCount = deviceCount;
        }
    }

    private RemoteFinderHelper() {
    }

    public static boolean isRinging() {
        if (!ringing) return false;
        if (SystemClock.elapsedRealtime() >= ringingUntilMs) {
            ringing = false;
            return false;
        }
        return true;
    }

    public static boolean hasBluetoothConnectPermission(Context context) {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean isStreamerDevice() {
        String device = Build.DEVICE != null ? Build.DEVICE : "";
        String model = Build.MODEL != null ? Build.MODEL.toLowerCase(Locale.US) : "";
        return "kirkwood".equalsIgnoreCase(device) || model.contains("streamer");
    }

    @SuppressLint("MissingPermission")
    public static boolean isSupported(Context context) {
        if (discoveredServiceSupport || isStreamerDevice()) {
            return true;
        }
        if (context == null || !hasBluetoothConnectPermission(context)) {
            return false;
        }
        try {
            BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
            if (bm == null) return false;
            List<BluetoothDevice> connected = bm.getConnectedDevices(BluetoothProfile.GATT);
            if (hasSpeakerRemoteName(connected)) return true;
            BluetoothAdapter adapter = bm.getAdapter();
            if (adapter != null) {
                Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                if (hasSpeakerRemoteName(bonded)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @SuppressLint("MissingPermission")
    private static boolean hasSpeakerRemoteName(Iterable<BluetoothDevice> devices) {
        if (devices == null) return false;
        for (BluetoothDevice d : devices) {
            if (!isCandidateType(d)) continue;
            String name = d.getName();
            if (name != null && name.toLowerCase(Locale.US).contains("google tv remote")) {
                return true;
            }
        }
        return false;
    }

    @SuppressLint("MissingPermission")
    private static boolean isCandidateType(BluetoothDevice device) {
        if (device == null) return false;
        int type = device.getType();
        if (type != BluetoothDevice.DEVICE_TYPE_LE && type != BluetoothDevice.DEVICE_TYPE_DUAL) {
            return false;
        }
        BluetoothClass btClass = device.getBluetoothClass();
        if (btClass == null) return false;
        int major = btClass.getMajorDeviceClass();
        return major == BluetoothClass.Device.Major.PERIPHERAL
                || major == BluetoothClass.Device.Major.UNCATEGORIZED;
    }

    @SuppressLint("MissingPermission")
    public static synchronized TriggerResult trigger(Context context, boolean activate) {
        if (context == null) {
            return new TriggerResult(false, "NO_CONTEXT", 0);
        }
        if (!hasBluetoothConnectPermission(context)) {
            return new TriggerResult(false, "BLUETOOTH_PERMISSION_MISSING", 0);
        }

        // Fast path: reuse an already-connected FMR GATT handle to stop or restart immediately.
        if (!ACTIVE_GATTS.isEmpty()) {
            int reused = 0;
            for (BluetoothGatt gatt : new ArrayList<>(ACTIVE_GATTS)) {
                FmrGattCallback cb = CALLBACK_BY_GATT.get(gatt);
                if (cb != null && cb.sendImmediate(gatt, activate)) {
                    reused++;
                }
            }
            if (reused > 0) {
                if (activate) {
                    ringing = true;
                    ringingUntilMs = SystemClock.elapsedRealtime() + RING_TIMEOUT_MS;
                    scheduleCleanup(RING_TIMEOUT_MS);
                } else {
                    ringing = false;
                    ringingUntilMs = 0L;
                    scheduleCleanup(CONNECT_TIMEOUT_MS);
                }
                return new TriggerResult(true, "", reused);
            }
        }

        BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        if (bm == null) {
            return new TriggerResult(false, "BLUETOOTH_UNAVAILABLE", 0);
        }

        List<BluetoothDevice> candidates = new ArrayList<>();
        try {
            for (BluetoothDevice d : bm.getConnectedDevices(BluetoothProfile.GATT)) {
                if (isCandidateType(d)) {
                    candidates.add(d);
                }
            }
            if (candidates.isEmpty() && bm.getAdapter() != null) {
                Set<BluetoothDevice> bonded = bm.getAdapter().getBondedDevices();
                if (bonded != null) {
                    for (BluetoothDevice d : bonded) {
                        if (!isCandidateType(d)) continue;
                        String name = d.getName();
                        if (name != null && name.toLowerCase(Locale.US).contains("google tv remote")) {
                            candidates.add(d);
                        }
                    }
                }
            }
        } catch (SecurityException sec) {
            return new TriggerResult(false, "BLUETOOTH_PERMISSION_MISSING", 0);
        } catch (Throwable t) {
            Log.e(TAG, "Failed collecting BLE remote candidates", t);
            return new TriggerResult(false, "BLUETOOTH_ERROR", 0);
        }

        if (candidates.isEmpty()) {
            ringing = false;
            return new TriggerResult(false, "NO_REMOTE_CONNECTED", 0);
        }

        closeAllActiveGatts();
        final Context appCtx = context.getApplicationContext();
        final long timeoutMs = activate ? RING_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
        if (activate) {
            ringing = true;
            ringingUntilMs = SystemClock.elapsedRealtime() + RING_TIMEOUT_MS;
        } else {
            ringing = false;
            ringingUntilMs = 0L;
        }
        scheduleCleanup(timeoutMs);

        int opened = 0;
        for (BluetoothDevice device : candidates) {
            try {
                FmrGattCallback cb = new FmrGattCallback(activate);
                BluetoothGatt gatt;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    gatt = device.connectGatt(appCtx, false, cb, BluetoothDevice.TRANSPORT_LE);
                } else {
                    gatt = device.connectGatt(appCtx, false, cb);
                }
                if (gatt != null) {
                    ACTIVE_GATTS.add(gatt);
                    CALLBACK_BY_GATT.put(gatt, cb);
                    opened++;
                }
            } catch (Throwable t) {
                Log.w(TAG, "connectGatt failed for " + device.getAddress(), t);
            }
        }

        if (opened == 0) {
            ringing = false;
            return new TriggerResult(false, "GATT_CONNECT_FAILED", 0);
        }
        return new TriggerResult(true, "", opened);
    }

    private static synchronized void scheduleCleanup(long delayMs) {
        if (pendingCleanupRunnable != null) {
            MAIN_HANDLER.removeCallbacks(pendingCleanupRunnable);
        }
        pendingCleanupRunnable = RemoteFinderHelper::closeAllActiveGatts;
        MAIN_HANDLER.postDelayed(pendingCleanupRunnable, delayMs);
    }

    @SuppressLint("MissingPermission")
    private static synchronized void closeSingleGatt(BluetoothGatt gatt) {
        if (gatt == null) return;
        ACTIVE_GATTS.remove(gatt);
        CALLBACK_BY_GATT.remove(gatt);
        if (ACTIVE_GATTS.isEmpty()) {
            ringing = false;
            ringingUntilMs = 0L;
        }
        try {
            gatt.disconnect();
        } catch (Throwable ignored) {
        }
        try {
            gatt.close();
        } catch (Throwable ignored) {
        }
    }

    @SuppressLint("MissingPermission")
    private static synchronized void closeAllActiveGatts() {
        if (pendingCleanupRunnable != null) {
            MAIN_HANDLER.removeCallbacks(pendingCleanupRunnable);
            pendingCleanupRunnable = null;
        }
        ringing = false;
        ringingUntilMs = 0L;
        for (BluetoothGatt gatt : new ArrayList<>(ACTIVE_GATTS)) {
            try {
                gatt.disconnect();
            } catch (Throwable ignored) {
            }
            try {
                gatt.close();
            } catch (Throwable ignored) {
            }
        }
        ACTIVE_GATTS.clear();
        CALLBACK_BY_GATT.clear();
    }

    private static final class FmrGattCallback extends BluetoothGattCallback {
        private volatile boolean activate;
        private BluetoothGattCharacteristic targetChar;
        private volatile boolean writeDispatched;

        FmrGattCallback(boolean activate) {
            this.activate = activate;
        }

        @SuppressLint("MissingPermission")
        synchronized boolean sendImmediate(BluetoothGatt gatt, boolean nextActivate) {
            if (targetChar == null) return false;
            this.activate = nextActivate;
            this.writeDispatched = false;
            return writeAlert(gatt, targetChar);
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                if (!gatt.discoverServices()) {
                    closeSingleGatt(gatt);
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                closeSingleGatt(gatt);
            }
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                closeSingleGatt(gatt);
                return;
            }
            BluetoothGattService svc = gatt.getService(SERVICE_UUID);
            if (svc == null) {
                closeSingleGatt(gatt);
                return;
            }
            BluetoothGattCharacteristic ch = svc.getCharacteristic(CHARACTERISTIC_UUID);
            if (ch == null) {
                closeSingleGatt(gatt);
                return;
            }
            discoveredServiceSupport = true;
            this.targetChar = ch;

            BluetoothGattDescriptor cccd = ch.getDescriptor(CCCD_UUID);
            if (cccd != null
                    && cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    && gatt.setCharacteristicNotification(ch, true)
                    && gatt.writeDescriptor(cccd)) {
                return;
            }
            if (!writeAlert(gatt, ch)) {
                closeSingleGatt(gatt);
            }
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS || targetChar == null) {
                closeSingleGatt(gatt);
                return;
            }
            if (!writeAlert(gatt, targetChar)) {
                closeSingleGatt(gatt);
            }
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS || !activate) {
                closeSingleGatt(gatt);
            }
        }

        @Override
        @SuppressLint("MissingPermission")
        public void onCharacteristicChanged(
                BluetoothGatt gatt,
                BluetoothGattCharacteristic characteristic,
                byte[] value) {
            handleNotification(gatt, value);
        }

        @SuppressWarnings("deprecation")
        @Override
        @SuppressLint("MissingPermission")
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            handleNotification(gatt, characteristic != null ? characteristic.getValue() : null);
        }

        private void handleNotification(BluetoothGatt gatt, byte[] value) {
            if (value == null || value.length < 3) {
                closeSingleGatt(gatt);
                return;
            }
            ByteBuffer buf = ByteBuffer.wrap(value).order(ByteOrder.BIG_ENDIAN);
            byte kind = buf.get();
            short remaining = buf.getShort();
            if (remaining == 0 && (kind == 1 || kind == 2)) {
                Log.d(TAG, "Remote Find My Remote stopped via button or timeout");
                closeSingleGatt(gatt);
            }
        }

        @SuppressLint("MissingPermission")
        private boolean writeAlert(BluetoothGatt gatt, BluetoothGattCharacteristic ch) {
            if (writeDispatched) return true;
            writeDispatched = true;
            byte[] payload = ByteBuffer.allocate(3)
                    .order(ByteOrder.BIG_ENDIAN)
                    .put((byte) 0)
                    .putChar((char) (activate ? ALERT_DURATION_VALUE : 0))
                    .array();
            ch.setValue(payload);
            boolean ok = gatt.writeCharacteristic(ch);
            Log.d(TAG, "writeCharacteristic activate=" + activate + " ok=" + ok);
            return ok;
        }
    }
}
