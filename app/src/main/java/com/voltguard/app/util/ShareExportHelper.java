package com.voltguard.app.util;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.view.View;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import com.voltguard.app.R;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Offline FileProvider share helper for exporting session CSV logs and oscilloscope PNG snapshots.
 * Uses app cache only so zero storage permissions are required on Android 8+.
 */
public final class ShareExportHelper {
    private static final String EXPORT_DIR = "exports";

    private ShareExportHelper() {
    }

    public static void shareCsv(Context context, String fileName, String csvContent) throws IOException {
        File outFile = prepareFile(context, fileName);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(csvContent.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
        launchShare(context, outFile, "text/csv", "Share session CSV");
    }

    public static void shareViewPng(Context context, String fileName, View targetView) throws IOException {
        int width = targetView.getWidth();
        int height = targetView.getHeight();
        if (width <= 0 || height <= 0) {
            throw new IOException("Chart is not laid out yet");
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(ContextCompat.getColor(context, R.color.vg_bg));
            targetView.draw(canvas);

            File outFile = prepareFile(context, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
                fos.flush();
            }
            launchShare(context, outFile, "image/png", "Share session chart PNG");
        } finally {
            bitmap.recycle();
        }
    }

    public static void pruneOldExports(Context context, long maxAgeMs) {
        File dir = new File(context.getCacheDir(), EXPORT_DIR);
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - Math.max(0L, maxAgeMs);
        for (File f : files) {
            if (f.isFile() && f.lastModified() < cutoff) {
                // Best-effort cleanup of stale shared CSV/PNG cache files.
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    public static void clearAllExports(Context context) {
        pruneOldExports(context, 0L);
    }

    private static File prepareFile(Context context, String fileName) throws IOException {
        File dir = new File(context.getCacheDir(), EXPORT_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Could not create export directory");
        }
        String safeName = new File(fileName == null ? "export" : fileName).getName();
        if (safeName.isEmpty() || ".".equals(safeName) || "..".equals(safeName)) {
            throw new IOException("Invalid export file name");
        }
        return new File(dir, safeName);
    }

    private static void launchShare(Context context, File file, String mimeType, String chooserTitle) {
        String authority = context.getPackageName() + ".fileprovider";
        Uri uri = FileProvider.getUriForFile(context, authority, file);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType(mimeType)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(send, chooserTitle);
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(chooser);
    }
}
