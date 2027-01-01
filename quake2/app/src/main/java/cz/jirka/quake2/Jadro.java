package cz.jirka.quake2;

/** Most do enginu (app/src/main/cpp/q2_android.c). */
final class Jadro {
    static final int HRA = 1, MENU = 2, KONZOLE = 4, FILM = 8, PSANI = 16, BEZI = 32;

    /** Kódy kláves z keyboard.h enginu. */
    static final int TAB = 9, ENTER = 13, ESC = 27;

    private Jadro() {}

    static native void prostredi(String domov);
    static native void prikaz(String text);
    static native void klavesa(int kod, boolean dole);
    static native void pohled(float yaw, float pitch);
    static native void pohyb(float x, float y);
    static native void menu(int faze, float x, float y);
    static native void psani(boolean ano);
    static native void pozadi();
    static native int stav();

    static void stisk(int kod) {
        klavesa(kod, true);
        klavesa(kod, false);
    }
}
