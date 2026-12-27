package com.microute.android.cli;

import android.media.AudioDeviceInfo;
import android.os.IBinder;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Minimal standalone Java CLI executed under shell UID via Shizuku's newProcess + app_process.
 * Intentionally avoids AndroidX, Compose, and Kotlin stdlib dependencies so app_process loads
 * fast and runs without LoadedApk.makeApplication() (which crashes in Shizuku 13.6.0 on Android 16).
 *
 * Commands:
 *   list <p1,p2,...>
 *   apply <deviceType> <address> <p1,p2,...>
 *   reset <p1,p2,...>
 */
public final class MicRouteCli {
    public static final int AUDIO_SYSTEM_SUCCESS = 0;
    public static final int ERR_DEVICE_NOT_FOUND = -102;
    public static final int ERR_PERMISSION_DENIED = -103;
    public static final int ERR_UNSUPPORTED = -104;
    public static final int ERR_UNEXPECTED = -105;
    public static final int ERR_INVALID_ARGS = -106;

    private static final int GET_DEVICES_INPUTS = 1;
    private static final int ROLE_INPUT = 1;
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
        if (args.length < 2) {
            printError(ERR_INVALID_ARGS, "Missing command or presets argument");
            return ERR_INVALID_ARGS;
        }
        String cmd = args[0];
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
        } else if ("reset".equals(cmd)) {
            int[] presets = parsePresets(args[1]);
            return reset(presets);
        } else {
            printError(ERR_INVALID_ARGS, "Unknown command: " + cmd);
            return ERR_INVALID_ARGS;
        }
    }

    private static int apply(int deviceType, String address, int[] presets) throws Exception {
        Object audioService = getAudioService();
        AudioDeviceInfo[] devices = getConnectedInputDevices();
        AudioDeviceInfo target = findTargetDevice(devices, deviceType, address);
        if (target == null) {
            printError(ERR_DEVICE_NOT_FOUND,
                "Input device type=" + deviceType + " address=\"" + address + "\" is not connected");
            return ERR_DEVICE_NOT_FOUND;
        }

        Class<?> attrClass = Class.forName("android.media.AudioDeviceAttributes");
        Constructor<?> ctor = attrClass.getConstructor(AudioDeviceInfo.class);
        Object attr = ctor.newInstance(target);
        int role = (int) attrClass.getMethod("getRole").invoke(attr);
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

    private static int reset(int[] presets) throws Exception {
        Object audioService = getAudioService();
        Method clearPreferred = audioService.getClass().getMethod(
            "clearPreferredDevicesForCapturePreset", int.class);
        for (int preset : presets) {
            int rc = (int) clearPreferred.invoke(audioService, preset);
            if (rc != AUDIO_SYSTEM_SUCCESS) {
                printError(rc, "clearPreferredDevicesForCapturePreset(preset=" + preset + ") returned " + rc);
                return rc;
            }
        }
        printCode(AUDIO_SYSTEM_SUCCESS);
        printPresets(audioService, presets);
        return AUDIO_SYSTEM_SUCCESS;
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

    private static AudioDeviceInfo findTargetDevice(
        AudioDeviceInfo[] devices, int deviceType, String address
    ) {
        for (AudioDeviceInfo d : devices) {
            String dAddr = d.getAddress() != null ? d.getAddress() : "";
            if (d.getType() == deviceType && dAddr.equals(address)) {
                return d;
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

    private static AudioDeviceInfo[] getConnectedInputDevices() throws Exception {
        Class<?> am = Class.forName("android.media.AudioManager");
        AudioDeviceInfo[] devices = (AudioDeviceInfo[]) am
            .getMethod("getDevicesStatic", int.class)
            .invoke(null, GET_DEVICES_INPUTS);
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
