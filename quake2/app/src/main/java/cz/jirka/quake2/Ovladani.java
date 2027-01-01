package cz.jirka.quake2;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Průhledná vrstva nad hrou. Levá část displeje je pohyb, pravá rozhlížení,
 * k tomu tlačítka. Stejný pohled slouží i k rozmístění tlačítek v nastavení.
 */
final class Ovladani extends View {
    private static final String[][] ZBRANE = {
            {"Blaster", "Blaster"}, {"Brokovnice", "Shotgun"}, {"Dvojitá brokovnice", "Super Shotgun"},
            {"Kulomet", "Machinegun"}, {"Rotační kulomet", "Chaingun"}, {"Granáty", "Grenades"},
            {"Granátomet", "Grenade Launcher"}, {"Raketomet", "Rocket Launcher"}, {"HyperBlaster", "HyperBlaster"},
            {"Railgun", "Railgun"}, {"BFG10K", "BFG10K"}};

    static final class Tlacitko {
        final String id;
        final String popisek;
        final int stavy;
        final float vx, vy, vr;     // výchozí: dp od okraje (záporné = od pravého/dolního), poloměr
        float x, y, r;              // skutečné v pixelech
        float zvetseni = 1;
        int prst = -1;
        boolean zapnuto;

        Tlacitko(String id, String popisek, int stavy, float vx, float vy, float vr) {
            this.id = id;
            this.popisek = popisek;
            this.stavy = stavy;
            this.vx = vx;
            this.vy = vy;
            this.vr = vr;
        }
    }

    private static final int R_TLACITKO = 0, R_PAKA = 1, R_POHLED = 2, R_MENU = 3, R_FILM = 4, R_ZBRANE = 5, R_TAH = 6;

    private static final class Prst {
        int role;
        Tlacitko tlacitko;
        float x, y, x0, y0;
    }

    private final List<Tlacitko> tlacitka = new ArrayList<>();
    private final SparseArray<Prst> prsty = new SparseArray<>();
    private final Paint barva = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cara = new Path();
    private final RectF pole = new RectF();
    private final float dp;
    private final Volby volby;
    private final boolean uprava;

    private int stav;
    private boolean vyberZbrane, gamepad, bezi;
    private float pakaX, pakaY;
    private Prst paka;
    Tlacitko vybrane;
    Runnable priVyberu;

    private final Runnable sledovani = new Runnable() {
        @Override
        public void run() {
            if (!bezi) return;
            nastavStav(Jadro.stav());
            postDelayed(this, 40);
        }
    };

    Ovladani(Context c, boolean uprava) {
        super(c);
        this.uprava = uprava;
        volby = new Volby(c);
        dp = getResources().getDisplayMetrics().density;
        int h = Jadro.HRA, m = Jadro.MENU, k = Jadro.KONZOLE;
        pridej("strelba", "", h, -104, -112, 46);
        pridej("strelba2", "", h, 64, 150, 30);
        pridej("skok", "", h, -40, -186, 32);
        pridej("drep", "", h, -196, -52, 28);
        pridej("dalsi", "", h, -40, -270, 26);
        pridej("predchozi", "", h, -104, -270, 26);
        pridej("zbrane", "ZBRANĚ", h, -168, -236, 26);
        pridej("predmet", "DALŠÍ VĚC", h, -290, 32, 22);
        pridej("pouzit", "POUŽÍT VĚC", h, -236, 32, 22);
        pridej("cile", "ÚKOLY", h, -182, 32, 22);
        pridej("ulozit", "ULOŽIT", h, -94, 32, 22);
        pridej("menu", "", h, -38, 32, 22);
        pridej("zpet", "ZPĚT", m | k, 52, 48, 32);
        pridej("klavesnice", "PSÁT", k | Jadro.PSANI, 52, 124, 30);
        pridej("nahrat", "NAHRÁT", m, 52, -48, 28);
        pridej("ok", "OK", m | k, -60, 52, 34);
        pridej("nahoru", "", m, -60, -176, 28);
        pridej("dolu", "", m, -60, -44, 28);
        pridej("vlevo", "", m, -96, -110, 28);
        pridej("vpravo", "", m, -32, -110, 28);
        setHapticFeedbackEnabled(true);
        if (uprava) stav = h;
    }

    private void pridej(String id, String popisek, int stavy, float x, float y, float r) {
        tlacitka.add(new Tlacitko(id, popisek, stavy, x, y, r));
    }

    // ---- spuštění a stav -------------------------------------------------

    void spust() {
        if (bezi || uprava) return;
        bezi = true;
        post(sledovani);
    }

