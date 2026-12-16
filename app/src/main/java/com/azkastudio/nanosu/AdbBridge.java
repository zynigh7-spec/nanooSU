package com.azkastudio.nanosu;

import android.content.Context;
import android.content.pm.PackageManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuRemoteProcess;

public class AdbBridge {
    private static final String MARKER_PATH = "/data/local/tmp/.nanosu_adb_ready";

    public static boolean isShizukuReady() {
        try {
            return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isExternalAdbReady() {
        try {
            return new File(MARKER_PATH).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isAdbActive() {
        return isShizukuReady() || isExternalAdbReady();
    }

    public static File prepareStartScript(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) dir = context.getFilesDir();
        File script = new File(dir, "start_adb.sh");
        String content = "#!/system/bin/sh\n" +
                "touch " + MARKER_PATH + "\n" +
                "chmod 666 " + MARKER_PATH + "\n" +
                "echo 'nanoSU ADB Bridge Aktif (UID 2000)'\n";
        try (FileOutputStream fos = new FileOutputStream(script)) {
            fos.write(content.getBytes());
        } catch (Exception ignored) {}
        return script;
    }

    public static String exec(String command) {
        if (isShizukuReady()) {
            StringBuilder output = new StringBuilder();
            try {
                ShizukuRemoteProcess process = Shizuku.newProcess(new String[]{"sh", "-c", command}, null, null);
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
                process.waitFor();
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
            return output.toString().trim();
        } else if (isExternalAdbReady()) {
            StringBuilder output = new StringBuilder();
            try {
                Process process = Runtime.getRuntime().exec(new String[]{"sh", "-c", command});
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
                process.waitFor();
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
            return output.toString().trim();
        }
        return "ADB belum aktif";
    }
}
