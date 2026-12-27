package com.microute.android.cli;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.AttributionSource;
import android.media.AudioDeviceInfo;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Minimal standalone Java CLI executed under shell UID via Shizuku's newProcess + app_process.
 * Intentionally avoids AndroidX, Compose, and Kotlin stdlib dependencies so app_process loads
 * fast and runs without LoadedApk.makeApplication() (which crashes in Shizuku 13.6.0 on Android 16).
 *
 * Commands:
 *   list <p1,p2,...>
 *   list-bt-hfp
 *   apply <deviceType> <address> <p1,p2,...>
 *   apply-bt-split <addressOrSuffix> <p1,p2,...> [pinOutType] [pinOutAddr]
 *   reset <p1,p2,...> [stopBtSplit]
 */
public final class MicRouteCli {
    public static final int AUDIO_SYSTEM_SUCCESS = 0;
    public static final int ERR_DEVICE_NOT_FOUND = -102;
    public static final int ERR_PERMISSION_DENIED = -103;
    public static final int ERR_UNSUPPORTED = -104;
    public static final int ERR_UNEXPECTED = -105;
    public static final int ERR_INVALID_ARGS = -106;

    private static final int AUDIO_SYSTEM_NAME_NOT_FOUND = -2;
    private static final int GET_DEVICES_INPUTS = 1;
    private static final int GET_DEVICES_OUTPUTS = 2;
    private static final int ROLE_INPUT = 1;
    private static final int TYPE_BLUETOOTH_SCO = 7;
    private static final int TYPE_BLE_HEADSET = 26;
    private static final int PROFILE_HEADSET = 1;
    private static final int STRATEGY_PHONE = 0;
    private static final int STRATEGY_MEDIA = 5;
    private static final int HFP_AUDIO_CONNECTED = 12;
    private static final int SHELL_UID = 2000;
    private static final String NONE_TOKEN = "NONE";

    private MicRouteCli() {}

    public static void main(String[] args) {
        int exitCode;
        try {
            exitCode = run(args);
        } catch (Throwable t) {
            exitCode = printThrowable(t);
        }
        System.out.flush();
        System.err.flush();
        System.exit(exitCode == AUDIO_SYSTEM_SUCCESS ? 0 : 1);
    }

    private static int run(String[] args) throws Exception {
        if (args.length < 1) {
            printError(ERR_INVALID_ARGS, "Missing command");
            return ERR_INVALID_ARGS;
        }
        String cmd = args[0];
        if ("list-bt-hfp".equals(cmd)) {
            return listBtHfp();
        }
        if (args.length < 2) {
            printError(ERR_INVALID_ARGS, "Missing presets argument");
            return ERR_INVALID_ARGS;
        }
        if ("list".equals(cmd)) {
            int[] presets = parsePresets(args[1]);
            Object audioService = getAudioService();
            printCode(AUDIO_SYSTEM_SUCCESS);
            printPresets(audioService, presets);
            return AUDIO_SYSTEM_SUCCESS;
        } else if ("apply".equals(cmd)) {
            if (args.length < 4) {
                printError(ERR_INVALID_ARGS, "Usage: apply <deviceType> <address> <p1,p2,...>");
                return ERR_INVALID_ARGS;
            }
            int deviceType = Integer.parseInt(args[1]);
            String address = args[2];
            int[] presets = parsePresets(args[3]);
            return apply(deviceType, address, presets);
        } else if ("apply-bt-split".equals(cmd)) {
            if (args.length < 3) {
                printError(ERR_INVALID_ARGS, "Usage: apply-bt-split <addr> <p1,p2,...> [pinOutType] [pinOutAddr]");
                return ERR_INVALID_ARGS;
            }
            String btAddr = args[1];
            int[] presets = parsePresets(args[2]);
            int pinOutType = args.length >= 4 ? Integer.parseInt(args[3]) : -1;
            String pinOutAddr = args.length >= 5 ? args[4] : "";
            return applyBtSplit(btAddr, presets, pinOutType, pinOutAddr);
        } else if ("reset".equals(cmd)) {
            int[] presets = parsePresets(args[1]);
            boolean stopBtSplit = args.length >= 3 && "true".equalsIgnoreCase(args[2]);
            return reset(presets, stopBtSplit);
        } else {
            printError(ERR_INVALID_ARGS, "Unknown command: " + cmd);
            return ERR_INVALID_ARGS;
        }
    }

