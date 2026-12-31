package com.tiliskitip.freellmapi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.file.Files;

/** Runs the FreeLLMAPI server (bundled Node.js) while the app is alive. */
public class ServerService extends Service {
    static final int PORT = 3001;
    private static final String TAG = "freellmapi";
    private static final String STOP = "stop";

    private Process node;
    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            stopSelf();
            System.exit(0);
        }
        showNotification();
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG + ":server");
            wakeLock.acquire();
            new Thread(this::runServer).start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (node != null) node.destroy();
        if (wakeLock != null) wakeLock.release();
    }

    private void showNotification() {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(TAG, "Server", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ServerService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, TAG)
                .setSmallIcon(R.drawable.icon)
                .setContentTitle("FreeLLMAPI aktif")
                .setContentText("http://127.0.0.1:" + PORT + "/v1")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private void runServer() {
        try {
            File files = getFilesDir();
            File app = new File(files, "app");
            install(app);
            File data = new File(files, "data");
            data.mkdirs();

            ProcessBuilder pb = new ProcessBuilder(
                    getApplicationInfo().nativeLibraryDir + "/libnode.so",
                    "--use-bundled-ca",
                    new File(app, "server.mjs").getPath());
            pb.environment().put("LD_LIBRARY_PATH", new File(app, "lib").getPath());
            pb.environment().put("OPENSSL_CONF", "/dev/null");
            pb.environment().put("HOME", files.getPath());
            pb.environment().put("TMPDIR", getCacheDir().getPath());
            pb.environment().put("HOST", "127.0.0.1");
            pb.environment().put("PORT", String.valueOf(PORT));
            pb.environment().put("CLIENT_DIST", new File(app, "client").getPath());
            pb.environment().put("FREEAPI_DB_PATH", new File(data, "freeapi.db").getPath());
            pb.directory(files);
            pb.redirectErrorStream(true);
            node = pb.start();
            try (BufferedReader out = new BufferedReader(new InputStreamReader(node.getInputStream()))) {
                String line;
                while ((line = out.readLine()) != null) Log.i(TAG, line);
            }
            Log.e(TAG, "server exited with code " + node.waitFor());
        } catch (IOException | InterruptedException e) {
            Log.e(TAG, "server failed to start", e);
        }
    }

    /** Copies server, dashboard and libraries out of the APK, once per install/update. */
    private void install(File app) throws IOException {
        String stamp;
        try {
            stamp = String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
        File marker = new File(app, ".installed");
        if (marker.exists() && new String(Files.readAllBytes(marker.toPath())).equals(stamp)) return;
        delete(app);
        copyAsset("app", app);
        Files.write(marker.toPath(), stamp.getBytes());
    }

    private void copyAsset(String path, File target) throws IOException {
        String[] children = getAssets().list(path);
        if (children != null && children.length > 0) {
            target.mkdirs();
            for (String child : children) copyAsset(path + "/" + child, new File(target, child));
            return;
        }
        try (InputStream in = getAssets().open(path); OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        }
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        file.delete();
    }
}
