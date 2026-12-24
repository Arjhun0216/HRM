package com.cryoscientific.cryohrm;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends BridgeActivity {

    private static final int SKY_STATUS_COLOR = Color.parseColor("#0369a1");
    private static final int NAV_BAR_COLOR = Color.parseColor("#f7fcff");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(SKY_STATUS_COLOR);
        window.setNavigationBarColor(NAV_BAR_COLOR);

        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(false);    // white icons on sky-blue top bar
        controller.setAppearanceLightNavigationBars(true); // dark icons on ice-white bottom bar

        // Register lightweight native bridge for CSV Downloads & PDF Print Preview
        if (getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().addJavascriptInterface(new CryoNativeBridge(), "CryoNative");
        }

        FrameLayout content = findViewById(android.R.id.content);
        if (content == null || content.getChildCount() == 0) {
            return;
        }

        View appRoot = content.getChildAt(0);
        content.setBackgroundColor(NAV_BAR_COLOR);

        View statusBarScrim = new View(this);
        statusBarScrim.setBackgroundColor(SKY_STATUS_COLOR);
        content.addView(statusBarScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));

        ViewCompat.setOnApplyWindowInsetsListener(content, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.statusBars()
                            | WindowInsetsCompat.Type.navigationBars()
                            | WindowInsetsCompat.Type.displayCutout()
                            | WindowInsetsCompat.Type.ime()
            );

            if (appRoot.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) {
                mlp.setMargins(bars.left, bars.top, bars.right, bars.bottom);
                appRoot.setLayoutParams(mlp);
            }

            ViewGroup.LayoutParams scrimLp = statusBarScrim.getLayoutParams();
            if (scrimLp.height != bars.top) {
                scrimLp.height = bars.top;
                statusBarScrim.setLayoutParams(scrimLp);
            }

            return WindowInsetsCompat.CONSUMED;
        });
    }

    private class CryoNativeBridge {

        @JavascriptInterface
        public String saveCsv(String rawFilename, String csvContent) {
            String safeName = (rawFilename == null || rawFilename.isBlank())
                    ? "CryoHRM_Attendance.csv"
                    : rawFilename.replaceAll("[^a-zA-Z0-9._-]", "_");
            if (!safeName.toLowerCase().endsWith(".csv")) {
                safeName += ".csv";
            }
            byte[] bytes = (csvContent == null ? "" : csvContent).getBytes(StandardCharsets.UTF_8);

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, safeName);
                    values.put(MediaStore.Downloads.MIME_TYPE, "text/csv");
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) {
                        throw new IllegalStateException("Could not create file in Downloads.");
                    }
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out == null) {
                            throw new IllegalStateException("Could not open Downloads stream.");
                        }
                        out.write(bytes);
                    }
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir != null && !dir.exists()) {
                        dir.mkdirs();
                    }
                    File outFile = new File(dir, safeName);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        fos.write(bytes);
                    }
                }

                final String display = safeName;
                runOnUiThread(() -> Toast.makeText(
                        MainActivity.this,
                        "Saved to Downloads: " + display,
                        Toast.LENGTH_LONG
                ).show());
                return "OK";
            } catch (Exception ex) {
                final String msg = ex.getMessage() != null ? ex.getMessage() : "Download failed.";
                runOnUiThread(() -> Toast.makeText(
                        MainActivity.this,
                        "Could not save file: " + msg,
                        Toast.LENGTH_LONG
                ).show());
                return "ERROR:" + msg;
            }
        }

        @JavascriptInterface
        public void printPage(String jobName) {
            final String safeJob = (jobName == null || jobName.isBlank())
                    ? "CryoHRM_Attendance_Report"
                    : jobName.replaceAll("[^a-zA-Z0-9._ -]", "_");

            runOnUiThread(() -> {
                try {
                    if (getBridge() == null || getBridge().getWebView() == null) {
                        return;
                    }
                    WebView webView = getBridge().getWebView();
                    PrintManager printManager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                    if (printManager == null) {
                        Toast.makeText(MainActivity.this, "Print/PDF service unavailable.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    PrintAttributes attrs = new PrintAttributes.Builder()
                            .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
                            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                            .build();
                    printManager.print(safeJob, webView.createPrintDocumentAdapter(safeJob), attrs);
                } catch (Exception ex) {
                    Toast.makeText(MainActivity.this, "Could not open PDF preview.", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }
}