    private static int apply(int deviceType, String address, int[] presets) throws Exception {
        Object audioService = getAudioService();
        AudioDeviceInfo[] devices = getAudioDevices(GET_DEVICES_INPUTS);
        AudioDeviceInfo target = findTargetDevice(devices, deviceType, address);
        if (target == null) {
            printError(ERR_DEVICE_NOT_FOUND,
                "Input device type=" + deviceType + " address=\"" + address + "\" is not connected");
            return ERR_DEVICE_NOT_FOUND;
        }

        Object attr = newAudioDeviceAttributes(target);
        int role = (int) attr.getClass().getMethod("getRole").invoke(attr);
        if (role != ROLE_INPUT) {
            printError(ERR_UNSUPPORTED, "Selected device did not have ROLE_INPUT (got " + role + ")");
            return ERR_UNSUPPORTED;
        }

        Method setPreferred = audioService.getClass().getMethod(
            "setPreferredDevicesForCapturePreset", int.class, List.class);
        List<?> singleton = Collections.singletonList(attr);
        for (int preset : presets) {
            int rc = (int) setPreferred.invoke(audioService, preset, singleton);
            if (rc != AUDIO_SYSTEM_SUCCESS) {
                printError(rc, "setPreferredDevicesForCapturePreset(preset=" + preset + ") returned " + rc);
                return rc;
            }
        }
        printCode(AUDIO_SYSTEM_SUCCESS);
        printPresets(audioService, presets);
        return AUDIO_SYSTEM_SUCCESS;
    }

    private static int listBtHfp() throws Exception {
        AttributionSource src = shellAttribution();
        BtServices btServices = getBtServices();
        Object hfp = btServices.hfp;
        @SuppressWarnings("unchecked")
        List<BluetoothDevice> connected = (List<BluetoothDevice>) hfp.getClass()
            .getMethod("getConnectedDevices", AttributionSource.class).invoke(hfp, src);
        BluetoothDevice active = (BluetoothDevice) hfp.getClass()
            .getMethod("getActiveDevice", AttributionSource.class).invoke(hfp, src);

        printCode(AUDIO_SYSTEM_SUCCESS);
        if (connected != null) {
            for (BluetoothDevice d : connected) {
                String addr = sanitize(safeDeviceAddress(d));
                String name = sanitize(safeDeviceName(btServices.bt, d, src));
                boolean isActive = active != null && addr.equalsIgnoreCase(safeDeviceAddress(active));
                int audioState = (int) hfp.getClass()
                    .getMethod("getAudioState", BluetoothDevice.class, AttributionSource.class)
                    .invoke(hfp, d, src);
                System.out.println("BT_HFP|" + addr + "|" + name + "|" + isActive + "|" + audioState);
            }
        }
        return AUDIO_SYSTEM_SUCCESS;
    }

