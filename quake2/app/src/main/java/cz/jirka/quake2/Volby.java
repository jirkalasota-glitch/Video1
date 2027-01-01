package cz.jirka.quake2;

import android.content.Context;
import android.content.SharedPreferences;

/** Nastavení ovládání. Hra běží v jiném procesu, proto se ukládá hned na disk. */
final class Volby {
    final SharedPreferences p;
    int citlivost, citlivostGyra, pruhlednost, velikost;
    boolean obracene, gyro, vibrace, vyhlazeni;

    Volby(Context c) {
        p = c.getSharedPreferences("ovladani", Context.MODE_PRIVATE);
        citlivost = p.getInt("citlivost", 50);
        citlivostGyra = p.getInt("citlivostGyra", 50);
        pruhlednost = p.getInt("pruhlednost", 50);
        velikost = p.getInt("velikost", 50);
        obracene = p.getBoolean("obracene", false);
        gyro = p.getBoolean("gyro", false);
        vibrace = p.getBoolean("vibrace", true);
        vyhlazeni = p.getBoolean("vyhlazeni", true);
    }

    void uloz() {
        p.edit().putInt("citlivost", citlivost).putInt("citlivostGyra", citlivostGyra)
                .putInt("pruhlednost", pruhlednost).putInt("velikost", velikost)
                .putBoolean("obracene", obracene).putBoolean("gyro", gyro)
                .putBoolean("vibrace", vibrace).putBoolean("vyhlazeni", vyhlazeni).commit();
    }

    /** Posuvník 0–100 na násobek 0,25–4 s jedničkou uprostřed. */
    static float nasobek(int hodnota) {
        return (float) Math.pow(4, (hodnota - 50) / 50.0);
    }
}
