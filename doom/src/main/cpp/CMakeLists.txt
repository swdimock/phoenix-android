cmake_minimum_required(VERSION 3.22.1)
project(phoenixdoom C)

add_library(phoenixdoom SHARED
    doom_jni.c audio.c
    opl/opl3.c opl/opl_queue.c opl/midifile.c opl/i_oplmusic.c
    dg/dummy.c dg/am_map.c dg/doomdef.c dg/doomstat.c dg/dstrings.c
    dg/d_event.c dg/d_items.c dg/d_iwad.c dg/d_loop.c dg/d_main.c dg/d_mode.c
    dg/d_net.c dg/f_finale.c dg/f_wipe.c dg/g_game.c dg/hu_lib.c dg/hu_stuff.c
    dg/info.c dg/i_cdmus.c dg/i_endoom.c dg/i_joystick.c dg/i_scale.c
    dg/i_sound.c dg/i_system.c dg/i_timer.c dg/memio.c dg/mus2mid.c
    dg/m_argv.c dg/m_bbox.c dg/m_cheat.c dg/m_config.c dg/m_controls.c
    dg/m_fixed.c dg/m_menu.c dg/m_misc.c dg/m_random.c dg/p_ceilng.c
    dg/p_doors.c dg/p_enemy.c dg/p_floor.c dg/p_inter.c dg/p_lights.c
    dg/p_map.c dg/p_maputl.c dg/p_mobj.c dg/p_plats.c dg/p_pspr.c
    dg/p_saveg.c dg/p_setup.c dg/p_sight.c dg/p_spec.c dg/p_switch.c
    dg/p_telept.c dg/p_tick.c dg/p_user.c dg/r_bsp.c dg/r_data.c
    dg/r_draw.c dg/r_main.c dg/r_plane.c dg/r_segs.c dg/r_sky.c
    dg/r_things.c dg/sha1.c dg/sounds.c dg/statdump.c dg/st_lib.c
    dg/st_stuff.c dg/s_sound.c dg/tables.c dg/v_video.c dg/wi_stuff.c
    dg/w_checksum.c dg/w_file.c dg/w_main.c dg/w_wad.c dg/z_zone.c
    dg/w_file_stdc.c dg/i_input.c dg/i_video.c dg/doomgeneric.c
)
target_compile_features(phoenixdoom PRIVATE c_std_99)
target_include_directories(phoenixdoom PRIVATE dg opl)
target_compile_definitions(phoenixdoom PRIVATE NORMALUNIX LINUX FEATURE_SOUND
    DOOMGENERIC_RESX=320 DOOMGENERIC_RESY=200)
target_compile_options(phoenixdoom PRIVATE -fwrapv -fno-strict-aliasing)
target_link_libraries(phoenixdoom android log m)
