package cz.jirka.quake2;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Rozmístění tlačítek: přetáhnout prstem, velikost tlačítky dole. */
public final class Uprava extends Activity {
    @Override
    protected void onCreate(Bundle stav) {
        super.onCreate(stav);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(0xFF3A3228);
        final Ovladani o = new Ovladani(this, true);
        f.addView(o);

        LinearLayout stred = new LinearLayout(this);
        stred.setOrientation(LinearLayout.VERTICAL);
        stred.setGravity(Gravity.CENTER);
        TextView napoveda = new TextView(this);
        napoveda.setText("Tlačítka přetáhni prstem.\nVybranému změníš velikost.");
        napoveda.setTextColor(0xFFFFFFFF);
        napoveda.setGravity(Gravity.CENTER);
        stred.addView(napoveda);

        final LinearLayout velikost = new LinearLayout(this);
        velikost.addView(tlacitko("Menší", new Runnable() { public void run() { o.zvetsiVybrane(1 / 1.12f); } }));
        velikost.addView(tlacitko("Větší", new Runnable() { public void run() { o.zvetsiVybrane(1.12f); } }));
        velikost.setVisibility(View.INVISIBLE);
        stred.addView(velikost);
        LinearLayout konec = new LinearLayout(this);
        konec.addView(tlacitko("Výchozí", new Runnable() { public void run() {
            o.vychoziRozmisteni();
            velikost.setVisibility(View.INVISIBLE);
        } }));
        konec.addView(tlacitko("Uložit", new Runnable() { public void run() {
            o.ulozRozmisteni();
            finish();
        } }));
        stred.addView(konec);
        o.priVyberu = new Runnable() { public void run() {
            velikost.setVisibility(o.vybrane != null ? View.VISIBLE : View.INVISIBLE);
        } };
        f.addView(stred, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(f);
    }

    private Button tlacitko(String text, final Runnable co) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { co.run(); } });
        return b;
    }
}
