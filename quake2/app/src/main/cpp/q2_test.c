/*
 * Jen pro testy na Linuxu: čte povely dotykového ovládání ze souboru
 * (pojmenované roury) v proměnné Q2_TEST, jeden na řádek.
 *
 * Licence: GNU GPL v2 nebo novější.
 */
#include <SDL3/SDL.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "q2_touch.h"

static int SDLCALL
Reader(void *path)
{
	char line[256];

	while (1)
	{
		FILE *f = fopen(path, "r");

		if (!f)
		{
			return 1;
		}

		while (fgets(line, sizeof(line), f))
		{
			float a = 0, b = 0, c = 0;

			line[strcspn(line, "\n")] = '\0';

			if (strncmp(line, "prikaz ", 7) == 0)
			{
				Q2Touch_Command(line + 7);
			}
			else if (sscanf(line, "klavesa %f %f", &a, &b) == 2)
			{
				Q2Touch_Key((int)a, (int)b);
			}
			else if (sscanf(line, "pohled %f %f", &a, &b) == 2)
			{
				Q2Touch_Look(a, b);
			}
			else if (sscanf(line, "pohyb %f %f", &a, &b) == 2)
			{
				Q2Touch_Move(a, b);
			}
			else if (sscanf(line, "menu %f %f %f", &a, &b, &c) == 3)
			{
				Q2Touch_Menu((int)a, b, c);
			}
			else if (strcmp(line, "pozadi") == 0)
			{
				Q2Touch_Background();
			}
			else if (strcmp(line, "stav") == 0)
			{
				printf("STAV %d\n", Q2Touch_State());
				fflush(stdout);
			}
		}

		fclose(f);
	}
}

__attribute__((constructor)) static void
Start(void)
{
	char *path = getenv("Q2_TEST");

	if (path)
	{
		SDL_DetachThread(SDL_CreateThread(Reader, "test", path));
	}
}
