/*
 * Dotykové ovládání pro Yamagi Quake II, viz q2_touch.h.
 *
 * Licence: GNU GPL v2 nebo novější (stejně jako zbytek enginu).
 */
#include <SDL3/SDL.h>
#include <string.h>

#include "client/header/client.h"
#include "client/menu/header/qmenu.h"
#include "q2_touch.h"

typedef enum { EV_COMMAND, EV_KEY, EV_MENU, EV_KEYBOARD, EV_BACKGROUND } evtype_t;

typedef struct
{
	evtype_t type;
	int a, b;
	float x, y;
	char text[128];
} touchevent_t;

#define MAX_EVENTS 256

static touchevent_t queue[MAX_EVENTS];
static int queue_head, queue_count;
static float look_yaw, look_pitch;
static float move_side, move_forward;
static SDL_SpinLock lock;
static SDL_AtomicInt state;
static SDL_AtomicInt background_done;

void CL_WriteConfiguration(void);
void M_TouchMenu(int phase, int x, int y);
qboolean M_TouchWantsText(void);

static void
Push(evtype_t type, int a, int b, float x, float y, const char *text)
{
	SDL_LockSpinlock(&lock);

	/* Tah prstu v menu stačí znát jen poslední. */
	if (type == EV_MENU && a == 1 && queue_count > 0)
	{
		touchevent_t *last = &queue[(queue_head + queue_count - 1) % MAX_EVENTS];

		if (last->type == EV_MENU && last->a == 1)
		{
			last->x = x;
			last->y = y;
			SDL_UnlockSpinlock(&lock);
			return;
		}
	}

	if (queue_count < MAX_EVENTS)
	{
		touchevent_t *ev = &queue[(queue_head + queue_count) % MAX_EVENTS];

		ev->type = type;
		ev->a = a;
		ev->b = b;
		ev->x = x;
		ev->y = y;
		SDL_strlcpy(ev->text, text ? text : "", sizeof(ev->text));
		queue_count++;
	}

	SDL_UnlockSpinlock(&lock);
}

void Q2Touch_Command(const char *text) { Push(EV_COMMAND, 0, 0, 0, 0, text); }
void Q2Touch_Key(int key, int down) { Push(EV_KEY, key, down, 0, 0, NULL); }
void Q2Touch_Menu(int phase, float x, float y) { Push(EV_MENU, phase, 0, x, y, NULL); }
void Q2Touch_Keyboard(int show) { Push(EV_KEYBOARD, show, 0, 0, 0, NULL); }
int Q2Touch_State(void) { return SDL_GetAtomicInt(&state); }

void
Q2Touch_Background(void)
{
	int i;

	SDL_SetAtomicInt(&background_done, 0);
	Push(EV_BACKGROUND, 0, 0, 0, 0, NULL);

	/* Jakmile se aplikace uspí, herní vlákno stojí. Počkat, až uloží. */
	for (i = 0; i < 60 && !SDL_GetAtomicInt(&background_done); i++)
	{
		SDL_Delay(5);
	}
}

void
Q2Touch_Look(float yaw, float pitch)
{
	SDL_LockSpinlock(&lock);
	look_yaw += yaw;
	look_pitch += pitch;
	SDL_UnlockSpinlock(&lock);
}

void
Q2Touch_Move(float side, float forward)
{
	SDL_LockSpinlock(&lock);
	move_side = side;
	move_forward = forward;
	SDL_UnlockSpinlock(&lock);
}

static SDL_Window *
GameWindow(void)
{
	int count = 0;
	SDL_Window *result = NULL;
	SDL_Window **windows = SDL_GetWindows(&count);

	if (windows)
	{
		result = count > 0 ? windows[0] : NULL;
		SDL_free(windows);
	}

	return result;
}

/*
 * Zpracuje frontu dotyků. Engine volá jednou za snímek z IN_Update().
 */
void
IN_TouchUpdate(void)
{
	touchevent_t ev;
	int flags = Q2_STAV_BEZI;

	while (1)
	{
		SDL_LockSpinlock(&lock);

		if (queue_count == 0)
		{
			SDL_UnlockSpinlock(&lock);
			break;
		}

		ev = queue[queue_head];
		queue_head = (queue_head + 1) % MAX_EVENTS;
		queue_count--;
		SDL_UnlockSpinlock(&lock);

		switch (ev.type)
		{
			case EV_COMMAND:
				Cbuf_AddText(ev.text);
				Cbuf_AddText("\n");
				break;

			case EV_KEY:
				Key_Event(ev.a, ev.b ? true : false, true);
				break;

			case EV_MENU:
				if (cls.key_dest == key_menu)
				{
					M_TouchMenu(ev.a, (int)(ev.x * viddef.width),
							(int)(ev.y * viddef.height));
				}
				break;

			case EV_KEYBOARD:
			{
				SDL_Window *window = GameWindow();

				if (window)
				{
					if (ev.a)
					{
						SDL_StartTextInput(window);
					}
					else
					{
						SDL_StopTextInput(window);
					}
				}
				break;
			}

			case EV_BACKGROUND:
				/* Aplikace jde na pozadí: systém ji může kdykoli ukončit,
				   takže uložit nastavení a hru zastavit otevřením menu. */
				CL_WriteConfiguration();

				if (cls.state == ca_active && cls.key_dest == key_game &&
					!cl.attractloop && cl.cinematictime <= 0)
				{
					M_Menu_Main_f();
				}

				SDL_SetAtomicInt(&background_done, 1);
				break;
		}
	}

	if (cls.key_dest == key_menu)
	{
		flags |= Q2_STAV_MENU;

		if (M_TouchWantsText())
		{
			flags |= Q2_STAV_PSANI;
		}
	}
	else if (cls.key_dest == key_console || cls.key_dest == key_message)
	{
		flags |= Q2_STAV_KONZOLE;
	}
	else if (cl.cinematictime > 0 || cl.attractloop ||
			(cls.state == ca_active && cl.frame.playerstate.pmove.pm_type == PM_FREEZE))
	{
		flags |= Q2_STAV_FILM;
	}
	else if (cls.state == ca_active)
	{
		flags |= Q2_STAV_HRA;
	}
	else if (cls.state == ca_disconnected)
	{
		flags |= Q2_STAV_KONZOLE;
	}

	SDL_SetAtomicInt(&state, flags);
}

/*
 * Přičte pohyb a rozhlížení. Engine volá z IN_Move().
 */
void
IN_TouchMove(usercmd_t *cmd)
{
	float yaw, pitch, side, forward;

	SDL_LockSpinlock(&lock);
	yaw = look_yaw;
	pitch = look_pitch;
	look_yaw = look_pitch = 0;
	side = move_side;
	forward = move_forward;
	SDL_UnlockSpinlock(&lock);

	if (cls.key_dest != key_game || cl_paused->value)
	{
		return;
	}

	cl.viewangles[YAW] += yaw;
	cl.viewangles[PITCH] += pitch;

	/* Dvojnásobek rychlosti chůze = běh, stejně jako u gamepadu. */
	cmd->sidemove += side * cl_sidespeed->value * 2.0f;
	cmd->forwardmove += forward * cl_forwardspeed->value * 2.0f;
}
