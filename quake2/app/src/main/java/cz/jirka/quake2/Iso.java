package cz.jirka.quake2;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Čte soubory z obrazu CD (ISO 9660), i ze surového BIN se sektory 2352 B. */
final class Iso implements Zdroj {
    private static final int SEKTOR = 2048;

    private final FileChannel kanal;
    private final int krok;
    private final int posun;

    Iso(FileChannel kanal) throws IOException {
        this.kanal = kanal;
        int[][] druhy = {{2048, 0}, {2352, 16}, {2352, 24}, {2336, 8}};
        for (int[] d : druhy) {
            ByteBuffer b = ByteBuffer.allocate(6);
            if (precti(b, 16L * d[0] + d[1]) == 6
                    && new String(b.array(), 1, 5, "US-ASCII").equals("CD001")) {
                krok = d[0];
                posun = d[1];
                return;
            }
        }
        throw new IOException("Soubor není obraz CD.");
    }

    private int precti(ByteBuffer b, long pozice) throws IOException {
        int celkem = 0;
        while (b.hasRemaining()) {
            int n = kanal.read(b, pozice + celkem);
            if (n <= 0) break;
            celkem += n;
        }
        return celkem;
    }

    private byte[] data(long sektor, int delka) throws IOException {
        byte[] vysledek = new byte[delka];
        for (int hotovo = 0; hotovo < delka; hotovo += SEKTOR, sektor++) {
            int n = Math.min(SEKTOR, delka - hotovo);
            if (precti(ByteBuffer.wrap(vysledek, hotovo, n), sektor * krok + posun) != n) {
                throw new EOFException("Obraz CD je neúplný.");
            }
        }
        return vysledek;
    }

    private static long cislo(byte[] b, int i) {
        return (b[i] & 255) | (b[i + 1] & 255) << 8 | (b[i + 2] & 255) << 16 | (b[i + 3] & 255L) << 24;
    }

    @Override
    public List<Soubor> seznam() throws IOException {
        List<Soubor> vysledek = new ArrayList<>();
        byte[] popis = data(16, SEKTOR);
        projdi("", cislo(popis, 156 + 2), cislo(popis, 156 + 10), vysledek, new HashSet<Long>(), 0);
        return vysledek;
    }

    private void projdi(String cesta, long sektor, long delka, List<Soubor> kam, Set<Long> byl, int hloubka)
            throws IOException {
        if (hloubka > 12 || delka > 4 << 20 || !byl.add(sektor)) return;
        byte[] d = data(sektor, (int) delka);
        int i = 0;
        while (i < d.length) {
            int n = d[i] & 255;
            if (n == 0) {
                i = (i / SEKTOR + 1) * SEKTOR;
                continue;
            }
            if (i + n > d.length || n < 34) break;
            int znaku = d[i + 32] & 255;
            if (33 + znaku <= n && !(znaku == 1 && d[i + 33] <= 1)) {
                String jmeno = new String(d, i + 33, znaku, "ISO-8859-1");
                int strednik = jmeno.indexOf(';');
                if (strednik >= 0) jmeno = jmeno.substring(0, strednik);
                if (jmeno.endsWith(".")) jmeno = jmeno.substring(0, jmeno.length() - 1);
                long kde = cislo(d, i + 2), velikost = cislo(d, i + 10);
                if ((d[i + 25] & 2) != 0) {
                    projdi(cesta + jmeno + "/", kde, velikost, kam, byl, hloubka + 1);
                } else {
                    kam.add(new Soubor(cesta + jmeno, velikost, kde));
                }
            }
            i += n;
        }
    }

    @Override
    public InputStream otevri(final Soubor s) {
        return new InputStream() {
            long sektor = (Long) s.odkaz;
            long zbyva = s.velikost;
            byte[] blok = new byte[0];
            int i;

            private boolean dalsi() throws IOException {
                if (i < blok.length) return true;
                if (zbyva <= 0) return false;
                int n = (int) Math.min(zbyva, krok == SEKTOR ? 64 * SEKTOR : SEKTOR);
                blok = new byte[n];
                i = 0;
                if (precti(ByteBuffer.wrap(blok), sektor * krok + posun) != n) {
                    throw new EOFException("Obraz CD je neúplný.");
                }
                sektor += (n + SEKTOR - 1) / SEKTOR;
                zbyva -= n;
                return true;
            }

            @Override
            public int read() throws IOException {
                return dalsi() ? blok[i++] & 255 : -1;
            }

            @Override
            public int read(byte[] b, int od, int kolik) throws IOException {
                if (kolik == 0) return 0;
                if (!dalsi()) return -1;
                int n = Math.min(kolik, blok.length - i);
                System.arraycopy(blok, i, b, od, n);
                i += n;
                return n;
            }
        };
    }

    @Override
    public void close() throws IOException {
        kanal.close();
    }
}