    void zastav() {
        bezi = false;
        pustVse();
    }

    /** Připojený ovladač se právě použil: tlačítka schovat, dokud se hráč nedotkne displeje. */
    void pouzitGamepad() {
        if (!gamepad) {
            gamepad = true;
            pustVse();
            invalidate();
        }
    }

    int stav() {
        return stav;
    }

    private void nastavStav(int novy) {
        if (novy == stav) return;
        if (((novy ^ stav) & (Jadro.HRA | Jadro.MENU | Jadro.KONZOLE | Jadro.FILM)) != 0) {
            pustVse();
            vyberZbrane = false;
        }
        if ((stav & Jadro.PSANI) != 0 && (novy & Jadro.PSANI) == 0) Jadro.psani(false);
        stav = novy;
        invalidate();
    }

    private void pustVse() {
        for (int i = 0; i < prsty.size(); i++) {
            if (prsty.valueAt(i).role == R_FILM) Jadro.klavesa(Jadro.ENTER, false);
        }
        prsty.clear();
        paka = null;
        pakaX = pakaY = 0;
        if (uprava) return;
        Jadro.pohyb(0, 0);
        for (Tlacitko t : tlacitka) {
            if (t.prst >= 0) akce(t, false);
            if (t.zapnuto) Jadro.prikaz("-movedown");
            t.prst = -1;
            t.zapnuto = false;
        }
        invalidate();
    }

    // ---- rozmístění ------------------------------------------------------