    private static int applyBtSplit(
        String btAddr,
        int[] presets,
        int pinOutType,
        String pinOutAddr
    ) throws Exception {
        Object audioService = getAudioService();
        AttributionSource src = shellAttribution();
        Object hfp = getHeadsetService();

        @SuppressWarnings("unchecked")
        List<BluetoothDevice> connected = (List<BluetoothDevice>) hfp.getClass()
            .getMethod("getConnectedDevices", AttributionSource.class).invoke(hfp, src);
        BluetoothDevice targetBt = findBtDevice(connected, btAddr);
        if (targetBt == null) {
            printError(ERR_DEVICE_NOT_FOUND, "No connected Bluetooth HFP earbuds matched \"" + btAddr + "\"");
            return ERR_DEVICE_NOT_FOUND;
        }

        boolean activated = (boolean) hfp.getClass()
            .getMethod("setActiveDevice", BluetoothDevice.class, AttributionSource.class)
            .invoke(hfp, targetBt, src);
        if (!activated) {
            printError(ERR_UNEXPECTED, "Failed to activate Bluetooth HFP on selected earbuds");
            return ERR_UNEXPECTED;
        }

        AudioDeviceInfo btInput = waitForBtScoInput(btAddr, 2500L);
        if (btInput == null) {
            printError(ERR_DEVICE_NOT_FOUND, "Bluetooth SCO mic did not appear after HFP activation");
            return ERR_DEVICE_NOT_FOUND;
        }

        Object btAttr = newAudioDeviceAttributes(btInput);
        Method setPreferred = audioService.getClass().getMethod(
            "setPreferredDevicesForCapturePreset", int.class, List.class);
        List<?> btList = Collections.singletonList(btAttr);
        for (int preset : presets) {
            int rc = (int) setPreferred.invoke(audioService, preset, btList);
            if (rc != AUDIO_SYSTEM_SUCCESS) {
                printError(rc, "setPreferredDevicesForCapturePreset(preset=" + preset + ") returned " + rc);
                return rc;
            }
        }

        // Open HFP SCO audio link using virtual voice call (verified on Android 16 / Nothing OS 4.1).
        boolean scoStarted = (boolean) hfp.getClass()
            .getMethod("startScoUsingVirtualVoiceCall", AttributionSource.class)
            .invoke(hfp, src);
        int audioState = waitForScoState(hfp, targetBt, src, 2500L);

        // Pin STRATEGY_MEDIA (games/BGMI/YouTube) to the wired output AFTER SCO opens,
        // because AudioService clears strategy prefs during BT active/SCO transitions.
        int pinRc = AUDIO_SYSTEM_SUCCESS;
        String pinnedDesc = "";
        if (pinOutType > 0) {
            AudioDeviceInfo outDev = findTargetDevice(getAudioDevices(GET_DEVICES_OUTPUTS), pinOutType, pinOutAddr);
            if (outDev != null) {
                Object outAttr = newAudioDeviceAttributes(outDev);
                Method setStrat = audioService.getClass().getMethod(
                    "setPreferredDevicesForStrategy", int.class, List.class);
                pinRc = (int) setStrat.invoke(audioService, STRATEGY_MEDIA, Collections.singletonList(outAttr));
                Thread.sleep(350L);
                // Re-apply once to win any delayed onScoAudioStateChanged clear race.
                pinRc = (int) setStrat.invoke(audioService, STRATEGY_MEDIA, Collections.singletonList(outAttr));
                pinnedDesc = outDev.getType() + ":" + sanitize(outDev.getAddress());
            }
        }

        printCode(AUDIO_SYSTEM_SUCCESS);
        System.out.println("SCO|" + scoStarted + "|" + audioState);
        System.out.println("OUT|" + pinRc + "|" + pinnedDesc);
        printPresets(audioService, presets);
        return AUDIO_SYSTEM_SUCCESS;
    }

