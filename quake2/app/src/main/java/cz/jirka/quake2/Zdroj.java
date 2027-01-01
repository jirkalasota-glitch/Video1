package cz.jirka.quake2;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Místo, ze kterého se hra načítá: složka v telefonu, ZIP nebo obraz CD. */
interface Zdroj extends Closeable {
    final class Soubor {
        final String cesta;
        final long velikost;
        final Object odkaz;

        Soubor(String cesta, long velikost, Object odkaz) {
            this.cesta = cesta;
            this.velikost = velikost;
            this.odkaz = odkaz;
        }

        String jmeno() {
            return cesta.substring(cesta.lastIndexOf('/') + 1);
        }
    }

    List<Soubor> seznam() throws IOException;

    InputStream otevri(Soubor s) throws IOException;
}
