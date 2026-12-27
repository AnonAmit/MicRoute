import android.media.AudioDeviceInfo;
import android.media.MediaRecorder;
import android.os.IBinder;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

/**
 * Minimal Phase 0 probe run as shell via app_process.
 * Makes audio-routing calls via IAudioService only, then exits immediately.
 * Usage:
 *   list
 *   apply [address]   (defaults to first TYPE_BUILTIN_MIC with address "bottom", else first TYPE_BUILTIN_MIC)
 *   reset
 */
public class MicRouteProbe {
    private static final int GET_DEVICES_INPUTS = 1;
    private static final int ROLE_INPUT = 1;
    private static final int TYPE_BUILTIN_MIC = 15;
    private static final int AUDIO_SYSTEM_SUCCESS = 0;

    private static final int[] TARGET_PRESETS = {
        MediaRecorder.AudioSource.MIC,                 // 1 (BGMI active source in Phase 0 baseline)
        MediaRecorder.AudioSource.VOICE_COMMUNICATION  // 7
    };

    private static final int[] LIST_PRESETS = {
        MediaRecorder.AudioSource.DEFAULT,             // 0
        MediaRecorder.AudioSource.MIC,                 // 1
        MediaRecorder.AudioSource.CAMCORDER,           // 5
        MediaRecorder.AudioSource.VOICE_RECOGNITION,   // 6
        MediaRecorder.AudioSource.VOICE_COMMUNICATION, // 7
        MediaRecorder.AudioSource.UNPROCESSED          // 9
    };

    private static String presetName(int preset) {
        switch (preset) {
            case 0: return "DEFAULT(0)";
            case 1: return "MIC(1)";
            case 5: return "CAMCORDER(5)";
            case 6: return "VOICE_RECOGNITION(6)";
            case 7: return "VOICE_COMMUNICATION(7)";
            case 9: return "UNPROCESSED(9)";
            default: return "SOURCE(" + preset + ")";
        }
    }

    private static Object getAudioService() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Method getService = sm.getMethod("getService", String.class);
        IBinder binder = (IBinder) getService.invoke(null, "audio");
        if (binder == null) {
            throw new IllegalStateException("ServiceManager.getService(\"audio\") returned null");
        }
        Class<?> stub = Class.forName("android.media.IAudioService$Stub");
        Method asInterface = stub.getMethod("asInterface", IBinder.class);
        return asInterface.invoke(null, binder);
    }

    private static AudioDeviceInfo[] getInputDevices() throws Exception {
        Class<?> am = Class.forName("android.media.AudioManager");
        Method getDevicesStatic = am.getMethod("getDevicesStatic", int.class);
        AudioDeviceInfo[] devs = (AudioDeviceInfo[]) getDevicesStatic.invoke(null, GET_DEVICES_INPUTS);
        return devs != null ? devs : new AudioDeviceInfo[0];
    }

    private static void printDevices(AudioDeviceInfo[] devs) {
        System.out.println("Connected input devices (" + devs.length + "):");
        for (AudioDeviceInfo d : devs) {
            System.out.println(
                "  id=" + d.getId()
                + " type=" + d.getType()
                + " address=\"" + d.getAddress() + "\""
                + " productName=\"" + d.getProductName() + "\""
                + " isSource=" + d.isSource()
            );
        }
    }

    @SuppressWarnings("unchecked")
    private static void printPreferred(Object audioService) throws Exception {
        Method getPref = audioService.getClass().getMethod("getPreferredDevicesForCapturePreset", int.class);
        System.out.println("Preferred devices per capture preset:");
        for (int p : LIST_PRESETS) {
            List<?> res = (List<?>) getPref.invoke(audioService, p);
            System.out.println("  " + presetName(p) + " -> " + (res == null ? "null" : res.toString()));
        }
    }

    private static Object findTargetAttributes(AudioDeviceInfo[] devs, String preferredAddr) throws Exception {
        AudioDeviceInfo chosen = null;
        if (preferredAddr != null) {
            for (AudioDeviceInfo d : devs) {
                if (preferredAddr.equals(d.getAddress())) {
                    chosen = d;
                    break;
                }
            }
        } else {
            for (AudioDeviceInfo d : devs) {
                if (d.getType() == TYPE_BUILTIN_MIC && "bottom".equals(d.getAddress())) {
                    chosen = d;
                    break;
                }
            }
            if (chosen == null) {
                for (AudioDeviceInfo d : devs) {
                    if (d.getType() == TYPE_BUILTIN_MIC) {
                        chosen = d;
                        break;
                    }
                }
            }
        }
        if (chosen == null) {
            throw new IllegalStateException("Target built-in mic not found (requested addr=" + preferredAddr + ")");
        }
        Class<?> attrClass = Class.forName("android.media.AudioDeviceAttributes");
        Constructor<?> ctor = attrClass.getConstructor(AudioDeviceInfo.class);
        Object attr = ctor.newInstance(chosen);
        System.out.println("Selected input id=" + chosen.getId() + " -> " + attr);
        if (ROLE_INPUT != (int) attrClass.getMethod("getRole").invoke(attr)) {
            throw new IllegalStateException("Unexpected role on selected device: " + attr);
        }
        return attr;
    }

    public static void main(String[] args) {
        if (args.length < 1) {
            System.err.println("Usage: MicRouteProbe <list|apply [address]|reset>");
            System.exit(2);
        }
        try {
            String cmd = args[0];
            Object audioService = getAudioService();
            if ("list".equals(cmd)) {
                printDevices(getInputDevices());
                printPreferred(audioService);
            } else if ("apply".equals(cmd)) {
                String addr = args.length >= 2 ? args[1] : null;
                AudioDeviceInfo[] devs = getInputDevices();
                Object attr = findTargetAttributes(devs, addr);
                Method setPref = audioService.getClass().getMethod(
                    "setPreferredDevicesForCapturePreset", int.class, List.class);
                List<?> list = Collections.singletonList(attr);
                int failures = 0;
                for (int p : TARGET_PRESETS) {
                    int rc = (int) setPref.invoke(audioService, p, list);
                    System.out.println("setPreferredDevicesForCapturePreset(" + presetName(p) + ") = " + rc
                        + (rc == AUDIO_SYSTEM_SUCCESS ? " (SUCCESS)" : " (ERROR)"));
                    if (rc != AUDIO_SYSTEM_SUCCESS) failures++;
                }
                printPreferred(audioService);
                if (failures > 0) System.exit(1);
            } else if ("reset".equals(cmd)) {
                Method clearPref = audioService.getClass().getMethod(
                    "clearPreferredDevicesForCapturePreset", int.class);
                int failures = 0;
                for (int p : TARGET_PRESETS) {
                    int rc = (int) clearPref.invoke(audioService, p);
                    System.out.println("clearPreferredDevicesForCapturePreset(" + presetName(p) + ") = " + rc
                        + (rc == AUDIO_SYSTEM_SUCCESS ? " (SUCCESS)" : " (ERROR)"));
                    if (rc != AUDIO_SYSTEM_SUCCESS) failures++;
                }
                printPreferred(audioService);
                if (failures > 0) System.exit(1);
            } else {
                System.err.println("Unknown command: " + cmd);
                System.exit(2);
            }
            System.out.flush();
            System.exit(0);
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }
}