    private static int reset(int[] presets, boolean stopBtSplit) throws Exception {
        Object audioService = getAudioService();
        if (stopBtSplit) {
            try {
                AttributionSource src = shellAttribution();
                Object hfp = getHeadsetService();
                try {
                    hfp.getClass().getMethod("stopScoUsingVirtualVoiceCall", AttributionSource.class).invoke(hfp, src);
                } catch (Throwable ignored) {}
                try {
                    hfp.getClass().getMethod("disconnectAudio", AttributionSource.class).invoke(hfp, src);
                } catch (Throwable ignored) {}
            } catch (Throwable ignored) {}
            try {
                Method rmStrat = audioService.getClass().getMethod("removePreferredDevicesForStrategy", int.class);
                rmStrat.invoke(audioService, STRATEGY_MEDIA);
                rmStrat.invoke(audioService, STRATEGY_PHONE);
            } catch (Throwable ignored) {}
        }

        Method clearPreferred = audioService.getClass().getMethod(
            "clearPreferredDevicesForCapturePreset", int.class);
        Method getPreferred = audioService.getClass().getMethod(
            "getPreferredDevicesForCapturePreset", int.class);
        int firstError = AUDIO_SYSTEM_SUCCESS;
        String firstErrorMsg = null;
        for (int preset : presets) {
            int rc = (int) clearPreferred.invoke(audioService, preset);
            if (rc != AUDIO_SYSTEM_SUCCESS && rc != AUDIO_SYSTEM_NAME_NOT_FOUND) {
                if (firstError == AUDIO_SYSTEM_SUCCESS) {
                    firstError = rc;
                    firstErrorMsg = "clearPreferredDevicesForCapturePreset(preset=" + preset + ") returned " + rc;
                }
            } else if (rc == AUDIO_SYSTEM_NAME_NOT_FOUND) {
                // Android returns NAME_NOT_FOUND (-2) when a preset is already cleared.
                // Confirm it is actually empty before treating it as success.
                List<?> existing = (List<?>) getPreferred.invoke(audioService, preset);
                if (existing != null && !existing.isEmpty() && firstError == AUDIO_SYSTEM_SUCCESS) {
                    firstError = rc;
                    firstErrorMsg = "clearPreferredDevicesForCapturePreset(preset=" + preset + ") returned " + rc;
                }
            }
        }
        if (firstError != AUDIO_SYSTEM_SUCCESS) {
            printError(firstError, firstErrorMsg);
            return firstError;
        }
        printCode(AUDIO_SYSTEM_SUCCESS);
        printPresets(audioService, presets);
        return AUDIO_SYSTEM_SUCCESS;
    }

