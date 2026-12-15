// SPDX-License-Identifier: GPL-2.0-or-later
#include <android/native_window_jni.h>
#include <jni.h>
#include <pthread.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#include "doomgeneric.h"
#include "doomkeys.h"
#include "m_config.h"
#include "m_controls.h"
#include "i_sound.h"

#define JNI(name) Java_com_phoenix_doom_Native_##name

static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static ANativeWindow *window;
static uint64_t epoch, pause_start;

static uint64_t now_ms(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (uint64_t)t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

void DG_Init(void) { epoch = now_ms(); }
uint32_t DG_GetTicksMs(void) { return (uint32_t)(now_ms() - epoch + 1); }
void DG_SleepMs(uint32_t ms) { usleep(ms * 1000); }
void DG_SetWindowTitle(const char *title) {}

JNIEXPORT void JNICALL JNI(surface)(JNIEnv *env, jobject self, jobject surface) {
    ANativeWindow *next = surface ? ANativeWindow_fromSurface(env, surface) : NULL;
    if (next) ANativeWindow_setBuffersGeometry(next, 0, 0, WINDOW_FORMAT_RGBA_8888);
    pthread_mutex_lock(&lock);
    ANativeWindow *old = window;
    window = next;
    pthread_mutex_unlock(&lock);
    if (old) ANativeWindow_release(old);
}

void DG_DrawFrame(void) {
    pthread_mutex_lock(&lock);
    ANativeWindow *target = window;
    if (target) ANativeWindow_acquire(target);
    pthread_mutex_unlock(&lock);
    if (!target) return;

    ANativeWindow_Buffer b;
    if (!ANativeWindow_lock(target, &b, NULL)) {
        // Correct the original non-square display pixels to a centered 4:3 image.
        int w = b.width, h = b.height;
        if (3 * w > 4 * h) w = h * 4 / 3;
        else h = w * 3 / 4;
        int left = (b.width - w) / 2, top = (b.height - h) / 2;
        if (b.format == WINDOW_FORMAT_RGBA_8888 || b.format == WINDOW_FORMAT_RGBX_8888) {
            for (int y = 0; y < b.height; y++) {
                uint32_t *row = (uint32_t *)b.bits + b.stride * y;
                if (y < top || y >= top + h) {
                    for (int x = 0; x < b.width; x++) row[x] = 0xff000000;
                    continue;
                }
                const pixel_t *src = DG_ScreenBuffer +
                    ((y - top) * DOOMGENERIC_RESY / h) * DOOMGENERIC_RESX;
                for (int x = 0; x < left; x++) row[x] = 0xff000000;
                for (int x = 0; x < w; x++) {
                    uint32_t rgb = src[x * DOOMGENERIC_RESX / w];
                    row[left + x] = 0xff000000 | (__builtin_bswap32(rgb) >> 8);
                }
                for (int x = left + w; x < b.width; x++) row[x] = 0xff000000;
            }
        }
        ANativeWindow_unlockAndPost(target);
    }
    ANativeWindow_release(target);
}

// On overflow, reconcile the physical state instead of losing a key-up.
typedef struct { uint8_t key, down; } input_t;
static input_t queue[512];
static uint32_t head, tail;
static uint8_t desired[256], delivered[256];
static int batch;

JNIEXPORT void JNICALL JNI(key)(JNIEnv *env, jobject self, jint key, jboolean down) {
    if (key <= 0 || key >= 256) return;
    pthread_mutex_lock(&lock);
    desired[key] = down;
    if (tail - head == arrlen(queue)) {
        head = tail = 0;
        for (int k = 1; k < 256; k++)
            if (desired[k] != delivered[k]) queue[tail++] = (input_t){k, desired[k]};
    } else {
        queue[tail++ % arrlen(queue)] = (input_t){key, down};
    }
    pthread_mutex_unlock(&lock);
}

int DG_GetKey(int *pressed, unsigned char *key) {
    pthread_mutex_lock(&lock);
    if (head == tail || batch >= 16) {
        pthread_mutex_unlock(&lock);
        return 0;
    }
    input_t event = queue[head % arrlen(queue)];
    // A quick tap still needs at least one simulation tick in the down state.
    if (batch && !event.down) {
        pthread_mutex_unlock(&lock);
        return 0;
    }
    head++;
    batch++;
    *pressed = delivered[event.key] = event.down;
    *key = event.key;
    pthread_mutex_unlock(&lock);
    return 1;
}

void Phoenix_BindControls(void) {
    // doomgeneric's extended codes don't round-trip through the DOS scancode table.
    key_strafeleft = KEY_STRAFE_L;
    key_straferight = KEY_STRAFE_R;
    key_fire = KEY_FIRE;
    key_use = KEY_USE;
    key_speed = KEY_RSHIFT;
    key_prevweapon = '[';
    key_nextweapon = ']';
    snd_samplerate = 44100;
}

JNIEXPORT void JNICALL JNI(run)(JNIEnv *env, jobject self, jstring wad, jstring home) {
    const char *path = (*env)->GetStringUTFChars(env, home, NULL);
    // Only the dedicated :doom process changes directory. Upstream keeps argv for life.
    if (chdir(path)) _exit(1);
    (*env)->ReleaseStringUTFChars(env, home, path);
    path = (*env)->GetStringUTFChars(env, wad, NULL);
    static char *argv[] = {"phoenixdoom", "-iwad", NULL, "-mb", "48", NULL};
    argv[2] = strdup(path);
    (*env)->ReleaseStringUTFChars(env, wad, path);
    doomgeneric_Create(5, argv);
}

JNIEXPORT void JNICALL JNI(tick)(JNIEnv *env, jobject self) {
    batch = 0;
    doomgeneric_Tick();
}

JNIEXPORT void JNICALL JNI(pauseClock)(JNIEnv *env, jobject self, jboolean paused) {
    if (paused) {
        pause_start = now_ms();
        M_SaveDefaults();
    } else {
        epoch += now_ms() - pause_start;
    }
}

extern void Phoenix_Mix(int16_t *pcm, int frames);
JNIEXPORT void JNICALL JNI(mix)(JNIEnv *env, jobject self, jshortArray buffer) {
    int16_t pcm[1024];
    Phoenix_Mix(pcm, 512);
    (*env)->SetShortArrayRegion(env, buffer, 0, arrlen(pcm), pcm);
}
