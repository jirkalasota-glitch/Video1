package cz.jirka.quake2;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Složka nebo jednotlivé soubory, které uživatel vybral v systémovém výběru. */
final class Slozka implements Zdroj {
    private static final int NEJVIC = 30000;

    private final ContentResolver cr;
    private final List<Soubor> soubory = new ArrayList<>();

    private Slozka(ContentResolver cr) {
        this.cr = cr;
    }

    static Slozka strom(ContentResolver cr, Uri strom) throws IOException {
        Slozka s = new Slozka(cr);
        String id = DocumentsContract.getTreeDocumentId(strom);
        // "primary:Hry/baseq2" → jméno vybrané složky, podle něj se pozná baseq2
        String jmeno = id.substring(Math.max(id.lastIndexOf('/'), id.lastIndexOf(':')) + 1);
        s.projdi(strom, id, jmeno.isEmpty() ? "" : jmeno + "/", 0);
        return s;
    }

    static Slozka vyber(ContentResolver cr, List<Uri> vybrane) {
        Slozka s = new Slozka(cr);
        for (Uri u : vybrane) {
            try (Cursor c = cr.query(u, new String[]{Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE},
                    null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    s.soubory.add(new Soubor("vyber/" + c.getString(0), c.isNull(1) ? -1 : c.getLong(1), u));
                }
            }
        }
        return s;
    }

    private void projdi(Uri strom, String id, String cesta, int hloubka) throws IOException {
        if (hloubka > 10 || soubory.size() > NEJVIC) return;
        List<String[]> slozky = new ArrayList<>();
        try (Cursor c = cr.query(DocumentsContract.buildChildDocumentsUriUsingTree(strom, id),
                new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                        Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE}, null, null, null)) {
            if (c == null) throw new Data.Chyba("Složku nejde přečíst.");
            while (c.moveToNext()) {
                String jmeno = c.getString(1);
                if (jmeno == null) continue;
                if (Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    slozky.add(new String[]{c.getString(0), cesta + jmeno + "/"});
                } else {
                    soubory.add(new Soubor(cesta + jmeno, c.isNull(3) ? -1 : c.getLong(3),
                            DocumentsContract.buildDocumentUriUsingTree(strom, c.getString(0))));
                }
            }
        } catch (SecurityException | IllegalArgumentException e) {
            throw new Data.Chyba("K této složce nemá aplikace přístup.");
        }
        for (String[] s : slozky) projdi(strom, s[0], s[1], hloubka + 1);
    }

    @Override
    public List<Soubor> seznam() {
        return soubory;
    }

    @Override
    public InputStream otevri(Soubor s) throws IOException {
        InputStream in = cr.openInputStream((Uri) s.odkaz);
        if (in == null) throw new IOException("Soubor " + s.jmeno() + " nejde otevřít.");
        return in;
    }

    @Override
    public void close() {}
}