    private static AudioDeviceInfo waitForBtScoInput(String btAddr, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            AudioDeviceInfo found = findTargetDevice(getAudioDevices(GET_DEVICES_INPUTS), TYPE_BLUETOOTH_SCO, btAddr);
            if (found != null) return found;
            Thread.sleep(150L);
        }
        return findTargetDevice(getAudioDevices(GET_DEVICES_INPUTS), TYPE_BLUETOOTH_SCO, btAddr);
    }

    private static int waitForScoState(
        Object hfp, BluetoothDevice dev, AttributionSource src, long timeoutMs
    ) throws Exception {
        Method getState = hfp.getClass().getMethod("getAudioState", BluetoothDevice.class, AttributionSource.class);
        long deadline = System.currentTimeMillis() + timeoutMs;
        int state = (int) getState.invoke(hfp, dev, src);
        while (state != HFP_AUDIO_CONNECTED && System.currentTimeMillis() < deadline) {
            Thread.sleep(150L);
            state = (int) getState.invoke(hfp, dev, src);
        }
        return state;
    }

    private static void printPresets(Object audioService, int[] presets) throws Exception {
        Method getPreferred = audioService.getClass().getMethod(
            "getPreferredDevicesForCapturePreset", int.class);
        Class<?> attrClass = Class.forName("android.media.AudioDeviceAttributes");
        Method getType = attrClass.getMethod("getType");
        Method getAddress = attrClass.getMethod("getAddress");
        Method getName = attrClass.getMethod("getName");

        for (int preset : presets) {
            List<?> list = (List<?>) getPreferred.invoke(audioService, preset);
            Object first = (list != null && !list.isEmpty()) ? list.get(0) : null;
            if (first == null) {
                System.out.println("PRESET|" + preset + "|" + NONE_TOKEN + "||");
            } else {
                int type = (int) getType.invoke(first);
                String addr = sanitize((String) getAddress.invoke(first));
                String name = sanitize((String) getName.invoke(first));
                System.out.println("PRESET|" + preset + "|" + type + "|" + addr + "|" + name);
            }
        }
    }

    private static int[] parsePresets(String csv) {
        String[] parts = csv.split(",");
        int count = 0;
        for (String p : parts) {
            if (!p.trim().isEmpty()) count++;
        }
        if (count == 0) {
            throw new IllegalArgumentException("No capture presets provided");
        }
        int[] out = new int[count];
        int i = 0;
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) {
                out[i++] = Integer.parseInt(t);
            }
        }
        return out;
    }

    private static BluetoothDevice findBtDevice(List<BluetoothDevice> connected, String requestedAddr) {
        if (connected == null || connected.isEmpty()) return null;
        if (requestedAddr == null || requestedAddr.isEmpty()) return connected.get(0);
        for (BluetoothDevice d : connected) {
            if (btAddressMatches(requestedAddr, safeDeviceAddress(d))) {
                return d;
            }
        }
        if (isRedacted(requestedAddr) && connected.size() == 1) {
            return connected.get(0);
        }
        return null;
    }

    private static AudioDeviceInfo findTargetDevice(
        AudioDeviceInfo[] devices, int deviceType, String address
    ) {
        for (AudioDeviceInfo d : devices) {
            String dAddr = d.getAddress() != null ? d.getAddress() : "";
            if (d.getType() == deviceType && dAddr.equals(address)) {
                return d;
            }
        }
        if (deviceType == TYPE_BLUETOOTH_SCO || deviceType == TYPE_BLE_HEADSET) {
            for (AudioDeviceInfo d : devices) {
                String dAddr = d.getAddress() != null ? d.getAddress() : "";
                if (d.getType() == deviceType && btAddressMatches(address, dAddr)) {
                    return d;
                }
            }
            if (address.isEmpty() || isRedacted(address)) {
                for (AudioDeviceInfo d : devices) {
                    if (d.getType() == deviceType) {
                        return d;
                    }
                }
            }
        }
        if (address.isEmpty()) {
            for (AudioDeviceInfo d : devices) {
                if (d.getType() == deviceType) {
                    return d;
                }
            }
        }
        return null;
    }

    private static boolean isRedacted(String addr) {
        return addr != null && (addr.startsWith("XX:") || addr.startsWith("xx:"));
    }

    private static boolean btAddressMatches(String req, String cand) {
        if (req == null || cand == null) return false;
        String r = req.trim();
        String c = cand.trim();
        if (r.equalsIgnoreCase(c)) return true;
        String rSuffix = stripRedactedPrefix(r);
        String cSuffix = stripRedactedPrefix(c);
        if ((isRedacted(r) || isRedacted(c)) && rSuffix.length() >= 5 && cSuffix.length() >= 5) {
            return c.toUpperCase(Locale.ROOT).endsWith(rSuffix.toUpperCase(Locale.ROOT))
                || r.toUpperCase(Locale.ROOT).endsWith(cSuffix.toUpperCase(Locale.ROOT));
        }
        return false;
    }

    private static String stripRedactedPrefix(String addr) {
        String s = addr;
        while (s.length() >= 3 && (s.startsWith("XX:") || s.startsWith("xx:"))) {
            s = s.substring(3);
        }
        return s;
    }

    private static String safeDeviceAddress(BluetoothDevice d) {
        try {
            return d.getAddress() != null ? d.getAddress() : "";
        } catch (Throwable t) {
            return "";
        }
    }

    private static String safeDeviceName(Object bt, BluetoothDevice d, AttributionSource src) {
        if (bt != null) {
            try {
                Object alias = bt.getClass()
                    .getMethod("getRemoteAliasWithAttribution", BluetoothDevice.class, AttributionSource.class)
                    .invoke(bt, d, src);
                if (alias != null && !alias.toString().trim().isEmpty()) {
                    return alias.toString().trim();
                }
            } catch (Throwable ignored) {}
            try {
                Object name = bt.getClass()
                    .getMethod("getRemoteName", BluetoothDevice.class, AttributionSource.class)
                    .invoke(bt, d, src);
                if (name != null && !name.toString().trim().isEmpty()) {
                    return name.toString().trim();
                }
            } catch (Throwable ignored) {}
        }
        try {
            Object n = d.getClass().getMethod("getName").invoke(d);
            if (n != null && !n.toString().trim().isEmpty()) {
                return n.toString().trim();
            }
        } catch (Throwable ignored) {}
        return "Bluetooth earbuds";
    }

    private static AttributionSource shellAttribution() {
        return new AttributionSource.Builder(SHELL_UID)
            .setPackageName("com.android.shell")
            .build();
    }

    private static Object newAudioDeviceAttributes(AudioDeviceInfo info) throws Exception {
        Class<?> attrClass = Class.forName("android.media.AudioDeviceAttributes");
        Constructor<?> ctor = attrClass.getConstructor(AudioDeviceInfo.class);
        return ctor.newInstance(info);
    }

    private static Object getAudioService() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) sm.getMethod("getService", String.class).invoke(null, "audio");
        if (binder == null) {
            throw new IllegalStateException("ServiceManager.getService(\"audio\") returned null");
        }
        Class<?> stub = Class.forName("android.media.IAudioService$Stub");
        Object svc = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
        if (svc == null) {
            throw new IllegalStateException("IAudioService.Stub.asInterface returned null");
        }
        return svc;
    }

    private static final class BtServices {
        final Object bt;
        final Object hfp;
        BtServices(Object bt, Object hfp) {
            this.bt = bt;
            this.hfp = hfp;
        }
    }

    private static Object getHeadsetService() throws Exception {
        return getBtServices().hfp;
    }

    // Executed exclusively in shell UID (2000) app_process via Shizuku, never in the app sandbox.
    @SuppressLint("SoonBlockedPrivateApi")
    private static BtServices getBtServices() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder mgrBinder = (IBinder) sm.getMethod("getService", String.class).invoke(null, "bluetooth_manager");
        if (mgrBinder == null) {
            throw new IllegalStateException("bluetooth_manager binder is null");
        }
        Class<?> mgrStub = Class.forName("android.bluetooth.IBluetoothManager$Stub");
        Field txField = mgrStub.getDeclaredField("TRANSACTION_registerAdapter");
        txField.setAccessible(true);
        int tx = txField.getInt(null);

        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        IBinder btBinder;
        try {
            data.writeInterfaceToken("android.bluetooth.IBluetoothManager");
            data.writeStrongBinder(new Binder());
            mgrBinder.transact(tx, data, reply, 0);
            reply.readException();
            btBinder = reply.readStrongBinder();
        } finally {
            data.recycle();
            reply.recycle();
        }
        if (btBinder == null) {
            throw new IllegalStateException("IBluetoothManager.registerAdapter returned null (BT off?)");
        }
        Object bt = Class.forName("android.bluetooth.IBluetooth$Stub")
            .getMethod("asInterface", IBinder.class).invoke(null, btBinder);
        IBinder hfpBinder = (IBinder) bt.getClass().getMethod("getProfile", int.class).invoke(bt, PROFILE_HEADSET);
        if (hfpBinder == null) {
            throw new IllegalStateException("IBluetooth.getProfile(HEADSET) returned null");
        }
        Object hfp = Class.forName("android.bluetooth.IBluetoothHeadset$Stub")
            .getMethod("asInterface", IBinder.class).invoke(null, hfpBinder);
        return new BtServices(bt, hfp);
    }

    private static AudioDeviceInfo[] getAudioDevices(int flags) throws Exception {
        Class<?> am = Class.forName("android.media.AudioManager");
        AudioDeviceInfo[] devices = (AudioDeviceInfo[]) am
            .getMethod("getDevicesStatic", int.class)
            .invoke(null, flags);
        return devices != null ? devices : new AudioDeviceInfo[0];
    }

    private static int printThrowable(Throwable raw) {
        Throwable cause = (raw instanceof InvocationTargetException && raw.getCause() != null)
            ? raw.getCause() : raw;
        int code;
        if (cause instanceof SecurityException) {
            code = ERR_PERMISSION_DENIED;
        } else if (cause instanceof ClassNotFoundException
            || cause instanceof NoSuchMethodException
            || cause instanceof UnsupportedOperationException) {
            code = ERR_UNSUPPORTED;
        } else if (cause instanceof IllegalArgumentException) {
            code = ERR_INVALID_ARGS;
        } else {
            code = ERR_UNEXPECTED;
        }
        String msg = cause.getMessage() != null ? cause.getMessage() : "";
        printError(code, cause.getClass().getSimpleName() + (msg.isEmpty() ? "" : ": " + msg));
        return code;
    }

    private static void printCode(int code) {
        System.out.println("CODE|" + code);
    }

    private static void printError(int code, String message) {
        printCode(code);
        System.out.println("ERR|" + sanitize(message).replace('\n', ' ').replace('\r', ' '));
    }

    private static String sanitize(String s) {
        return s == null ? "" : s.replace('|', ' ');
    }
}
