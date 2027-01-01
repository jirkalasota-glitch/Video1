package cz.jirka.quake2;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** ZIP a samorozbalovací EXE, které ZIP obsahuje (oficiální demo a záplaty). */
final class Zip implements Zdroj {
    private final ZipFile zip;

    Zip(File soubor) throws IOException {
        zip = new ZipFile(soubor);
    }

    @Override
    public List<Soubor> seznam() {
        List<Soubor> vysledek = new ArrayList<>();
        for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
            ZipEntry z = e.nextElement();
            if (!z.isDirectory()) vysledek.add(new Soubor(z.getName().replace('\\', '/'), z.getSize(), z));
        }
        return vysledek;
    }

    @Override
    public InputStream otevri(Soubor s) throws IOException {
        return zip.getInputStream((ZipEntry) s.odkaz);
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }
}
