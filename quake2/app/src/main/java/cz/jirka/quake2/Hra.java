package cz.jirka.quake2;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.WindowManager;
import android.widget.RelativeLayout;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Samotná hra. Běží ve vlastním procesu, aby se engine dal kdykoli čistě ukončit. */
public final class Hra extends SDLActivity implements SensorEventListener {
    static final String SLOZKA_ULOZENE = "ulozene";

    private Ovladani ovladani;
    private Volby volby;
    private SensorManager senzory;
    private Sensor gyro;
    private long posledniGyro;

    static File koren(Context c) {
        File f = c.getExternalFilesDir(null);
        return f != null ? f : c.getFilesDir();
    }

    @Override
    protected String[] getLibraries() {
        return new String[]{"SDL3", "main"};
    }

    @Override
    protected String[] getArguments() {
        DisplayMetrics m = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(m);
        int vyska = Math.min(m.widthPixels, m.heightPixels);
        // menu Quake 2 má 240 řádků: přes celou výšku, ať se do něj dá trefit prstem
        float menu = Math.max(1, (int) (vyska / 130f) / 2f);
        float hud = Math.max(1, (int) (vyska / 170f) / 2f);

        List<String> a = new ArrayList<>(Arrays.asList("-datadir", koren(this).getPath(), "-cfgdir", SLOZKA_ULOZENE));
        nastav(a, "vid_renderer", "gles3");
        nastav(a, "vid_fullscreen", "2");
        nastav(a, "r_mode", "-2");
        nastav(a, "r_menuscale", String.valueOf(menu));
        nastav(a, "r_hudscale", String.valueOf(hud));
        nastav(a, "r_consolescale", String.valueOf(hud));
        nastav(a, "crosshair_scale", String.valueOf(hud));
        nastav(a, "r_msaa_samples", volby.vyhlazeni ? "4" : "0");
        nastav(a, "busywait", "0");
        return a.toArray(new String[0]);
    }

    private static void nastav(List<String> a, String jmeno, String hodnota) {
        Collections.addAll(a, "+set", jmeno, hodnota);
    }

    @Override
    protected void onCreate(Bundle stav) {
        volby = new Volby(this);
        super.onCreate(stav);
        if (mLayout == null) return;        // SDL se nepodařilo načíst a samo ukázalo chybu
        Jadro.prostredi(koren(this).getPath());
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams p = getWindow().getAttributes();
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(p);
        }
        ovladani = new Ovladani(this, false);
        mLayout.addView(ovladani, new RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT));
        senzory = (SensorManager) getSystemService(SENSOR_SERVICE);
        gyro = volby.gyro && senzory != null ? senzory.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ovladani != null) ovladani.spust();
        posledniGyro = 0;
        if (gyro != null) senzory.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override
    protected void onPause() {
        if (gyro != null) senzory.unregisterListener(this);
        if (ovladani != null) {
            ovladani.zastav();
            Jadro.pozadi();
        }
        super.onPause();
    }

    /** Otočení řídí manifest (vždy na šířku), SDL do něj nemá zasahovat. */
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {}

    @Override
    public void onBackPressed() {
        Jadro.stisk(Jadro.ESC);
    }

    private static boolean jeGamepad(int zdroj) {
        return (zdroj & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (zdroj & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean gamepad = jeGamepad(e.getSource());
        if (gamepad && ovladani != null) ovladani.pouzitGamepad();
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && !gamepad) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) onBackPressed();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (ovladani != null && jeGamepad(e.getSource())
                && Math.abs(e.getAxisValue(MotionEvent.AXIS_X)) + Math.abs(e.getAxisValue(MotionEvent.AXIS_Y))
                + Math.abs(e.getAxisValue(MotionEvent.AXIS_Z)) + Math.abs(e.getAxisValue(MotionEvent.AXIS_RZ)) > 0.5f) {
            ovladani.pouzitGamepad();
        }
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        long predtim = posledniGyro;
        posledniGyro = e.timestamp;
        if (predtim == 0 || ovladani == null || (ovladani.stav() & Jadro.HRA) == 0) return;
        float s = Math.min(0.1f, (e.timestamp - predtim) * 1e-9f);
        int otoceni = getWindowManager().getDefaultDisplay().getRotation();
        // osy telefonu → osy displeje na šířku
        float doprava, nahoru;
        switch (otoceni) {
            case Surface.ROTATION_90: doprava = -e.values[1]; nahoru = e.values[0]; break;
            case Surface.ROTATION_270: doprava = e.values[1]; nahoru = -e.values[0]; break;
            case Surface.ROTATION_180: doprava = -e.values[0]; nahoru = -e.values[1]; break;
            default: doprava = e.values[0]; nahoru = e.values[1]; break;
        }
        float k = (float) Math.toDegrees(s) * Volby.nasobek(volby.citlivostGyra);
        Jadro.pohled(nahoru * k, -doprava * k);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int presnost) {}
}
