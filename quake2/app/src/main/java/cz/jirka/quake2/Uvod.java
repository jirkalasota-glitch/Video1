package cz.jirka.quake2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/** Úvodní obrazovka: načtení hry z telefonu, spuštění a nastavení ovládání. */
public final class Uvod extends Activity {
    private static final int SLOZKA = 1, SOUBORY = 2;

    private TextView stavHry, prubehText;
    private ProgressBar prubeh;
    private Button hrat, zrusit;
    private LinearLayout nacitani, vyber;
    private Volby volby;
    private volatile boolean kopiruje, zruseno;

    @Override
    protected void onCreate(Bundle stav) {
        super.onCreate(stav);
        if (!isTaskRoot() && Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            // ikona by otevřela druhý úvod nad rozehranou hrou: zavřít ho a vrátit se k ní
            finish();
            return;
        }
        volby = new Volby(this);
        setContentView(obsah());
        obnov();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ukazChybuHry();
    }

    @Override
    protected void onPause() {
        if (volby != null) volby.uloz();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        zruseno = true;
        super.onDestroy();
    }

    // ---- obrazovka -------------------------------------------------------

    private int dp(float n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private View obsah() {
        final ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setClipToPadding(false);
        LinearLayout l = svisle();
        l.setPadding(dp(20), dp(20), dp(20), dp(28));
        s.addView(l);
        s.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                        i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
                return i;
            }
        });

        TextView nadpis = text("Quake II", 30);
        nadpis.setTextColor(0xFFE8873C);
        l.addView(nadpis);
        stavHry = text("", 15);
        l.addView(stavHry);
        hrat = tlacitko("HRÁT", new Runnable() { public void run() { spustHru(); } });
        hrat.setTextSize(20);
        hrat.setMinHeight(dp(64));
        l.addView(hrat);

        nacitani = svisle();
        prubehText = text("", 15);
        nacitani.addView(prubehText);
        prubeh = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prubeh.setMax(1000);
        nacitani.addView(prubeh);
        zrusit = tlacitko("Zrušit", new Runnable() { public void run() { zruseno = true; } });
        nacitani.addView(zrusit);
        nacitani.setVisibility(View.GONE);
        l.addView(nacitani);

        vyber = svisle();
        vyber.addView(podnadpis("Kde máš hru"));
        vyber.addView(text("Vyber složku, ve které je hra nebo instalační soubory. Aplikace si v ní soubory najde "
                + "sama i v podsložkách. Poznáš je podle souboru pak0.pak ve složce baseq2.", 15));
        vyber.addView(tlacitko("Vybrat složku s hrou", new Runnable() { public void run() { vyberSlozku(); } }));
        vyber.addView(tlacitko("Vybrat soubor (ISO, BIN, ZIP, PAK)", new Runnable() { public void run() { vyberSoubory(); } }));
        vyber.addView(text("Android nedovolí vybrat přímo složku Stažené (Download) ani celé úložiště. Máš-li hru tam, "
                + "přesuň ji do vlastní složky, třeba Quake2, nebo vyber přímo soubor.", 13));
        l.addView(vyber);

        l.addView(podnadpis("Ovládání"));
        l.addView(text("Citlivost rozhlížení", 15));
        l.addView(posuvnik(volby.citlivost, new Hodnota() { public void nastav(int h) { volby.citlivost = h; } }));
        l.addView(text("Velikost tlačítek", 15));
        l.addView(posuvnik(volby.velikost, new Hodnota() { public void nastav(int h) { volby.velikost = h; } }));
        l.addView(text("Viditelnost tlačítek", 15));
        l.addView(posuvnik(volby.pruhlednost, new Hodnota() { public void nastav(int h) { volby.pruhlednost = h; } }));
        l.addView(prepinac("Obrácené rozhlížení nahoru a dolů", volby.obracene,
                new Zapnuto() { public void nastav(boolean a) { volby.obracene = a; } }));
        l.addView(prepinac("Vibrace tlačítek", volby.vibrace,
                new Zapnuto() { public void nastav(boolean a) { volby.vibrace = a; } }));
        l.addView(prepinac("Mířit nakláněním telefonu (gyroskop)", volby.gyro,
                new Zapnuto() { public void nastav(boolean a) { volby.gyro = a; } }));
        l.addView(text("Citlivost naklánění", 15));
        l.addView(posuvnik(volby.citlivostGyra, new Hodnota() { public void nastav(int h) { volby.citlivostGyra = h; } }));
        l.addView(tlacitko("Rozmístit tlačítka", new Runnable() { public void run() {
            volby.uloz();
            startActivity(new Intent(Uvod.this, Uprava.class));
        } }));

        l.addView(podnadpis("Obraz"));
        l.addView(prepinac("Vyhlazování hran (vypni, když se hra seká)", volby.vyhlazeni,
                new Zapnuto() { public void nastav(boolean a) { volby.vyhlazeni = a; } }));

        l.addView(text("Engine Yamagi Quake II, licence GNU GPL 2. Data hry nejsou součástí aplikace.", 12));
        return s;
    }

    private interface Hodnota { void nastav(int h); }
    private interface Zapnuto { void nastav(boolean a); }

    private LinearLayout svisle() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String t, float velikost) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(velikost);
        v.setPadding(0, dp(6), 0, dp(4));
        return v;
    }

    private TextView podnadpis(String t) {
        TextView v = text(t, 20);
        v.setPadding(0, dp(24), 0, dp(4));
        return v;
    }

    private Button tlacitko(String t, final Runnable co) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(52));
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { co.run(); } });
        return b;
    }

    private SeekBar posuvnik(int hodnota, final Hodnota h) {
        SeekBar b = new SeekBar(this);
        b.setMax(100);
        b.setProgress(hodnota);
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean uzivatel) { h.nastav(p); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        return b;
    }

    private CheckBox prepinac(String t, boolean zapnuto, final Zapnuto z) {
        CheckBox c = new CheckBox(this);
        c.setText(t);
        c.setTextSize(15);
        c.setMinHeight(dp(48));
        c.setChecked(zapnuto);
        c.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean a) { z.nastav(a); }
        });
        return c;
    }

    private void obnov() {
        String popis = Data.popis(Hra.koren(this));
        stavHry.setText(popis == null ? "Hra zatím není načtená. Níže ukaž, kde ji v telefonu máš."
                : "Hra je načtená: " + popis + ".");
        hrat.setEnabled(popis != null && !kopiruje);
        nacitani.setVisibility(kopiruje ? View.VISIBLE : View.GONE);
        vyber.setVisibility(kopiruje ? View.GONE : View.VISIBLE);
    }

    private void hlaska(String nadpis, String text) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this).setTitle(nadpis).setMessage(text).setPositiveButton("OK", null).show();
    }

    // ---- spuštění hry ----------------------------------------------------

    private void spustHru() {
        volby.uloz();
        pripravNastaveni(Hra.koren(this));
        startActivity(new Intent(this, Hra.class));
    }

    /** Výchozí nastavení a tlačítka ovladače. Co už hráč má, se nepřepisuje. */
    private void pripravNastaveni(File koren) {
        File slozka = new File(koren, Hra.SLOZKA_ULOZENE + "/baseq2");
        slozka.mkdirs();
        for (String jmeno : new String[]{"yq2.cfg", "config.cfg"}) {
            File f = new File(slozka, jmeno);
            if (f.exists()) continue;
            try (InputStream in = getAssets().open(jmeno); FileOutputStream out = new FileOutputStream(f)) {
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            } catch (IOException e) {
                f.delete();     // bez výchozího nastavení jde hrát taky
            }
        }
    }

    private void ukazChybuHry() {
        File f = new File(Hra.koren(this), "chyba.txt");
        if (!f.exists()) return;
        String t;
        try (Scanner s = new Scanner(f, "UTF-8").useDelimiter("\\A")) {
            t = s.hasNext() ? s.next().trim() : "";
        } catch (IOException e) {
            t = "";
        }
        f.delete();
        hlaska("Hra skončila chybou", t.isEmpty() ? "Neznámá chyba" : t);
    }

    // ---- načtení hry z telefonu --------------------------------------------

    private void vyberSlozku() {
        otevri(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), SLOZKA);
    }

    private void vyberSoubory() {
        otevri(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), SOUBORY);
    }

    private void otevri(Intent i, int kod) {
        try {
            startActivityForResult(i, kod);
        } catch (ActivityNotFoundException e) {
            hlaska("Výběr nejde otevřít", "V telefonu chybí systémová aplikace Soubory.");
        }
    }

    @Override
    protected void onActivityResult(int kod, int vysledek, Intent data) {
        super.onActivityResult(kod, vysledek, data);
        if (vysledek != RESULT_OK || data == null || kopiruje) return;
        final List<Uri> vybrane = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) vybrane.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) {
            vybrane.add(data.getData());
        }
        if (vybrane.isEmpty()) return;
        final boolean strom = kod == SLOZKA;
        kopiruje = true;
        zruseno = false;
        prubehText.setText("Hledám soubory hry…");
        prubeh.setIndeterminate(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        obnov();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String chyba = null;
                try {
                    nacti(strom ? Slozka.strom(getContentResolver(), vybrane.get(0))
                            : Slozka.vyber(getContentResolver(), vybrane));
                } catch (IOException | RuntimeException e) {
                    chyba = e instanceof Data.Chyba ? e.getMessage() : "Načtení selhalo: " + e;
                }
                final String zprava = chyba;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        kopiruje = false;
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        obnov();
                        if (zprava == null) hlaska("Hotovo", "Hra je načtená. Původní soubory už nejsou potřeba.");
                        else if (!zruseno) hlaska("Hru se nepodařilo načíst", zprava);
                    }
                });
            }
        }, "nacitani").start();
    }

    private void nacti(Slozka slozka) throws IOException {
        File koren = Hra.koren(this);
        boolean doplnit = Data.jsou(koren);
        Map<String, Zdroj.Soubor> plan = Data.vyber(slozka.seznam(), false);
        if (!plan.isEmpty()) {
            Data.kopiruj(slozka, plan, koren, ukazatel());
            return;
        }

        Exception posledni = null;
        for (Zdroj.Soubor s : slozka.seznam()) {
            if (!Data.jeObraz(s.jmeno())) continue;
            File docasny = new File(getCacheDir(), "obraz.tmp");
            try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor((Uri) s.odkaz, "r");
                 Zdroj z = obraz(s, fd, slozka, docasny)) {
                plan = Data.vyber(z.seznam(), doplnit);
                if (plan.isEmpty()) continue;
                Data.kopiruj(z, plan, koren, ukazatel());
                return;
            } catch (Data.Chyba e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                posledni = e;       // tenhle soubor to není, zkusit další
            } finally {
                docasny.delete();
            }
        }

        plan = Data.vyber(slozka.seznam(), doplnit);
        if (!plan.isEmpty()) {
            Data.kopiruj(slozka, plan, koren, ukazatel());
            return;
        }
        boolean exe = false;
        for (Zdroj.Soubor s : slozka.seznam()) exe |= s.jmeno().toLowerCase().endsWith(".exe");
        throw new Data.Chyba("Soubor pak0.pak tu není. Vyber složku, která obsahuje baseq2, nebo obraz CD."
                + (exe ? "\n\nInstalátor EXE (například z GOG) v telefonu rozbalit nejde. Nainstaluj hru na PC "
                + "a do telefonu zkopíruj složku baseq2." : "")
                + (posledni != null && !exe ? "\n\nPodrobnosti: " + posledni.getMessage() : ""));
    }

    private Zdroj obraz(Zdroj.Soubor s, ParcelFileDescriptor fd, Slozka slozka, File docasny) throws IOException {
        boolean zip = s.jmeno().toLowerCase().matches(".*\\.(zip|exe)");
        try {
            if (zip) return new Zip(new File("/proc/self/fd/" + fd.getFd()));
            return new Iso(new FileInputStream(fd.getFileDescriptor()).getChannel());
        } catch (IOException | RuntimeException e) {
            // některá úložiště neumí náhodný přístup: zkusit přes dočasnou kopii
            if (s.velikost <= 0 || s.jmeno().toLowerCase().endsWith(".exe") && s.velikost > 100L << 20
                    || getCacheDir().getUsableSpace() < s.velikost * 2) throw e;
            try (InputStream in = slozka.otevri(s); FileOutputStream out = new FileOutputStream(docasny)) {
                byte[] b = new byte[1 << 18];
                for (int n; (n = in.read(b)) > 0; ) {
                    if (zruseno) throw new Data.Chyba("Načítání bylo zrušeno.");
                    out.write(b, 0, n);
                }
            }
            return zip ? new Zip(docasny) : new Iso(new FileInputStream(docasny).getChannel());
        }
    }

    private Data.Prubeh ukazatel() {
        return new Data.Prubeh() {
            long naposled;

            @Override
            public boolean hotovo(final long bajtu, final long celkem) {
                long ted = System.currentTimeMillis();
                if (ted - naposled > 100) {
                    naposled = ted;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            prubeh.setIndeterminate(false);
                            prubeh.setProgress((int) (1000 * bajtu / Math.max(1, celkem)));
                            prubehText.setText("Kopíruji hru: " + (bajtu >> 20) + " z " + (celkem >> 20) + " MB");
                        }
                    });
                }
                return !zruseno;
            }
        };
    }
}
