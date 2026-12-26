package com.dinbilgievi.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.hardware.*;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import android.os.Bundle;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.InputStream;
import java.util.Scanner;

public class MainActivity extends Activity implements SensorEventListener {
    private WebView web;
    private SensorManager sensors;
    private Sensor compass;
    private GeolocationPermissions.Callback geo;
    private String origin;
    private long last;
    private TextToSpeech tts;
    private volatile boolean voiceReady;
    private LinearLayout gate;
    private boolean asked, blocked;

    private boolean hasLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void askLocation() {
        asked = true;
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION}, 2);
    }

    private android.media.MediaPlayer player;
    private boolean voiceAsked;

    private void checkVoice() {
        voiceReady = tts.setLanguage(new Locale("tr", "TR")) >= TextToSpeech.LANG_AVAILABLE;
    }

    // Once assets/sesler/1.mp3 ... 29.mp3 kaydi, yoksa telefonun Turkce sesi
    private void playLetter(int number, String name) {
        if (player != null) { player.release(); player = null; }
        try (android.content.res.AssetFileDescriptor f = getAssets().openFd("sesler/" + number + ".mp3")) {
            player = new android.media.MediaPlayer();
            player.setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength());
            player.prepare();
            player.start();
            return;
        } catch (java.io.IOException e) {
            // kayit yok
        }
        if (voiceReady && tts.speak(name, TextToSpeech.QUEUE_FLUSH, null, "harf") == TextToSpeech.SUCCESS) return;
        if (voiceAsked) return;
        voiceAsked = true;
        new android.app.AlertDialog.Builder(this)
                .setMessage("Harfleri sesli duymak için telefonda Türkçe konuşma sesi gerekiyor.")
                .setPositiveButton("Ses ayarlarını aç", (d, w) -> {
                    try {
                        startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
                    } catch (android.content.ActivityNotFoundException e) {
                        startActivity(new Intent(Settings.ACTION_SETTINGS));
                    }
                })
                .setNegativeButton("Kapat", null)
                .show();
    }

    private void updateGate() {
        gate.setVisibility(asked && !hasLocation() ? View.VISIBLE : View.GONE);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        compass = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        web = new WebView(this);
        web.setBackgroundColor(0xff0b2a22);
        FrameLayout root = new FrameLayout(this);
        root.addView(web);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.VERTICAL);
        gate.setGravity(Gravity.CENTER);
        gate.setBackgroundColor(0xff0b2a22);
        gate.setClickable(true);
        gate.setPadding(48, 48, 48, 48);
        TextView gateText = new TextView(this);
        gateText.setText("Uygulamayı kullanmak için konum izni vermelisin.\nKonum, namaz vakti ve kıble için kullanılır.");
        gateText.setTextColor(0xffffffff);
        gateText.setTextSize(20);
        gateText.setGravity(Gravity.CENTER);
        Button allow = new Button(this);
        allow.setText("Konuma izin ver");
        allow.setOnClickListener(v -> {
            if (blocked) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            } else {
                askLocation();
            }
        });
        gate.addView(gateText);
        gate.addView(allow);
        gate.setVisibility(View.GONE);
        root.addView(gate);
        setContentView(root);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                checkVoice();
            }
        });
        // Logo animasyonu bittikten sonra konum iznini iste
        root.postDelayed(() -> {
            if (!hasLocation()) askLocation();
            asked = true;
            updateGate();
        }, 2800);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setGeolocationEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) {
                if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    c.invoke(o, true, false);
                } else {
                    origin = o; geo = c;
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                }
            }
        });
        try (InputStream in = getAssets().open("index.html");
             Scanner text = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
            web.loadDataWithBaseURL("https://appassets.androidplatform.net/", text.next(), "text/html", "UTF-8", null);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    public class Bridge {
        @JavascriptInterface public void speak(String t) {
            if (voiceReady) tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "harf");
        }
        @JavascriptInterface public void letter(int number, String name) {
            runOnUiThread(() -> playLetter(number, name));
        }
        @JavascriptInterface public boolean hasCompass() { return compass != null; }
        @JavascriptInterface public float declination(double lat, double lon) {
            return new GeomagneticField((float) lat, (float) lon, 0, System.currentTimeMillis()).getDeclination();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == 2) {
            // Bos sonuc: istek yarida kesildi, kalici ret sayilmaz
            blocked = r.length > 0 && !hasLocation()
                    && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION);
            updateGate();
            return;
        }
        if (geo == null) return;
        geo.invoke(origin, checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED, false);
        geo = null;
    }

    @Override protected void onResume() {
        super.onResume();
        web.onResume();
        updateGate();
        if (tts != null) checkVoice();
        if (compass != null) sensors.registerListener(this, compass, SensorManager.SENSOR_DELAY_UI);
    }

    @Override protected void onPause() {
        sensors.unregisterListener(this);
        web.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (player != null) player.release();
        tts.shutdown();
        super.onDestroy();
    }

    @Override public void onSensorChanged(SensorEvent e) {
        long now = System.currentTimeMillis();
        if (now - last < 60) return;
        last = now;
        float[] m = new float[9], o = new float[3];
        SensorManager.getRotationMatrixFromVector(m, e.values);
        SensorManager.getOrientation(m, o);
        double heading = (Math.toDegrees(o[0]) + 360) % 360;
        web.evaluateJavascript("window.setHeading&&window.setHeading(" + heading + ")", null);
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.goBack&&window.goBack()", handled -> {
            if (!"true".equals(handled)) finish();
        });
    }
}