    @Override
    protected void onSizeChanged(int w, int h, int sw, int sh) {
        rozmisti();
        if (Build.VERSION.SDK_INT >= 29) {
            // gesto zpět od okraje by jinak bralo tahy na páce
            setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, w, h)));
        }
    }

    void rozmisti() {
        float w = getWidth(), h = getHeight();
        if (w <= 0) return;
        SharedPreferences p = volby.p;
        // na nízkých displejích vše zmenšit, aby se tlačítka nepřekrývala
        float m = dp * Math.min(1.25f, h / dp / 360f);
        float celkem = 0.7f + volby.velikost / 100f * 0.6f;
        for (Tlacitko t : tlacitka) {
            boolean hra = t.stavy == Jadro.HRA;
            t.zvetseni = hra ? p.getFloat(t.id + ".r", 1) : 1;
            t.x = hra && p.contains(t.id + ".x") ? p.getFloat(t.id + ".x", 0) * w : (t.vx < 0 ? w : 0) + t.vx * m;
            t.y = hra && p.contains(t.id + ".y") ? p.getFloat(t.id + ".y", 0) * h : (t.vy < 0 ? h : 0) + t.vy * m;
            t.r = t.vr * m * (hra ? celkem * t.zvetseni : 1);
        }
        invalidate();
    }

    void ulozRozmisteni() {
        SharedPreferences.Editor e = volby.p.edit();
        for (Tlacitko t : tlacitka) {
            if (t.stavy != Jadro.HRA) continue;
            e.putFloat(t.id + ".x", t.x / getWidth()).putFloat(t.id + ".y", t.y / getHeight())
                    .putFloat(t.id + ".r", t.zvetseni);
        }
        e.commit();
    }

    void vychoziRozmisteni() {
        SharedPreferences.Editor e = volby.p.edit();
        for (Tlacitko t : tlacitka) e.remove(t.id + ".x").remove(t.id + ".y").remove(t.id + ".r");
        e.commit();
        vybrane = null;
        rozmisti();
    }

    void zvetsiVybrane(float kolikrat) {
        if (vybrane == null) return;
        float nove = Math.max(0.5f, Math.min(2.5f, vybrane.zvetseni * kolikrat));
        vybrane.r *= nove / vybrane.zvetseni;
        vybrane.zvetseni = nove;
        invalidate();
    }

    private boolean videt(Tlacitko t) {
        return (t.stavy & stav) != 0;
    }

    private Tlacitko najdi(float x, float y) {
        Tlacitko nejblizsi = null;
        float nejmene = 1.25f;      // dotyk kousek vedle se ještě počítá
        for (Tlacitko t : tlacitka) {
            if (!videt(t)) continue;
            float d = (float) Math.hypot(x - t.x, y - t.y) / t.r;
            if (d < nejmene) {
                nejmene = d;
                nejblizsi = t;
            }
        }
        return nejblizsi;
    }

    // ---- dotyky ----------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int i = e.getActionIndex();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!uprava) requestUnbufferedDispatch(e);
                // dál jako další prst
            case MotionEvent.ACTION_POINTER_DOWN:
                dolu(e.getPointerId(i), e.getX(i), e.getY(i));
                break;
            case MotionEvent.ACTION_MOVE:
                for (int j = 0; j < e.getPointerCount(); j++) tah(e.getPointerId(j), e.getX(j), e.getY(j));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                nahoru(e.getPointerId(i), e.getX(i), e.getY(i));
                break;
            case MotionEvent.ACTION_CANCEL:
                pustVse();
                break;
            default:
                break;
        }
        return true;
    }

    private void dolu(int id, float x, float y) {
        if (gamepad) {
            gamepad = false;
            invalidate();
        }
        Prst p = new Prst();
        p.x = p.x0 = x;
        p.y = p.y0 = y;
        prsty.put(id, p);

        if (uprava) {
            p.role = R_TAH;
            p.tlacitko = vybrane = najdi(x, y);
            if (priVyberu != null) priVyberu.run();
            invalidate();
            return;
        }
        if (vyberZbrane) {
            p.role = R_ZBRANE;
            return;
        }
        Tlacitko t = najdi(x, y);
        if (t != null && t.prst < 0) {
            p.role = R_TLACITKO;
            p.tlacitko = t;
            t.prst = id;
            if (volby.vibrace) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            akce(t, true);
            invalidate();
        } else if ((stav & Jadro.MENU) != 0) {
            p.role = R_MENU;
            Jadro.menu(0, x / getWidth(), y / getHeight());
        } else if ((stav & Jadro.FILM) != 0) {
            p.role = R_FILM;
            Jadro.klavesa(Jadro.ENTER, true);
        } else if ((stav & Jadro.HRA) != 0 && x < getWidth() * 0.42f && paka == null) {
            p.role = R_PAKA;
            paka = p;
            invalidate();
        } else {
            p.role = R_POHLED;
        }
    }

    private void tah(int id, float x, float y) {
        Prst p = prsty.get(id);
        if (p == null || (x == p.x && y == p.y)) return;
        float dx = x - p.x, dy = y - p.y;
        p.x = x;
        p.y = y;
        switch (p.role) {
            case R_TLACITKO:
                // při držení střelby jde zároveň mířit
                if (p.tlacitko.id.equals("strelba")) pohled(dx, dy);
                break;
            case R_POHLED:
                if ((stav & Jadro.HRA) != 0) pohled(dx, dy);
                break;
            case R_PAKA:
                posunPaku(p);
                break;
            case R_MENU:
                Jadro.menu(1, x / getWidth(), y / getHeight());
                break;
            case R_TAH:
                if (p.tlacitko != null) {
                    p.tlacitko.x = Math.max(p.tlacitko.r, Math.min(getWidth() - p.tlacitko.r, p.tlacitko.x + dx));
                    p.tlacitko.y = Math.max(p.tlacitko.r, Math.min(getHeight() - p.tlacitko.r, p.tlacitko.y + dy));
                    invalidate();
                }
                break;
            default:
                break;
        }
    }

    private void nahoru(int id, float x, float y) {
        Prst p = prsty.get(id);
        if (p == null) return;
        prsty.remove(id);
        switch (p.role) {
            case R_TLACITKO:
                p.tlacitko.prst = -1;
                akce(p.tlacitko, false);
                invalidate();
                break;
            case R_PAKA:
                paka = null;
                pakaX = pakaY = 0;
                Jadro.pohyb(0, 0);
                invalidate();
                break;
            case R_MENU:
                Jadro.menu(2, x / getWidth(), y / getHeight());
                break;
            case R_FILM:
                Jadro.klavesa(Jadro.ENTER, false);
                break;
            case R_ZBRANE:
                int z = zbranNa(x, y);
                if (z >= 0) Jadro.prikaz("use " + ZBRANE[z][1]);
                vyberZbrane = false;
                invalidate();
                break;
            default:
                break;
        }
    }

    private float dosahPaky() {
        return 58 * dp * (0.7f + volby.velikost / 100f * 0.6f);
    }

    private void posunPaku(Prst p) {
        float dosah = dosahPaky();
        float dx = p.x - p.x0, dy = p.y - p.y0;
        float d = (float) Math.hypot(dx, dy);
        if (d > dosah) {
            // střed jde za prstem, takže obrat zpátky zabere hned
            p.x0 = p.x - dx / d * dosah;
            p.y0 = p.y - dy / d * dosah;
            dx = p.x - p.x0;
            dy = p.y - p.y0;
            d = dosah;
        }
        float sila = d / dosah;
        // malá mrtvá zóna uprostřed a plný běh už kousek před krajem
        float s = Math.max(0, Math.min(1, (sila - 0.12f) / 0.68f));
        pakaX = d > 0 ? dx / d * s : 0;
        pakaY = d > 0 ? -dy / d * s : 0;
        Jadro.pohyb(pakaX, pakaY);
        invalidate();
    }

    private void pohled(float dx, float dy) {
        float stupnu = 0.32f / dp * Volby.nasobek(volby.citlivost);
        Jadro.pohled(-dx * stupnu, dy * stupnu * 0.8f * (volby.obracene ? -1 : 1));
    }

    private void akce(Tlacitko t, boolean dole) {
        switch (t.id) {
            case "strelba":
            case "strelba2":
                Jadro.prikaz(dole ? "+attack" : "-attack");
                break;
            case "skok":
                Jadro.prikaz(dole ? "+moveup" : "-moveup");
                break;
            case "drep":
                // přepínač: puštění prstu nic nemění
                if (dole) {
                    t.zapnuto = !t.zapnuto;
                    Jadro.prikaz(t.zapnuto ? "+movedown" : "-movedown");
                }
                break;
            default:
                if (dole) stisk(t.id);
                break;
        }
    }

    private void stisk(String id) {
        switch (id) {
            case "dalsi": Jadro.prikaz("weapnext"); break;
            case "predchozi": Jadro.prikaz("weapprev"); break;
            case "zbrane": vyberZbrane = true; break;
            case "predmet": Jadro.prikaz("invnext"); break;
            case "pouzit": Jadro.prikaz("invuse"); break;
            case "cile": Jadro.prikaz("help"); break;
            case "ulozit": Jadro.prikaz("save quick"); break;
            case "nahrat": Jadro.prikaz("menu_loadgame"); break;
            case "menu":
            case "zpet": Jadro.stisk(Jadro.ESC); break;
            case "ok": Jadro.stisk(Jadro.ENTER); break;
            case "nahoru": Jadro.stisk(132); break;
            case "dolu": Jadro.stisk(133); break;
            case "vlevo": Jadro.stisk(134); break;
            case "vpravo": Jadro.stisk(135); break;
            case "klavesnice": Jadro.psani(true); break;
            default: break;
        }
    }

    // ---- kreslení --------------------------------------------------------

    @Override
    protected void onDraw(Canvas c) {
        if (gamepad && (stav & Jadro.HRA) != 0) return;
        int plna = 60 + volby.pruhlednost * 195 / 100;

        if ((stav & Jadro.HRA) != 0) {
            float dosah = dosahPaky();
            float x = paka != null ? paka.x0 : 120 * dp, y = paka != null ? paka.y0 : getHeight() - 110 * dp;
            barva.setStyle(Paint.Style.STROKE);
            barva.setStrokeWidth(2 * dp);
            barva.setColor(odstin(paka != null ? plna : plna / 2, 0xFFFFFF));
            c.drawCircle(x, y, dosah, barva);
            barva.setStyle(Paint.Style.FILL);
            barva.setColor(odstin((paka != null ? plna : plna / 2) / 2, 0xFFFFFF));
            c.drawCircle(paka != null ? paka.x : x, paka != null ? paka.y : y, dosah * 0.42f, barva);
        }

        for (Tlacitko t : tlacitka) {
            if (!videt(t)) continue;
            boolean stisknuto = t.prst >= 0 || t.zapnuto || t == vybrane;
            barva.setStyle(Paint.Style.FILL);
            barva.setColor(odstin(plna / (stisknuto ? 1 : 3), stisknuto ? 0xC8641E : 0x101010));
            c.drawCircle(t.x, t.y, t.r, barva);
            barva.setStyle(Paint.Style.STROKE);
            barva.setStrokeWidth(1.5f * dp);
            barva.setColor(odstin(plna, 0xFFFFFF));
            c.drawCircle(t.x, t.y, t.r, barva);
            znak(c, t);
        }

        if ((stav & Jadro.FILM) != 0) {
            barva.setStyle(Paint.Style.FILL);
            barva.setTextAlign(Paint.Align.CENTER);
            barva.setTypeface(Typeface.DEFAULT);
            barva.setTextSize(13 * dp);
            barva.setColor(0x80FFFFFF);
            c.drawText("Pokračuj ťuknutím", getWidth() / 2f, getHeight() - 14 * dp, barva);
        }
        if (vyberZbrane) kresliZbrane(c);
    }

    private static int odstin(int pruhlednost, int rgb) {
        return Math.max(0, Math.min(255, pruhlednost)) << 24 | rgb;
    }

    private void znak(Canvas c, Tlacitko t) {
        float x = t.x, y = t.y, r = t.r * 0.45f;
        barva.setStrokeWidth(Math.max(2 * dp, t.r * 0.08f));
        barva.setStrokeCap(Paint.Cap.ROUND);
        barva.setStrokeJoin(Paint.Join.ROUND);
        cara.rewind();
        switch (t.id) {
            case "strelba":
            case "strelba2":
                c.drawCircle(x, y, r * 0.8f, barva);
                c.drawLine(x - r * 1.25f, y, x - r * 0.4f, y, barva);
                c.drawLine(x + r * 0.4f, y, x + r * 1.25f, y, barva);
                c.drawLine(x, y - r * 1.25f, x, y - r * 0.4f, barva);
                c.drawLine(x, y + r * 0.4f, x, y + r * 1.25f, barva);
                return;
            case "skok":
                sipka(x, y - r * 0.5f, 0, -r);
                sipka(x, y + r * 0.3f, 0, -r);
                break;
            case "drep":
                sipka(x, y - r * 0.1f, 0, r * 0.8f);
                cara.moveTo(x - r, y + r);
                cara.lineTo(x + r, y + r);
                break;
            case "dalsi":
            case "vpravo":
                sipka(x + r * 0.3f, y, r, 0);
                break;
            case "predchozi":
            case "vlevo":
                sipka(x - r * 0.3f, y, -r, 0);
                break;
            case "nahoru":
                sipka(x, y - r * 0.3f, 0, -r);
                break;
            case "dolu":
                sipka(x, y + r * 0.3f, 0, r);
                break;
            case "menu":
                for (int i = -1; i <= 1; i++) {
                    cara.moveTo(x - r, y + i * r * 0.7f);
                    cara.lineTo(x + r, y + i * r * 0.7f);
                }
                break;
            default:
                napis(c, t.popisek, x, y, t.r * 1.7f, t.r * 0.62f);
                return;
        }
        c.drawPath(cara, barva);
    }

    /** Hrot šipky se špičkou ve směru (sx, sy). */
    private void sipka(float x, float y, float sx, float sy) {
        cara.moveTo(x - sx * 0.3f - sy * 0.8f, y - sy * 0.3f + sx * 0.8f);
        cara.lineTo(x + sx * 0.4f, y + sy * 0.4f);
        cara.lineTo(x - sx * 0.3f + sy * 0.8f, y - sy * 0.3f - sx * 0.8f);
    }

    /** Text na střed, po slovech na řádky, zmenšený tak, aby se vešel. */
    private void napis(Canvas c, String text, float x, float y, float sirka, float nejvic) {
        barva.setStyle(Paint.Style.FILL);
        barva.setTextAlign(Paint.Align.CENTER);
        barva.setTypeface(Typeface.DEFAULT_BOLD);
        barva.setTextSize(nejvic);
        String[] radky = text.split(" ");
        float potreba = 0;
        for (String s : radky) potreba = Math.max(potreba, barva.measureText(s));
        float v = Math.min(nejvic, nejvic * sirka / Math.max(1, potreba));
        barva.setTextSize(v);
        for (int i = 0; i < radky.length; i++) {
            c.drawText(radky[i], x, y + v * (0.36f + (i - (radky.length - 1) / 2f) * 1.05f), barva);
        }
    }

    private RectF poleZbrane(int i) {
        float w = getWidth(), h = getHeight(), mezera = 8 * dp;
        float sw = Math.min(150 * dp, (w - 5 * mezera) / 4 - mezera), sh = Math.min(76 * dp, h / 3 - 3 * mezera);
        float x0 = (w - 4 * sw - 3 * mezera) / 2, y0 = (h - 3 * sh - 2 * mezera) / 2;
        pole.set(0, 0, sw, sh);
        pole.offset(x0 + i % 4 * (sw + mezera), y0 + i / 4 * (sh + mezera));
        return pole;
    }

    private int zbranNa(float x, float y) {
        for (int i = 0; i < ZBRANE.length; i++) {
            if (poleZbrane(i).contains(x, y)) return i;
        }
        return -1;
    }

    private void kresliZbrane(Canvas c) {
        c.drawColor(0x90000000);
        for (int i = 0; i < ZBRANE.length; i++) {
            RectF p = poleZbrane(i);
            barva.setStyle(Paint.Style.FILL);
            barva.setColor(0xD0282420);
            c.drawRoundRect(p, 8 * dp, 8 * dp, barva);
            barva.setColor(0xFFFFFFFF);
            napis(c, ZBRANE[i][0], p.centerX(), p.centerY(), p.width() * 0.85f, 17 * dp);
        }
    }
}
