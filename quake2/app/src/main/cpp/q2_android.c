/*
 * Propojení enginu s Javou: dotyky dovnitř, ukončení a chyby ven.
 *
 * Licence: GNU GPL v2 nebo novější (stejně jako zbytek enginu).
 */
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>

#include <SDL3/SDL.h>

#include "q2_touch.h"

#define JNI(typ, jmeno) JNIEXPORT typ JNICALL Java_cz_jirka_quake2_Jadro_##jmeno

JNI(void, prikaz)(JNIEnv *env, jclass c, jstring text)
{
	const char *s = (*env)->GetStringUTFChars(env, text, NULL);

	if (s)
	{
		Q2Touch_Command(s);
		(*env)->ReleaseStringUTFChars(env, text, s);
	}
}

JNI(void, klavesa)(JNIEnv *env, jclass c, jint kod, jboolean dole) { Q2Touch_Key(kod, dole); }
JNI(void, pohled)(JNIEnv *env, jclass c, jfloat yaw, jfloat pitch) { Q2Touch_Look(yaw, pitch); }
JNI(void, pohyb)(JNIEnv *env, jclass c, jfloat x, jfloat y) { Q2Touch_Move(x, y); }
JNI(void, menu)(JNIEnv *env, jclass c, jint faze, jfloat x, jfloat y) { Q2Touch_Menu(faze, x, y); }
JNI(void, psani)(JNIEnv *env, jclass c, jboolean ano) { Q2Touch_Keyboard(ano); }
JNI(void, pozadi)(JNIEnv *env, jclass c) { Q2Touch_Background(); }
JNI(jint, stav)(JNIEnv *env, jclass c) { return Q2Touch_State(); }

JNI(void, prostredi)(JNIEnv *env, jclass c, jstring domov)
{
	const char *s = (*env)->GetStringUTFChars(env, domov, NULL);

	if (s)
	{
		setenv("HOME", s, 1);
		(*env)->ReleaseStringUTFChars(env, domov, s);
	}
}

/*
 * Ukončí herní proces. Hra běží odděleně od úvodní obrazovky, takže se
 * uživatel vrátí na ni a ta případnou chybu ukáže.
 */
void
Android_Exit(const char *error)
{
	const char *home = getenv("HOME");
	JNIEnv *env = SDL_GetAndroidJNIEnv();
	jobject activity = SDL_GetAndroidActivity();

	if (error && home)
	{
		char path[1024];
		FILE *f;

		snprintf(path, sizeof(path), "%s/chyba.txt", home);
		f = fopen(path, "w");

		if (f)
		{
			fputs(error, f);
			fclose(f);
		}
	}

	if (env && activity)
	{
		jclass cls = (*env)->GetObjectClass(env, activity);
		jmethodID finish = (*env)->GetMethodID(env, cls, "finish", "()V");

		if (finish)
		{
			(*env)->CallVoidMethod(env, activity, finish);
		}

		(*env)->ExceptionClear(env);
	}

	SDL_Delay(250);
	_exit(0);
}
