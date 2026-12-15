// SPDX-License-Identifier: GPL-2.0-or-later
// Headless platform for exercising the real IWAD, native engine and audio mixer.
#include <assert.h>
#include <stdio.h>
#include <stdint.h>
#include "doomgeneric.h"
#include "doomkeys.h"
#include "doomstat.h"
#include "g_game.h"
#include "m_config.h"
#include "m_controls.h"
#include "p_saveg.h"
#include "i_sound.h"
#include "sounds.h"

extern void Phoenix_Mix(int16_t *, int);
static int frames, input, colored;
static uint32_t clock_ms;
void DG_Init(void) {}
void DG_SetWindowTitle(const char *title) {}
void DG_SleepMs(uint32_t ms) { clock_ms += ms; }
uint32_t DG_GetTicksMs(void) { return ++clock_ms; }
void DG_DrawFrame(void) {
    frames++;
    for (int i = 1; i < 320 * 200; ++i)
        if (DG_ScreenBuffer[i] != DG_ScreenBuffer[0]) { colored = 1; break; }
}
int DG_GetKey(int *pressed, unsigned char *key) {
    if (!input) return 0;
    *pressed = input > 0;
    *key = abs(input);
    input = 0;
    return 1;
}
void Phoenix_BindControls(void) {
    key_use = KEY_USE;
    key_fire = KEY_FIRE;
}

static void ticks(int n) { while (n--) doomgeneric_Tick(); }
static void tap(int key) {
    input = key;
    ticks(2);
    input = -key;
    ticks(2);
}
static int audible(void) {
    int16_t pcm[1024];
    int count = 0;
    for (int i = 0; i < 80; i++) {
        Phoenix_Mix(pcm, 512);
        for (int j = 0; j < 1024; j++) if (abs(pcm[j]) > 12) count++;
    }
    return count > 200;
}

int main(int argc, char **argv) {
    setbuf(stdout, NULL);
    doomgeneric_Create(argc, argv);
    ticks(8);
    assert(frames > 0 && colored);
    puts("Testing intro music");
    assert(audible()); // Intro music, before the first menu sound.
    puts("Testing menu navigation");
    tap(KEY_ESCAPE);
    assert(menuactive);
    tap(KEY_USE);
    tap(KEY_USE);
    tap(KEY_USE);
    ticks(40); // Wait for the level-start animation before testing gameplay inputs.
    assert(usergame && gamestate == GS_LEVEL && gameepisode == 1 && gamemap == 1);
    puts("Testing sound effects");
    I_PauseSong();
    audible(); // drain menu effects
    assert(!audible());
    tap(KEY_FIRE);
    ticks(12); // Allow the delayed sound event to reach the mixer.
    assert(audible());
    I_ResumeSong();
    puts("Testing save/load");
    G_SaveGame(0, "SMOKE");
    ticks(8);
    char *name = P_SaveGameFile(0);
    FILE *file = fopen(name, "rb");
    assert(file);
    fclose(file);
    int before = leveltime;
    ticks(35);
    G_LoadGame(name);
    ticks(3);
    assert(leveltime < before + 10);
    M_SaveDefaults();
    file = fopen("default.cfg", "r");
    assert(file && fgetc(file) != EOF);
    fclose(file);
    printf("PASS: %d frames, menus, E1M1, OPL, SFX, save/load, config\n", frames);
    return 0;
}
