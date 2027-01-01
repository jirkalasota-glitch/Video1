/*
 * Dotykové ovládání pro Yamagi Quake II.
 *
 * Funkce Q2Touch_* volá uživatelské rozhraní z libovolného vlákna, funkce
 * IN_Touch* volá engine ze svého herního vlákna.
 *
 * Licence: GNU GPL v2 nebo novější (stejně jako zbytek enginu).
 */
#ifndef Q2_TOUCH_H
#define Q2_TOUCH_H

/* Bity stavu, podle kterých se kreslí ovládání. */
#define Q2_STAV_HRA       1  /* hráč hraje, ukázat tlačítka */
#define Q2_STAV_MENU      2  /* otevřené menu */
#define Q2_STAV_KONZOLE   4  /* otevřená konzole nebo psaní zprávy */
#define Q2_STAV_FILM      8  /* video, demo nebo mezihra: ťuknutí přeskočí */
#define Q2_STAV_PSANI    16  /* kurzor menu je v textovém poli */
#define Q2_STAV_BEZI     32  /* engine už vykresluje */

void Q2Touch_Command(const char *text);
void Q2Touch_Key(int key, int down);
void Q2Touch_Look(float yaw, float pitch);      /* stupně, přičítají se */
void Q2Touch_Move(float side, float forward);   /* -1 až 1, trvalý stav */
void Q2Touch_Menu(int phase, float x, float y); /* 0 dotyk, 1 tah, 2 puštění; 0 až 1 */
void Q2Touch_Keyboard(int show);
void Q2Touch_Background(void);
int Q2Touch_State(void);

#endif
