package cz.jirka.quake2;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Testy načítání hry ze všech podporovaných zdrojů. Argument: složka s baseq2/pak0.pak z data.py. */
public final class DataTest {
    static int chyb;

    static void over(boolean ok, String co) {
        System.out.println((ok ? "ok     " : "CHYBA  ") + co);
        if (!ok) chyb++;
    }

    static void zapis(Path p, byte[] d) throws IOException {
        Files.createDirectories(p.getParent());
        Files.write(p, d);
    }

    static File nacti(Zdroj z, Path cil) throws IOException {
        Map<String, Zdroj.Soubor> plan = Data.vyber(z.seznam(), false);
        Data.kopiruj(z, plan, cil.toFile(), (a, b) -> true);
        return cil.resolve("baseq2/pak0.pak").toFile();
    }

    static String hlaska(Zdroj z, Path cil) {
        try {
            nacti(z, cil);
            return null;
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    static void spust(Path kde, String... prikaz) throws Exception {
        if (new ProcessBuilder(prikaz).directory(kde.toFile()).redirectErrorStream(true)
                .redirectOutput(kde.resolve("vystup.txt").toFile()).start().waitFor() != 0) {
            throw new IOException(String.join(" ", prikaz));
        }
    }

    public static void main(String[] a) throws Exception {
        byte[] pak = Files.readAllBytes(Paths.get(a[0], "baseq2", "pak0.pak"));
        Path t = Files.createTempDirectory("q2data"), cd = t.resolve("cd"), d = cd.resolve("Install/Data/baseq2");
        zapis(d.resolve("pak0.pak"), pak);
        zapis(d.resolve("players/male/grunt.pcx"), new byte[5000]);
        zapis(d.resolve("players/male/weapon.md2"), new byte[2048]);
        zapis(d.resolve("video/idlog.cin"), new byte[70000]);
        zapis(d.resolve("gamex86.dll"), new byte[10]);
        zapis(d.resolve("config.cfg"), new byte[10]);
        zapis(cd.resolve("Install/Data/quake2.exe"), new byte[10]);
        zapis(cd.resolve("Install/Data/music/Track02.ogg"), new byte[99]);
        zapis(cd.resolve("Install/Data/rogue/pak0.pak"), new byte[pak.length * 2]);

        spust(t, "genisoimage", "-quiet", "-l", "-o", "q2.iso", "cd");
        Path c1 = t.resolve("c1");
        File p = nacti(new Iso(new RandomAccessFile(t.resolve("q2.iso").toFile(), "r").getChannel()), c1);
        over(Arrays.equals(pak, Files.readAllBytes(p.toPath())), "ISO: pak0.pak se shoduje");
        over(new File(p.getParentFile(), "players/male/weapon.md2").length() == 2048, "ISO: modely hráčů");
        over(new File(p.getParentFile(), "video/idlog.cin").length() == 70000, "ISO: videa");
        over(new File(p.getParentFile(), "music/track02.ogg").length() == 99, "hudba vedle baseq2");
        over(!new File(p.getParentFile(), "gamex86.dll").exists() && !new File(p.getParentFile(), "config.cfg").exists(),
                "knihovny a nastavení z PC se nekopírují");

        byte[] iso = Files.readAllBytes(t.resolve("q2.iso"));
        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        for (int i = 0; i < iso.length; i += 2048) {
            bin.write(new byte[16]);
            bin.write(iso, i, 2048);
            bin.write(new byte[288]);
        }
        Files.write(t.resolve("q2.bin"), bin.toByteArray());
        p = nacti(new Iso(new RandomAccessFile(t.resolve("q2.bin").toFile(), "r").getChannel()), t.resolve("c2"));
        over(Arrays.equals(pak, Files.readAllBytes(p.toPath())), "BIN 2352: pak0.pak se shoduje");

        ByteArrayOutputStream zb = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zb)) {
            z.putNextEntry(new ZipEntry("Quake2/baseq2/PAK0.PAK"));
            z.write(pak);
        }
        Files.write(t.resolve("q2.zip"), zb.toByteArray());
        p = nacti(new Zip(t.resolve("q2.zip").toFile()), t.resolve("c3"));
        over(Arrays.equals(pak, Files.readAllBytes(p.toPath())), "ZIP s velkými písmeny");

        ByteArrayOutputStream sfx = new ByteArrayOutputStream();
        sfx.write(new byte[40000]);
        sfx.write(zb.toByteArray());
        Files.write(t.resolve("demo.exe"), sfx.toByteArray());
        p = nacti(new Zip(t.resolve("demo.exe").toFile()), t.resolve("c4"));
        over(Arrays.equals(pak, Files.readAllBytes(p.toPath())), "samorozbalovací EXE");

        zb = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zb)) {
            z.putNextEntry(new ZipEntry("baseq2/pak0.pak"));
            z.write(pak, 0, pak.length / 2);
        }
        Files.write(t.resolve("vadny.zip"), zb.toByteArray());
        String h = hlaska(new Zip(t.resolve("vadny.zip").toFile()), t.resolve("c5"));
        over(h != null && h.contains("poškozený") && !Data.jsou(t.resolve("c5").toFile()), "useknutý pak: " + h);

        List<Zdroj.Soubor> jen = Collections.singletonList(new Zdroj.Soubor("hra/rogue/pak0.pak", 5, null));
        try {
            Data.vyber(jen, false);
            over(false, "datadisk bez základní hry");
        } catch (Data.Chyba e) {
            over(true, "datadisk bez základní hry");
        }
        over(Data.vyber(Collections.singletonList(new Zdroj.Soubor("fotky/a.jpg", 5, null)), false).isEmpty(), "cizí složka");
        List<Zdroj.Soubor> zaplata = Arrays.asList(new Zdroj.Soubor("baseq2/pak1.pak", 5, null),
                new Zdroj.Soubor("baseq2/pak2.pak", 5, null), new Zdroj.Soubor("baseq2/maps.lst", 5, null));
        over(Data.vyber(zaplata, false).isEmpty() && Data.vyber(zaplata, true).size() == 3, "záplata jen k načtené hře");
        List<Zdroj.Soubor> enhanced = Arrays.asList(new Zdroj.Soubor("Quake 2/rerelease/baseq2/pak0.pak", 900, null),
                new Zdroj.Soubor("Quake 2/rerelease/baseq2/music/track02.ogg", 7, null),
                new Zdroj.Soubor("Quake 2/baseq2/pak0.pak", 100, null));
        Map<String, Zdroj.Soubor> e = Data.vyber(enhanced, false);
        over(e.size() == 2 && e.get("pak0.pak").velikost == 100 && e.containsKey("music/track02.ogg"),
                "Enhanced: původní data a hudba z rerelease");
        try {
            Data.vyber(enhanced.subList(0, 2), false);
            over(false, "samotná složka rerelease");
        } catch (Data.Chyba x) {
            over(x.getMessage().contains("rerelease"), "samotná složka rerelease");
        }
        over("plná verze, hudba".equals(Data.popis(c1.toFile())), "popis: " + Data.popis(c1.toFile()));
        System.exit(chyb == 0 ? 0 : 1);
    }
}
