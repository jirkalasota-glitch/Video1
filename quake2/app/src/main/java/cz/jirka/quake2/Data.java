package cz.jirka.quake2;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Najde ve zdroji data Quake 2 a zkopíruje z nich to, co engine potřebuje. */
final class Data {
    /** Velikost pak0.pak v ukázkové verzi. */
    private static final long DEMO = 49951322L;

    private static final Set<String> SLOZKY = new HashSet<>(Arrays.asList("players", "video", "music",
            "maps", "models", "textures", "env", "pics", "sound", "sprites", "demos"));
    private static final Set<String> PRIPONY = new HashSet<>(Arrays.asList("pcx", "cin", "ogg", "md2", "wal",
            "tga", "png", "jpg", "wav", "bsp", "sp2", "lst", "dm2", "ent", "pal", "skn"));
    private static final Set<String> DATADISKY = new HashSet<>(Arrays.asList("xatrix", "rogue", "ctf", "zaero"));

    interface Prubeh {
        /** Vrací false, když se má kopírování zrušit. */
        boolean hotovo(long bajtu, long celkem);
    }

    static final class Chyba extends IOException {
        Chyba(String zprava) {
            super(zprava);
        }
    }

    private Data() {}

    static boolean jeObraz(String jmeno) {
        return jmeno.toLowerCase(Locale.ROOT).matches(".*\\.(iso|bin|img|zip|exe)");
    }

    static boolean jsou(File koren) {
        return new File(koren, "baseq2/pak0.pak").isFile();
    }

    static String popis(File koren) {
        if (!jsou(koren)) return null;
        boolean demo = new File(koren, "baseq2/pak0.pak").length() == DEMO;
        boolean zaplata = new File(koren, "baseq2/pak1.pak").isFile();
        String[] hudba = new File(koren, "baseq2/music").list();
        return (demo ? "ukázková verze" : "plná verze") + (zaplata ? ", záplata" : "")
                + (hudba != null && hudba.length > 0 ? ", hudba" : "");
    }

    /** Vybere soubory ke kopírování: cílová cesta pod baseq2/ a k ní zdroj. Nenajde-li nic, vrátí prázdnou mapu. */
    static Map<String, Zdroj.Soubor> vyber(List<Zdroj.Soubor> seznam, boolean doplnit) throws Chyba {
        String nejlepsi = null;
        long body = -1;
        boolean datadisk = false, enhanced = false;
        for (Zdroj.Soubor s : seznam) {
            String jmeno = s.jmeno().toLowerCase(Locale.ROOT);
            boolean hlavni = jmeno.equals("pak0.pak");
            if (!hlavni && !(doplnit && jmeno.matches("pak\\d\\.pak"))) continue;
            String slozka = s.cesta.substring(0, s.cesta.length() - s.jmeno().length());
            String nazev = posledni(slozka);
            if (DATADISKY.contains(nazev)) {
                datadisk = true;
                continue;
            }
            if (jeEnhanced(s.cesta)) {
                // data remasteru jsou pro jiný engine, původní hra bývá vedle ve složce baseq2
                enhanced = true;
                continue;
            }
            long b = s.velikost + (hlavni ? 1L << 42 : 0) + (nazev.equals("baseq2") ? 1L << 41 : 0);
            if (b > body) {
                body = b;
                nejlepsi = slozka;
            }
        }
        Map<String, Zdroj.Soubor> plan = new LinkedHashMap<>();
        if (nejlepsi == null) {
            if (enhanced) {
                throw new Chyba("Tohle jsou jen data vylepšené verze (složka rerelease) a ta tahle aplikace neumí. "
                        + "Vyber celou složku s hrou Quake 2, ve které je vedle rerelease i původní složka baseq2.");
            }
            if (datadisk) {
                throw new Chyba("Tohle je jen datadisk. Nejdřív je potřeba základní hra (složka baseq2).");
            }
            return plan;
        }

        String nad = nejlepsi.isEmpty() ? null
                : nejlepsi.substring(0, nejlepsi.lastIndexOf('/', nejlepsi.length() - 2) + 1);
        for (Zdroj.Soubor s : seznam) {
            String cesta = s.cesta.toLowerCase(Locale.ROOT);
            if (s.cesta.startsWith(nejlepsi)) {
                String cil = cesta.substring(nejlepsi.length());
                if (cil.contains("..")) continue;
                int lomitko = cil.indexOf('/');
                String pripona = cil.substring(cil.lastIndexOf('.') + 1);
                if (lomitko < 0 ? cil.matches("pak\\d+\\.pak|.+\\.pk3|maps\\.lst")
                        : SLOZKY.contains(cil.substring(0, lomitko)) && PRIPONY.contains(pripona)) {
                    plan.put(cil, s);
                }
            } else if (nad != null && cesta.startsWith(nad.toLowerCase(Locale.ROOT) + "music/")
                    && cesta.endsWith(".ogg") && !plan.containsKey("music/" + s.jmeno().toLowerCase(Locale.ROOT))) {
                // vydání z GOG má hudbu vedle složky baseq2
                plan.put("music/" + s.jmeno().toLowerCase(Locale.ROOT), s);
            }
        }

        // Quake II Enhanced: původní data hudbu mít nemusí, vylepšená ji má jako track02.ogg a dál
        boolean hudba = false;
        for (String cil : plan.keySet()) hudba |= cil.startsWith("music/");
        if (!hudba) {
            for (Zdroj.Soubor s : seznam) {
                String cesta = s.cesta.toLowerCase(Locale.ROOT);
                if (jeEnhanced(cesta) && cesta.matches(".*/baseq2/music/track\\d\\d\\.ogg")) {
                    plan.put("music/" + s.jmeno().toLowerCase(Locale.ROOT), s);
                }
            }
        }
        return plan;
    }

