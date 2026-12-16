package com.azkastudio.nanosu;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.switchmaterial.SwitchMaterial;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import rikka.shizuku.Shizuku;

public class MainActivity extends AppCompatActivity {
    private File modulesDir;
    private LinearLayout moduleListLayout;
    private ScrollView menuTabScroll;
    private ScrollView settingsTabScroll;

    private TextView tvBannerStatus;
    private TextView tvAccessValue;
    private TextView tvModuleCountValue;
    private boolean dialogShownOnce = false;

    private final Shizuku.OnRequestPermissionResultListener shizukuListener =
            (requestCode, grantResult) -> runOnUiThread(this::updateSystemInfo);

    private final ActivityResultLauncher<String[]> zipPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) installModuleZip(uri);
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        modulesDir = new File(getFilesDir(), "modules");
        if (!modulesDir.exists()) modulesDir.mkdirs();
        AdbBridge.prepareStartScript(this);

        LinearLayout rootContainer = new LinearLayout(this);
        rootContainer.setOrientation(LinearLayout.VERTICAL);
        rootContainer.setBackgroundColor(Color.parseColor("#0D1117"));

        FrameLayout contentFrame = new FrameLayout(this);
        LinearLayout.LayoutParams frameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        contentFrame.setLayoutParams(frameParams);

        menuTabScroll = buildMenuTab();
        settingsTabScroll = buildSettingsTab();
        settingsTabScroll.setVisibility(View.GONE);

        contentFrame.addView(menuTabScroll);
        contentFrame.addView(settingsTabScroll);
        rootContainer.addView(contentFrame);

        BottomNavigationView bottomNav = new BottomNavigationView(this);
        bottomNav.setBackgroundColor(Color.parseColor("#161B22"));
        bottomNav.getMenu().add(0, 1, 0, "Menu").setIcon(android.R.drawable.ic_menu_agenda);
        bottomNav.getMenu().add(0, 2, 1, "Pengaturan").setIcon(android.R.drawable.ic_menu_preferences);

        bottomNav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == 1) {
                menuTabScroll.setVisibility(View.VISIBLE);
                settingsTabScroll.setVisibility(View.GONE);
                checkAndPromptAdbOnMenu();
            } else {
                menuTabScroll.setVisibility(View.GONE);
                settingsTabScroll.setVisibility(View.VISIBLE);
                updateSystemInfo();
            }
            return true;
        });

        rootContainer.addView(bottomNav);
        setContentView(rootContainer);

        try {
            Shizuku.addRequestPermissionResultListener(shizukuListener);
        } catch (Throwable ignored) {}

        refreshModules();
        updateSystemInfo();
        checkAndPromptAdbOnMenu();
    }

    @Override
    protected void onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuListener);
        } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSystemInfo();
    }

    private void checkAndPromptAdbOnMenu() {
        if (!AdbBridge.isAdbActive() && !dialogShownOnce) {
            dialogShownOnce = true;
            showAdbActivationDialog();
        }
    }

    private void showAdbActivationDialog() {
        File scriptFile = AdbBridge.prepareStartScript(this);
        String adbCmd = "adb shell sh " + scriptFile.getAbsolutePath();

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Akses ADB Diperlukan");
        builder.setMessage("nanoSU memerlukan akses ADB (UID 2000) untuk memasang dan menjalankan module.\n\n" +
                "Pilih metode aktivasi:\n" +
                "1. Lewat Shizuku (Otomatis)\n" +
                "2. Lewat PC / Aplikasi ADB lain (LADB, Bugjaeger):\n" + adbCmd + "\n\n" +
                "Atau tutup dialog ini untuk sekadar melihat-lihat tampilan menu.");

        builder.setPositiveButton("Lewat Shizuku", (dialog, which) -> requestShizukuAndOverlay());
        builder.setNeutralButton("Salin Perintah PC/ADB", (dialog, which) -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("nanoSU ADB", adbCmd));
            }
            Toast.makeText(this, "Perintah ADB disalin! Jalankan di PC atau LADB.", Toast.LENGTH_LONG).show();
        });
        builder.setNegativeButton("Tutup (Lihat-lihat)", (dialog, which) -> dialog.dismiss());
        builder.show();
    }

    private ScrollView buildMenuTab() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 48, 40, 48);

        TextView header = new TextView(this);
        header.setText("nanoSU");
        header.setTextSize(28f);
        header.setTypeface(null, Typeface.BOLD);
        header.setTextColor(Color.WHITE);
        layout.addView(header);

        TextView subHeader = new TextView(this);
        subHeader.setText("Manajer Modul ADB / Shizuku");
        subHeader.setTextSize(14f);
        subHeader.setTextColor(Color.parseColor("#8B949E"));
        subHeader.setPadding(0, 4, 0, 32);
        layout.addView(subHeader);

        Button btnInstall = new Button(this);
        btnInstall.setText("+ Pasang Module (.ZIP)");
        btnInstall.setTextColor(Color.BLACK);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#00E5FF"));
        btnBg.setCornerRadius(28f);
        btnInstall.setBackground(btnBg);
        btnInstall.setOnClickListener(v -> {
            if (!AdbBridge.isAdbActive()) {
                showAdbActivationDialog();
                return;
            }
            zipPicker.launch(new String[]{"application/zip", "application/octet-stream"});
        });
        layout.addView(btnInstall);

        TextView listTitle = new TextView(this);
        listTitle.setText("Daftar Module");
        listTitle.setTextSize(17f);
        listTitle.setTypeface(null, Typeface.BOLD);
        listTitle.setTextColor(Color.WHITE);
        listTitle.setPadding(0, 36, 0, 16);
        layout.addView(listTitle);

        moduleListLayout = new LinearLayout(this);
        moduleListLayout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(moduleListLayout);

        scroll.addView(layout);
        return scroll;
    }

    private ScrollView buildSettingsTab() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 48, 40, 48);

        TextView title = new TextView(this);
        title.setText("Pengaturan");
        title.setTextSize(26f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, 28);
        layout.addView(title);

        LinearLayout xosBanner = new LinearLayout(this);
        xosBanner.setOrientation(LinearLayout.VERTICAL);
        xosBanner.setPadding(40, 48, 40, 48);
        GradientDrawable bannerBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#0066FF"), Color.parseColor("#00D4FF"), Color.parseColor("#0A192F")}
        );
        bannerBg.setCornerRadius(36f);
        xosBanner.setBackground(bannerBg);

        TextView bannerBrand = new TextView(this);
        bannerBrand.setText("nanoSU");
        bannerBrand.setTextSize(34f);
        bannerBrand.setTypeface(null, Typeface.BOLD);
        bannerBrand.setTextColor(Color.WHITE);
        xosBanner.addView(bannerBrand);

        TextView bannerTagline = new TextView(this);
        bannerTagline.setText("Rootless ADB Module Engine • Powered by Azka studio");
        bannerTagline.setTextSize(13f);
        bannerTagline.setTextColor(Color.parseColor("#E0F7FA"));
        bannerTagline.setPadding(0, 6, 0, 20);
        xosBanner.addView(bannerTagline);

        tvBannerStatus = new TextView(this);
        tvBannerStatus.setText("MODE: USER");
        tvBannerStatus.setTextSize(12f);
        tvBannerStatus.setTypeface(null, Typeface.BOLD);
        tvBannerStatus.setTextColor(Color.WHITE);
        tvBannerStatus.setPadding(24, 10, 24, 10);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor("#44000000"));
        badgeBg.setCornerRadius(20f);
        tvBannerStatus.setBackground(badgeBg);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tvBannerStatus.setLayoutParams(badgeParams);
        xosBanner.addView(tvBannerStatus);

        layout.addView(xosBanner);

        Button btnGrant = new Button(this);
        btnGrant.setText("Aktivasi Akses ADB (Shizuku / PC / LADB)");
        LinearLayout.LayoutParams grantParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        grantParams.setMargins(0, 28, 0, 28);
        btnGrant.setLayoutParams(grantParams);
        btnGrant.setOnClickListener(v -> showAdbActivationDialog());
        layout.addView(btnGrant);

        MaterialCardView infoCard = new MaterialCardView(this);
        infoCard.setCardBackgroundColor(Color.parseColor("#161B22"));
        infoCard.setRadius(28f);

        LinearLayout infoList = new LinearLayout(this);
        infoList.setOrientation(LinearLayout.VERTICAL);
        infoList.setPadding(36, 28, 36, 28);

        String deviceModel = Build.MANUFACTURER.toUpperCase() + " " + Build.MODEL;
        infoList.addView(createInfoRow("Model Perangkat", deviceModel));
        infoList.addView(createInfoRow("Version nanoSU", "1.0.0"));

        LinearLayout accessRow = createInfoRow("Akses", "user");
        tvAccessValue = (TextView) accessRow.getChildAt(1);
        infoList.addView(accessRow);

        LinearLayout countRow = createInfoRow("Module Terpasang", "0");
        tvModuleCountValue = (TextView) countRow.getChildAt(1);
        infoList.addView(countRow);

        infoList.addView(createInfoRow("Kompatibilitas", "Android 10 - 15"));
        infoList.addView(createInfoRow("Developer", "Azka studio"));

        infoCard.addView(infoList);
        layout.addView(infoCard);

        scroll.addView(layout);
        return scroll;
    }

    private LinearLayout createInfoRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 18, 0, 18);

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(15f);
        tvLabel.setTextColor(Color.parseColor("#8B949E"));
        tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvVal = new TextView(this);
        tvVal.setText(value);
        tvVal.setTextSize(15f);
        tvVal.setTypeface(null, Typeface.BOLD);
        tvVal.setTextColor(Color.WHITE);
        tvVal.setGravity(Gravity.END);

        row.addView(tvLabel);
        row.addView(tvVal);
        return row;
    }

    private void requestShizukuAndOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        }
        try {
            if (Shizuku.pingBinder()) {
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(1001);
                } else {
                    Toast.makeText(this, "Akses adbuser sudah aktif!", Toast.LENGTH_SHORT).show();
                }
            } else {
                Toast.makeText(this, "Shizuku belum berjalan. Gunakan opsi Salin Perintah PC/ADB jika tanpa Shizuku.", Toast.LENGTH_LONG).show();
            }
        } catch (Throwable t) {
            Toast.makeText(this, "Shizuku tidak tersedia: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
        updateSystemInfo();
    }

    private void updateSystemInfo() {
        boolean adbActive = AdbBridge.isAdbActive();
        if (tvAccessValue != null) {
            if (adbActive) {
                tvAccessValue.setText("adbuser");
                tvAccessValue.setTextColor(Color.parseColor("#00FF88"));
                tvBannerStatus.setText("MODE: ADBUSER (TERHUBUNG)");
            } else {
                tvAccessValue.setText("user");
                tvAccessValue.setTextColor(Color.parseColor("#FF6B6B"));
                tvBannerStatus.setText("MODE: USER (BELUM ADB)");
            }
        }
        File[] folders = modulesDir.listFiles();
        int count = 0;
        if (folders != null) {
            for (File f : folders) {
                if (f.isDirectory()) count++;
            }
        }
        if (tvModuleCountValue != null) {
            tvModuleCountValue.setText(String.valueOf(count));
        }
    }

    private void installModuleZip(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {

            String tempId = "mod_" + System.currentTimeMillis();
            File targetDir = new File(modulesDir, tempId);
            targetDir.mkdirs();

            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File outFile = new File(targetDir, entry.getName());
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        byte[] buffer = new byte[4096];
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
            }

            File installScript = new File(targetDir, "install.sh");
            if (installScript.exists() && AdbBridge.isAdbActive()) {
                new Thread(() -> AdbBridge.exec("sh " + installScript.getAbsolutePath())).start();
            }

            Toast.makeText(this, "Module berhasil dipasang!", Toast.LENGTH_SHORT).show();
            refreshModules();
            updateSystemInfo();
        } catch (Exception e) {
            Toast.makeText(this, "Gagal memasang module: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshModules() {
        moduleListLayout.removeAllViews();
        File[] folders = modulesDir.listFiles();
        if (folders == null || folders.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("Belum ada module terpasang.");
            empty.setTextColor(Color.parseColor("#8B949E"));
            moduleListLayout.addView(empty);
            return;
        }

        for (File modFolder : folders) {
            if (!modFolder.isDirectory()) continue;

            Properties props = new Properties();
            File propFile = new File(modFolder, "module.prop");
            if (propFile.exists()) {
                try (BufferedReader br = new BufferedReader(new FileReader(propFile))) {
                    props.load(br);
                } catch (Exception ignored) {}
            }

            String name = props.getProperty("name", modFolder.getName());
            String version = props.getProperty("version", "v1.0");
            String desc = props.getProperty("description", "Module ADB nanoSU");
            String type = props.getProperty("type", "shell");

            MaterialCardView card = new MaterialCardView(this);
            card.setCardBackgroundColor(Color.parseColor("#161B22"));
            card.setRadius(24f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, 20);
            card.setLayoutParams(lp);

            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(32, 28, 32, 28);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(name + " (" + version + ")");
            tvTitle.setTextSize(16f);
            tvTitle.setTypeface(null, Typeface.BOLD);
            tvTitle.setTextColor(Color.WHITE);
            box.addView(tvTitle);

            TextView tvDesc = new TextView(this);
            tvDesc.setText(desc);
            tvDesc.setTextColor(Color.parseColor("#8B949E"));
            tvDesc.setPadding(0, 8, 0, 16);
            box.addView(tvDesc);

            LinearLayout actionRow = new LinearLayout(this);
            actionRow.setOrientation(LinearLayout.HORIZONTAL);

            SwitchMaterial toggle = new SwitchMaterial(this);
            toggle.setText("Aktifkan");
            toggle.setTextColor(Color.WHITE);
            toggle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            toggle.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!AdbBridge.isAdbActive()) {
                    buttonView.setChecked(false);
                    showAdbActivationDialog();
                    return;
                }
                if ("overlay".equalsIgnoreCase(type)) {
                    if (!Settings.canDrawOverlays(this)) {
                        buttonView.setChecked(false);
                        Toast.makeText(this, "Izinkan 'Tampil di atas aplikasi lain' terlebih dahulu!", Toast.LENGTH_LONG).show();
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                        return;
                    }
                    Intent intent = new Intent(this, OverlayService.class);
                    if (isChecked) {
                        startForegroundService(intent);
                    } else {
                        stopService(intent);
                    }
                } else {
                    File script = new File(modFolder, isChecked ? "service.sh" : "disable.sh");
                    if (script.exists()) {
                        new Thread(() -> AdbBridge.exec("sh " + script.getAbsolutePath())).start();
                    }
                }
            });

            Button btnDel = new Button(this);
            btnDel.setText("Hapus");
            btnDel.setTextColor(Color.parseColor("#FF6B6B"));
            btnDel.setBackgroundColor(Color.TRANSPARENT);
            btnDel.setOnClickListener(v -> {
                deleteRecursive(modFolder);
                refreshModules();
                updateSystemInfo();
            });

            actionRow.addView(toggle);
            actionRow.addView(btnDel);
            box.addView(actionRow);

            card.addView(box);
            moduleListLayout.addView(card);
        }
    }

    private void deleteRecursive(File fileOrDirectory) {
        if (fileOrDirectory.isDirectory()) {
            File[] children = fileOrDirectory.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        fileOrDirectory.delete();
    }
}
