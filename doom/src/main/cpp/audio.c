// SPDX-License-Identifier: GPL-2.0-or-later
#include <pthread.h>
#include <stdio.h>
#include <string.h>
#include "i_sound.h"
#include "w_wad.h"
#include "z_zone.h"
#include "opl.h"
#include "opl3.h"
#include "opl_queue.h"

#define RATE 44100
#define CHANNELS 16

static pthread_mutex_t mixer = PTHREAD_MUTEX_INITIALIZER;
static opl3_chip chip;
static opl_callback_queue_t *events;
static uint64_t samples;
static int paused;
int use_libsamplerate;
float libsamplerate_scale = 1;

// Chocolate Doom's sequencer uses microsecond timestamps. Advance only by
// samples actually requested by AudioTrack, including when the game is busy.
static uint64_t music_time(void) { return samples * OPL_SECOND / RATE; }
void OPL_SetSampleRate(unsigned int rate) {}
opl_init_result_t OPL_Init(unsigned int port) {
    events = OPL_Queue_Create();
    OPL3_Reset(&chip, RATE);
    return OPL_INIT_OPL3;
}
void OPL_InitRegisters(int opl3) {
    OPL3_WriteReg(&chip, OPL_REG_WAVEFORM_ENABLE, 0x20);
    OPL3_WriteReg(&chip, OPL_REG_FM_MODE, 0x40);
    OPL3_WriteReg(&chip, OPL_REG_NEW, opl3);
}
void OPL_WriteRegister(int reg, int value) { OPL3_WriteRegBuffered(&chip, reg, value); }
void OPL_SetCallback(uint64_t us, opl_callback_t callback, void *data) {
    OPL_Queue_Push(events, callback, data, music_time() + us);
}
void OPL_AdjustCallbacks(float factor) { OPL_Queue_AdjustCallbacks(events, music_time(), factor); }
void OPL_SetPaused(int value) { paused = value; }
void OPL_ClearCallbacks(void) { OPL_Queue_Clear(events); }
void OPL_Shutdown(void) { OPL_Queue_Destroy(events); events = NULL; }
// All sequencer entry points below already hold the mixer lock.
void OPL_Lock(void) {}
void OPL_Unlock(void) {}

static void volume(int v) {
    pthread_mutex_lock(&mixer);
    music_opl_module.SetMusicVolume(v);
    pthread_mutex_unlock(&mixer);
}
static void play(void *song, boolean loop) {
    pthread_mutex_lock(&mixer);
    music_opl_module.PlaySong(song, loop);
    pthread_mutex_unlock(&mixer);
}
static void music_call(void (*fn)(void)) {
    pthread_mutex_lock(&mixer);
    fn();
    pthread_mutex_unlock(&mixer);
}
static void pause_song(void) { music_call(music_opl_module.PauseMusic); }
static void resume_song(void) { music_call(music_opl_module.ResumeMusic); }
static void stop_song(void) { music_call(music_opl_module.StopSong); }
static void shutdown_music(void) { music_call(music_opl_module.Shutdown); }

music_module_t DG_music_module;
static boolean init_music(void) {
    if (W_CheckNumForName("GENMIDI") < 0) return false;
    return music_opl_module.Init();
}

typedef struct {
    const byte *data;
    uint64_t pos, end;
    unsigned step;
    int left, right;
} channel_t;
static channel_t channels[CHANNELS];

static boolean init_sound(boolean prefix) { return true; }
static void noop(void) {}
static int lookup(sfxinfo_t *sfx) {
    char name[9];
    snprintf(name, sizeof(name), "DS%.6s", (sfx->link ? sfx->link : sfx)->name);
    return W_CheckNumForName(name);
}
static void gains(channel_t *c, int volume, int sep) {
    c->left = volume * (254 - sep) / 127;
    c->right = volume * sep / 127;
}
static void update(int channel, int volume, int sep) {
    if ((unsigned)channel >= CHANNELS) return;
    pthread_mutex_lock(&mixer);
    gains(&channels[channel], volume, sep);
    pthread_mutex_unlock(&mixer);
}
static void stop(int channel) {
    if ((unsigned)channel >= CHANNELS) return;
    pthread_mutex_lock(&mixer);
    channels[channel].data = NULL;
    pthread_mutex_unlock(&mixer);
}
static boolean playing(int channel) {
    if ((unsigned)channel >= CHANNELS) return false;
    pthread_mutex_lock(&mixer);
    boolean result = channels[channel].data != NULL;
    pthread_mutex_unlock(&mixer);
    return result;
}
static int start(sfxinfo_t *sfx, int channel, int volume, int sep) {
    int lump = sfx->lumpnum;
    if ((unsigned)channel >= CHANNELS || lump < 0 || W_LumpLength(lump) < 8) return -1;
    // Pin DMX lumps for this session; only the game thread touches the zone allocator.
    const byte *p = W_CacheLumpNum(lump, PU_STATIC);
    uint32_t rate = p[2] | (p[3] << 8);
    uint32_t n = p[4] | (p[5] << 8) | (p[6] << 16) | ((uint32_t)p[7] << 24);
    if (p[0] != 3 || p[1] || !rate || n <= 32 || n > W_LumpLength(lump) - 8) return -1;
    channel_t c = {.data = p + 24, .end = (uint64_t)(n - 32) * RATE, .step = rate};
    gains(&c, volume, sep);
    pthread_mutex_lock(&mixer);
    channels[channel] = c;
    pthread_mutex_unlock(&mixer);
    return channel;
}
static snddevice_t devices[] = {SNDDEVICE_SB};
sound_module_t DG_sound_module = {
    devices, 1, init_sound, noop, lookup, noop, update, start, stop, playing, NULL
};

__attribute__((constructor)) static void configure_music(void) {
    DG_music_module = music_opl_module;
    DG_music_module.Init = init_music;
    DG_music_module.Shutdown = shutdown_music;
    DG_music_module.SetMusicVolume = volume;
    DG_music_module.PlaySong = play;
    DG_music_module.StopSong = stop_song;
    DG_music_module.PauseMusic = pause_song;
    DG_music_module.ResumeMusic = resume_song;
}

static int16_t clip(int x) { return x < -32768 ? -32768 : x > 32767 ? 32767 : x; }

void Phoenix_Mix(int16_t *pcm, int frames) {
    pthread_mutex_lock(&mixer);
    for (int i = 0; i < frames; i++) {
        int16_t music[2] = {0};
        if (events && !paused) {
            while (!OPL_Queue_IsEmpty(events) && OPL_Queue_Peek(events) <= music_time()) {
                opl_callback_t callback;
                void *data;
                OPL_Queue_Pop(events, &callback, &data);
                callback(data);
            }
            OPL3_GenerateResampled(&chip, music);
            samples++;
        }
        int left = music[0], right = music[1];
        for (int j = 0; j < CHANNELS; j++) {
            channel_t *c = &channels[j];
            if (!c->data) continue;
            int value = c->data[c->pos / RATE] - 128;
            left += value * c->left;
            right += value * c->right;
            c->pos += c->step;
            if (c->pos >= c->end) c->data = NULL;
        }
        *pcm++ = clip(left);
        *pcm++ = clip(right);
    }
    pthread_mutex_unlock(&mixer);
}