    private static boolean jeEnhanced(String cesta) {
        return ("/" + cesta.toLowerCase(Locale.ROOT)).contains("/rerelease/");
    }

    private static String posledni(String slozka) {
        String s = slozka.toLowerCase(Locale.ROOT);
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.substring(s.lastIndexOf('/') + 1);
    }

    static void kopiruj(Zdroj zdroj, Map<String, Zdroj.Soubor> plan, File koren, Prubeh prubeh) throws IOException {
        long celkem = 0, hotovo = 0;
        for (Zdroj.Soubor s : plan.values()) celkem += Math.max(0, s.velikost);
        File cil = new File(koren, "baseq2");
        if (!cil.isDirectory() && !cil.mkdirs()) throw new Chyba("Nejde vytvořit složka pro hru.");
        if (koren.getUsableSpace() < celkem + (20L << 20)) {
            throw new Chyba("V telefonu je málo místa. Hra potřebuje " + (celkem >> 20) + " MB.");
        }

        // pak0.pak až nakonec: dokud není celý, hra se nepovažuje za načtenou
        List<String> poradi = new ArrayList<>(plan.keySet());
        Collections.sort(poradi);
        if (poradi.remove("pak0.pak")) poradi.add("pak0.pak");

        byte[] blok = new byte[1 << 18];
        for (String jmeno : poradi) {
            Zdroj.Soubor s = plan.get(jmeno);
            File kam = new File(cil, jmeno), cast = new File(cil, jmeno + ".cast");
            File slozka = kam.getParentFile();
            if (!slozka.isDirectory() && !slozka.mkdirs()) throw new Chyba("Nejde vytvořit složka " + slozka.getName());
            boolean ok = false;
            try (InputStream in = zdroj.otevri(s); FileOutputStream out = new FileOutputStream(cast)) {
                long zapsano = 0;
                for (int n; (n = in.read(blok)) > 0; ) {
                    out.write(blok, 0, n);
                    zapsano += n;
                    hotovo += n;
                    if (!prubeh.hotovo(hotovo, celkem)) throw new Chyba("Načítání bylo zrušeno.");
                }
                if (s.velikost >= 0 && zapsano != s.velikost) {
                    throw new Chyba("Soubor " + s.jmeno() + " se nepodařilo přečíst celý.");
                }
                ok = true;
            } finally {
                if (!ok) cast.delete();
            }
            if (jmeno.endsWith(".pak")) over(cast, s.jmeno());
            if (!cast.renameTo(kam)) throw new Chyba("Nejde uložit " + jmeno);
        }
    }

    /** Hlavička PAK: značka, začátek a délka adresáře. Useknutý soubor má adresář mimo. */
    private static void over(File pak, String jmeno) throws IOException {
        byte[] h = new byte[12];
        int n;
        try (FileInputStream in = new FileInputStream(pak)) {
            n = in.read(h);
        }
        long kde = cislo(h, 4), kolik = cislo(h, 8);
        if (n != 12 || h[0] != 'P' || h[1] != 'A' || h[2] != 'C' || h[3] != 'K' || kde + kolik > pak.length()) {
            pak.delete();
            throw new Chyba("Soubor " + jmeno + " je poškozený nebo neúplný.");
        }
    }

    private static long cislo(byte[] b, int i) {
        return (b[i] & 255) | (b[i + 1] & 255) << 8 | (b[i + 2] & 255) << 16 | (b[i + 3] & 255L) << 24;
    }
}
