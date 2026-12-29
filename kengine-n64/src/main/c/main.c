#include <stdio.h>
#include <stdbool.h>
#include <string.h>
#include <libdragon.h>
#if __has_include(<entropy.h>)
#include <entropy.h>
#endif
#ifdef KENGINE_N64_RTC
#include <rtc.h>
#include <time.h>
#endif
#ifdef KENGINE_N64_UPDATE_HZ
#include "kengine_n64_clock.h"
#endif
#ifndef KENGINE_N64_USE_RDPQ_RENDER
#define KENGINE_N64_USE_RDPQ_RENDER 0
#endif
#if KENGINE_N64_USE_RDPQ_RENDER
#include <rdpq.h>
#include <rdpq_attach.h>
#include <rdpq_mode.h>
#include <rdpq_rect.h>
#include <rdpq_tri.h>
#include <rdpq_tex.h>
#endif
#ifdef KENGINE_N64_USE_GL
#include <GL/gl.h>
#include <GL/glu.h>
#include <GL/gl_integration.h>
#include <math.h>
#include "kengine_n64_gl_list.h"
#endif

#ifndef KENGINE_N64_C_ONLY
#include "kengine_n64_kotlin_api.h"

/* The O32 side has already packed each promoted argument into an O64 slot.
 * Keep this entry point non-variadic so it cannot overwrite the O32 caller's
 * smaller register save area. Libdragon's own printf calls stay unchanged.
 */
int kengine_n64_vsnprintf_o64(char* destination, size_t capacity,
                             const char* format, const void* arguments) {
    return vsnprintf(destination, capacity, format, (va_list)arguments);
}
#endif
#ifdef KENGINE_N64_SPRITE_ASSETS
#include "kengine_n64_sprite_assets.h"
#endif
#ifdef KENGINE_N64_SOUND_ASSETS
#include "kengine_n64_sound_assets.h"
#include "kengine_n64_pcm.h"
#endif
#ifdef KENGINE_N64_WORLD_MESH
#include "kengine_n64_world_mesh.h"
#endif

#if defined(KENGINE_ROOM_BYTES) != defined(KENGINE_N64_ROOM_PACK)
#error "Supply worldRoomPack and its matching generated worldMeshHeader together"
#endif

#define FB_WIDTH 320
#define FB_HEIGHT 240

#define KENGINE_INPUT_LEFT 1
#define KENGINE_INPUT_RIGHT (1 << 1)
#define KENGINE_INPUT_UP (1 << 2)
#define KENGINE_INPUT_DOWN (1 << 3)
#define KENGINE_INPUT_A (1 << 4)
#define KENGINE_INPUT_B (1 << 5)
#define KENGINE_INPUT_START (1 << 6)
#define KENGINE_INPUT_C_UP (1 << 7)
#define KENGINE_INPUT_C_DOWN (1 << 8)
#define KENGINE_INPUT_L (1 << 9)
#define KENGINE_INPUT_R (1 << 10)
#define KENGINE_INPUT_Z (1 << 11)
#define KENGINE_INPUT_C_LEFT (1 << 12)
#define KENGINE_INPUT_C_RIGHT (1 << 13)

#define KENGINE_RENDER_CLEAR 1
#define KENGINE_RENDER_FILL_RECT 2
#define KENGINE_RENDER_VERTICAL_GRADIENT 3
#define KENGINE_RENDER_DRAW_LINE 4
#define KENGINE_RENDER_DRAW_SPRITE 5
#define KENGINE_RENDER_DRAW_TEXT 6
#define KENGINE_RENDER_DRAW_TRIANGLE 7
#define KENGINE_RENDER_DRAW_WORLD_3D 8
#define KENGINE_RENDER_DRAW_MESH_3D 9

#define KENGINE_RENDER_FIELD_TYPE 0
#define KENGINE_RENDER_FIELD_X 1
#define KENGINE_RENDER_FIELD_Y 2
#define KENGINE_RENDER_FIELD_WIDTH 3
#define KENGINE_RENDER_FIELD_HEIGHT 4
#define KENGINE_RENDER_FIELD_COLOR 5
#define KENGINE_RENDER_FIELD_COLOR2 6
#define KENGINE_RENDER_FIELD_PARAM 7
#define KENGINE_RENDER_FIELD_COUNT 8
#define KENGINE_RENDER_MAX_COMMANDS 512

#define KENGINE_AUDIO_LOOP_MUSIC 1
#define KENGINE_AUDIO_STOP_MUSIC 2
#define KENGINE_AUDIO_PLAY_SOUND 3

#define KENGINE_AUDIO_FIELD_TYPE 0
#define KENGINE_AUDIO_FIELD_ASSET_ID 1
#define KENGINE_AUDIO_FIELD_VOLUME 2
#define KENGINE_AUDIO_FIELD_PARAM 3
#define KENGINE_AUDIO_FIELD_COUNT 4
#define KENGINE_AUDIO_MAX_COMMANDS 16

#define KENGINE_N64_STORAGE_MAX_SLOTS 16
#define KENGINE_N64_STORAGE_KEY_MAX 32
#define KENGINE_N64_STORAGE_VALUE_MAX 512

#define STICK_DEADZONE 20

#define KENGINE_AUDIO_SAMPLE_RATE 22050
#if defined(KENGINE_N64_USE_GL) || defined(KENGINE_N64_CPU_MIXER)
#define KENGINE_AUDIO_NUM_CHANNELS 8
#else
#define KENGINE_AUDIO_NUM_CHANNELS 4
#endif
#define KENGINE_AUDIO_MUSIC_CHANNEL 0
#define KENGINE_AUDIO_FIRST_SOUND_CHANNEL 1
#define KENGINE_PERF_OVERLAY_X 4
#define KENGINE_PERF_OVERLAY_Y 2
#define KENGINE_PERF_OVERLAY_LINE_HEIGHT 10

#ifdef KENGINE_N64_SOUND_ASSETS
#ifdef KENGINE_N64_CPU_MIXER
static KenginePcmVoice voices[KENGINE_AUDIO_NUM_CHANNELS];
static int music_id;

static int kengine_voice_remaining(int channel) {
    return voices[channel].count - voices[channel].pos;
}

/* Two buffers play on AI and a third is normally filled between frames.
 * libdragon 69d4326 calls the most recently registered AI handler first,
 * before it releases the completed buffer. A free slot at that point
 * means the game missed a refill (e.g. during world generation).
 * The interrupt can safely finish that work without using the RSP. */
static volatile bool pcm_writing;

static void kengine_mix_pcm(KenginePcmVoice *channels, int32_t *mix,
                            int16_t *buffer, size_t samples) {
    while (samples) {
        int n = samples > 128 ? 128 : (int)samples;
        memset(mix, 0, n * sizeof(*mix));
        for (int i = 0; i < KENGINE_AUDIO_NUM_CHANNELS; ++i)
            kengine_pcm_add(&channels[i], mix, n);
        for (int i = 0; i < n; ++i) {
            int16_t sample = kengine_pcm_output(mix[i]);
            *buffer++ = sample;
            *buffer++ = sample;
        }
        samples -= n;
    }
}

static void kengine_fill_audio(void) {
    // A refill already in progress owns both the voice cursors and the
    // SDK write pointer. It will queue its block as soon as it finishes.
    if (pcm_writing) return;
    pcm_writing = true;
    if (audio_can_write()) {
        static int32_t mix[128];
        int16_t *buffer = audio_write_begin();
        kengine_mix_pcm(voices, mix, buffer, audio_get_buffer_length());
        audio_write_end();
    }
    pcm_writing = false;
}

static void kengine_audio_init(void) {
    audio_init(KENGINE_AUDIO_SAMPLE_RATE, 3);
    audio_write_silence();
    audio_write_silence();
    register_AI_handler(kengine_fill_audio);
}

static void kengine_pcm_command(int type, int id, int volume) {
    KenginePcmVoice *music = &voices[KENGINE_AUDIO_MUSIC_CHANNEL];
    if (type == KENGINE_AUDIO_STOP_MUSIC) {
        if (music_id && (!id || id == music_id)) {
            kengine_pcm_start(music, NULL, 0, 0, false);
            music_id = 0;
        }
        return;
    }
    bool loop = type == KENGINE_AUDIO_LOOP_MUSIC;
    if (!loop && type != KENGINE_AUDIO_PLAY_SOUND) return;
    if (loop && music_id && music_id == id) {
        kengine_pcm_volume(music, volume);
        return;
    }
    const KengineN64SoundAsset *asset = kengine_n64_find_sound_asset(id);
    if (!asset) return;
    int ch = loop ? KENGINE_AUDIO_MUSIC_CHANNEL :
        kengine_voice(KENGINE_AUDIO_NUM_CHANNELS, kengine_voice_remaining);
    kengine_pcm_start(&voices[ch], (const int16_t *)asset->data_start,
        (int)(asset->data_end - asset->data_start) / 2, volume, loop);
    if (loop) music_id = id;
}
#else
/* In-memory PCM waveform for the RSP mixer */
typedef struct {
    waveform_t wave;
    const int16_t* samples;
    int num_samples;
} kengine_pcm_wave_t;

static void kengine_pcm_read(void* ctx, samplebuffer_t* sbuf, int wpos, int wlen, bool seeking) {
    (void)seeking;
    kengine_pcm_wave_t* pcm = (kengine_pcm_wave_t*)ctx;
    int16_t* dest = (int16_t*)samplebuffer_append(sbuf, wlen);
    kengine_copy_pcm(dest, wlen, pcm->samples, pcm->num_samples, wpos, pcm->wave.loop_len > 0);
}

static kengine_pcm_wave_t g_sound_waves[KENGINE_AUDIO_NUM_CHANNELS];
static int g_current_music_asset_id = 0;
static int g_current_music_volume = -1;

#ifdef KENGINE_N64_USE_GL
/* The RSP mixer cannot enter high priority mode while glNewList is recording
 * a block. Fill GL games' buffers synchronously between scenes, never in AI. */
static void kengine_fill_audio(void) {
    for (int i = 0; i < 4 && audio_can_write(); ++i) {
        short* buffer = audio_write_begin();
        mixer_poll(buffer, audio_get_buffer_length());
        audio_write_end();
    }
}
#else
static void kengine_audio_callback(int16_t* buffer, size_t nsamples) {
    mixer_poll(buffer, nsamples);
}
#endif

static void kengine_audio_init(void) {
    audio_init(KENGINE_AUDIO_SAMPLE_RATE, 4);
    mixer_init(KENGINE_AUDIO_NUM_CHANNELS);
#ifndef KENGINE_N64_USE_GL
    audio_set_buffer_callback(kengine_audio_callback);
#endif
    audio_write_silence();
}

static bool kengine_play_audio_asset(int asset_id, int channel, int volume, bool loop, const char* name) {
    const KengineN64SoundAsset* asset = kengine_n64_find_sound_asset(asset_id);
    if (!asset) return false;

    const int16_t* samples = (const int16_t*)asset->data_start;
    int byte_count = (int)(asset->data_end - asset->data_start);
    int num_samples = byte_count / 2;

    mixer_ch_stop(channel);

    /* Set up a resident PCM waveform for the mixer */
    kengine_pcm_wave_t* pcm = &g_sound_waves[channel];
    memset(pcm, 0, sizeof(*pcm));
    pcm->samples = samples;
    pcm->num_samples = num_samples;

    pcm->wave.name = name;
    pcm->wave.bits = 16;
    pcm->wave.channels = 1;
    pcm->wave.frequency = KENGINE_AUDIO_SAMPLE_RATE;
    pcm->wave.len = num_samples;
    pcm->wave.loop_len = loop ? num_samples : 0;
    pcm->wave.read = kengine_pcm_read;
    pcm->wave.ctx = pcm;

    float vol = (float)volume / 255.0f;
    mixer_ch_set_vol(channel, vol, vol);
    mixer_ch_play(channel, &pcm->wave);
    return true;
}

#ifdef KENGINE_N64_USE_GL
static int kengine_voice_remaining(int ch) {
    if (!mixer_ch_playing(ch)) return 0;
    return g_sound_waves[ch].num_samples - (int)mixer_ch_get_pos(ch);
}
#endif

static void kengine_play_sound(int asset_id, int volume) {
#ifdef KENGINE_N64_USE_GL
    int ch = kengine_voice(KENGINE_AUDIO_NUM_CHANNELS, kengine_voice_remaining);
#else
    static int next_channel = KENGINE_AUDIO_FIRST_SOUND_CHANNEL;
    int ch = next_channel;
    next_channel++;
    if (next_channel >= KENGINE_AUDIO_NUM_CHANNELS) {
        next_channel = KENGINE_AUDIO_FIRST_SOUND_CHANNEL;
    }
#endif

    kengine_play_audio_asset(asset_id, ch, volume, false, "kengine_sfx");
}

static void kengine_loop_music(int asset_id, int volume) {
    if (g_current_music_asset_id == asset_id) {
        if (g_current_music_volume != volume) {
            float vol = (float)volume / 255.0f;
            mixer_ch_set_vol(KENGINE_AUDIO_MUSIC_CHANNEL, vol, vol);
            g_current_music_volume = volume;
        }
        return;
    }

    if (kengine_play_audio_asset(asset_id, KENGINE_AUDIO_MUSIC_CHANNEL, volume, true, "kengine_music")) {
        g_current_music_asset_id = asset_id;
        g_current_music_volume = volume;
    }
}

static void kengine_stop_music(int asset_id) {
    if (g_current_music_asset_id == 0) {
        return;
    }
    if (asset_id != 0 && asset_id != g_current_music_asset_id) {
        return;
    }

    mixer_ch_stop(KENGINE_AUDIO_MUSIC_CHANNEL);
    g_current_music_asset_id = 0;
    g_current_music_volume = -1;
}

#endif

static void execute_audio_commands(int* commands, int command_count) {
#ifdef KENGINE_N64_CPU_MIXER
    // Publish all voices of one musical tick together to the AI callback.
    disable_interrupts();
#endif
    for (int i = 0; i < command_count; i++) {
        int base = i * KENGINE_AUDIO_FIELD_COUNT;
        int type = commands[base + KENGINE_AUDIO_FIELD_TYPE];
        int asset_id = commands[base + KENGINE_AUDIO_FIELD_ASSET_ID];
        int volume = commands[base + KENGINE_AUDIO_FIELD_VOLUME];

#ifdef KENGINE_N64_CPU_MIXER
        kengine_pcm_command(type, asset_id, volume);
#else
        switch (type) {
            case KENGINE_AUDIO_LOOP_MUSIC:
                kengine_loop_music(asset_id, volume);
                break;
            case KENGINE_AUDIO_PLAY_SOUND:
                kengine_play_sound(asset_id, volume);
                break;
            case KENGINE_AUDIO_STOP_MUSIC:
                kengine_stop_music(asset_id);
                break;
            default:
                break;
        }
#endif
    }
#ifdef KENGINE_N64_CPU_MIXER
    enable_interrupts();
#endif
}
#endif

/* An emulator can repeat the exact CPU tick count on every cold boot. */
#ifdef KENGINE_N64_RTC
static uint32_t boot_seconds;
#endif

int kengine_n64_session_seed(void) {
#if __has_include(<entropy.h>)
    uint32_t seed = getentropy32();
#else
    uint32_t seed = (uint32_t)get_ticks();
#endif
#ifdef KENGINE_N64_RTC
    seed ^= boot_seconds;
#endif
    return (int)seed;
}

/* Storage: backed by in-memory slots (EEPROM/SRAM persistence TODO) */
typedef struct {
    char key[KENGINE_N64_STORAGE_KEY_MAX];
    unsigned char data[KENGINE_N64_STORAGE_VALUE_MAX];
    int size;
    int used;
} KengineN64StorageSlot;

static KengineN64StorageSlot g_storage_slots[KENGINE_N64_STORAGE_MAX_SLOTS];

static int storage_find_slot(const char* key) {
    for (int i = 0; i < KENGINE_N64_STORAGE_MAX_SLOTS; ++i) {
        if (g_storage_slots[i].used && strncmp(g_storage_slots[i].key, key, KENGINE_N64_STORAGE_KEY_MAX) == 0) {
            return i;
        }
    }
    return -1;
}

static int storage_find_free_slot(void) {
    for (int i = 0; i < KENGINE_N64_STORAGE_MAX_SLOTS; ++i) {
        if (!g_storage_slots[i].used) {
            return i;
        }
    }
    return -1;
}

int kengine_n64_storage_load(const char* key, void* destination, int max_bytes) {
    if (!key || !destination || max_bytes <= 0) return -1;

    int slot = storage_find_slot(key);
    if (slot < 0) return -1;

    int copy_size = g_storage_slots[slot].size;
    if (copy_size > max_bytes) copy_size = max_bytes;

    memcpy(destination, g_storage_slots[slot].data, copy_size);
    return copy_size;
}

int kengine_n64_storage_save(const char* key, const void* data, int size) {
    if (!key) return 0;
    if (size < 0 || size > KENGINE_N64_STORAGE_VALUE_MAX) return 0;

    int slot = storage_find_slot(key);
    if (slot < 0) {
        slot = storage_find_free_slot();
        if (slot < 0) return 0;
    }

    strncpy(g_storage_slots[slot].key, key, KENGINE_N64_STORAGE_KEY_MAX - 1);
    g_storage_slots[slot].key[KENGINE_N64_STORAGE_KEY_MAX - 1] = '\0';

    if (data && size > 0) {
        memcpy(g_storage_slots[slot].data, data, size);
    }
    g_storage_slots[slot].size = size;
    g_storage_slots[slot].used = 1;

    return 1;
}

int kengine_n64_storage_delete(const char* key) {
    if (!key) return 0;

    int slot = storage_find_slot(key);
    if (slot < 0) return 0;

    g_storage_slots[slot].used = 0;
    g_storage_slots[slot].key[0] = '\0';
    g_storage_slots[slot].size = 0;

    return 1;
}

int kengine_n64_storage_exists(const char* key) {
    if (!key) return 0;
    return storage_find_slot(key) >= 0 ? 1 : 0;
}

/* 5x7 bitmap font (printable ASCII 32-127) */
static const unsigned char kengine_font[96][7] = {
    {0x00,0x00,0x00,0x00,0x00,0x00,0x00}, /* space */
    {0x04,0x04,0x04,0x04,0x04,0x00,0x04}, /* ! */
    {0x0A,0x0A,0x00,0x00,0x00,0x00,0x00}, /* " */
    {0x0A,0x1F,0x0A,0x0A,0x1F,0x0A,0x00}, /* # */
    {0x04,0x0F,0x14,0x0E,0x05,0x1E,0x04}, /* $ */
    {0x18,0x19,0x02,0x04,0x08,0x13,0x03}, /* % */
    {0x08,0x14,0x14,0x08,0x15,0x12,0x0D}, /* & */
    {0x04,0x04,0x00,0x00,0x00,0x00,0x00}, /* ' */
    {0x02,0x04,0x08,0x08,0x08,0x04,0x02}, /* ( */
    {0x08,0x04,0x02,0x02,0x02,0x04,0x08}, /* ) */
    {0x00,0x04,0x15,0x0E,0x15,0x04,0x00}, /* * */
    {0x00,0x04,0x04,0x1F,0x04,0x04,0x00}, /* + */
    {0x00,0x00,0x00,0x00,0x00,0x04,0x08}, /* , */
    {0x00,0x00,0x00,0x1F,0x00,0x00,0x00}, /* - */
    {0x00,0x00,0x00,0x00,0x00,0x00,0x04}, /* . */
    {0x01,0x02,0x02,0x04,0x08,0x08,0x10}, /* / */
    {0x0E,0x11,0x13,0x15,0x19,0x11,0x0E}, /* 0 */
    {0x04,0x0C,0x04,0x04,0x04,0x04,0x0E}, /* 1 */
    {0x0E,0x11,0x01,0x06,0x08,0x10,0x1F}, /* 2 */
    {0x0E,0x11,0x01,0x06,0x01,0x11,0x0E}, /* 3 */
    {0x02,0x06,0x0A,0x12,0x1F,0x02,0x02}, /* 4 */
    {0x1F,0x10,0x1E,0x01,0x01,0x11,0x0E}, /* 5 */
    {0x06,0x08,0x10,0x1E,0x11,0x11,0x0E}, /* 6 */
    {0x1F,0x01,0x02,0x04,0x08,0x08,0x08}, /* 7 */
    {0x0E,0x11,0x11,0x0E,0x11,0x11,0x0E}, /* 8 */
    {0x0E,0x11,0x11,0x0F,0x01,0x02,0x0C}, /* 9 */
    {0x00,0x00,0x04,0x00,0x00,0x04,0x00}, /* : */
    {0x00,0x00,0x04,0x00,0x00,0x04,0x08}, /* ; */
    {0x02,0x04,0x08,0x10,0x08,0x04,0x02}, /* < */
    {0x00,0x00,0x1F,0x00,0x1F,0x00,0x00}, /* = */
    {0x08,0x04,0x02,0x01,0x02,0x04,0x08}, /* > */
    {0x0E,0x11,0x01,0x06,0x04,0x00,0x04}, /* ? */
    {0x0E,0x11,0x17,0x15,0x17,0x10,0x0E}, /* @ */
    {0x0E,0x11,0x11,0x1F,0x11,0x11,0x11}, /* A */
    {0x1E,0x11,0x11,0x1E,0x11,0x11,0x1E}, /* B */
    {0x0E,0x11,0x10,0x10,0x10,0x11,0x0E}, /* C */
    {0x1E,0x11,0x11,0x11,0x11,0x11,0x1E}, /* D */
    {0x1F,0x10,0x10,0x1E,0x10,0x10,0x1F}, /* E */
    {0x1F,0x10,0x10,0x1E,0x10,0x10,0x10}, /* F */
    {0x0E,0x11,0x10,0x17,0x11,0x11,0x0F}, /* G */
    {0x11,0x11,0x11,0x1F,0x11,0x11,0x11}, /* H */
    {0x0E,0x04,0x04,0x04,0x04,0x04,0x0E}, /* I */
    {0x07,0x02,0x02,0x02,0x02,0x12,0x0C}, /* J */
    {0x11,0x12,0x14,0x18,0x14,0x12,0x11}, /* K */
    {0x10,0x10,0x10,0x10,0x10,0x10,0x1F}, /* L */
    {0x11,0x1B,0x15,0x15,0x11,0x11,0x11}, /* M */
    {0x11,0x19,0x15,0x13,0x11,0x11,0x11}, /* N */
    {0x0E,0x11,0x11,0x11,0x11,0x11,0x0E}, /* O */
    {0x1E,0x11,0x11,0x1E,0x10,0x10,0x10}, /* P */
    {0x0E,0x11,0x11,0x11,0x15,0x12,0x0D}, /* Q */
    {0x1E,0x11,0x11,0x1E,0x14,0x12,0x11}, /* R */
    {0x0E,0x11,0x10,0x0E,0x01,0x11,0x0E}, /* S */
    {0x1F,0x04,0x04,0x04,0x04,0x04,0x04}, /* T */
    {0x11,0x11,0x11,0x11,0x11,0x11,0x0E}, /* U */
    {0x11,0x11,0x11,0x11,0x0A,0x0A,0x04}, /* V */
    {0x11,0x11,0x11,0x15,0x15,0x1B,0x11}, /* W */
    {0x11,0x11,0x0A,0x04,0x0A,0x11,0x11}, /* X */
    {0x11,0x11,0x0A,0x04,0x04,0x04,0x04}, /* Y */
    {0x1F,0x01,0x02,0x04,0x08,0x10,0x1F}, /* Z */
    {0x0E,0x08,0x08,0x08,0x08,0x08,0x0E}, /* [ */
    {0x10,0x08,0x08,0x04,0x02,0x02,0x01}, /* backslash */
    {0x0E,0x02,0x02,0x02,0x02,0x02,0x0E}, /* ] */
    {0x04,0x0A,0x11,0x00,0x00,0x00,0x00}, /* ^ */
    {0x00,0x00,0x00,0x00,0x00,0x00,0x1F}, /* _ */
    {0x08,0x04,0x00,0x00,0x00,0x00,0x00}, /* ` */
    {0x00,0x00,0x0E,0x01,0x0F,0x11,0x0F}, /* a */
    {0x10,0x10,0x1E,0x11,0x11,0x11,0x1E}, /* b */
    {0x00,0x00,0x0E,0x11,0x10,0x11,0x0E}, /* c */
    {0x01,0x01,0x0F,0x11,0x11,0x11,0x0F}, /* d */
    {0x00,0x00,0x0E,0x11,0x1F,0x10,0x0E}, /* e */
    {0x06,0x08,0x1E,0x08,0x08,0x08,0x08}, /* f */
    {0x00,0x00,0x0F,0x11,0x0F,0x01,0x0E}, /* g */
    {0x10,0x10,0x1E,0x11,0x11,0x11,0x11}, /* h */
    {0x04,0x00,0x0C,0x04,0x04,0x04,0x0E}, /* i */
    {0x02,0x00,0x06,0x02,0x02,0x12,0x0C}, /* j */
    {0x10,0x10,0x12,0x14,0x18,0x14,0x12}, /* k */
    {0x0C,0x04,0x04,0x04,0x04,0x04,0x0E}, /* l */
    {0x00,0x00,0x1A,0x15,0x15,0x11,0x11}, /* m */
    {0x00,0x00,0x1E,0x11,0x11,0x11,0x11}, /* n */
    {0x00,0x00,0x0E,0x11,0x11,0x11,0x0E}, /* o */
    {0x00,0x00,0x1E,0x11,0x1E,0x10,0x10}, /* p */
    {0x00,0x00,0x0F,0x11,0x0F,0x01,0x01}, /* q */
    {0x00,0x00,0x16,0x19,0x10,0x10,0x10}, /* r */
    {0x00,0x00,0x0F,0x10,0x0E,0x01,0x1E}, /* s */
    {0x08,0x08,0x1E,0x08,0x08,0x09,0x06}, /* t */
    {0x00,0x00,0x11,0x11,0x11,0x11,0x0F}, /* u */
    {0x00,0x00,0x11,0x11,0x11,0x0A,0x04}, /* v */
    {0x00,0x00,0x11,0x11,0x15,0x15,0x0A}, /* w */
    {0x00,0x00,0x11,0x0A,0x04,0x0A,0x11}, /* x */
    {0x00,0x00,0x11,0x11,0x0F,0x01,0x0E}, /* y */
    {0x00,0x00,0x1F,0x02,0x04,0x08,0x1F}, /* z */
    {0x02,0x04,0x04,0x08,0x04,0x04,0x02}, /* { */
    {0x04,0x04,0x04,0x04,0x04,0x04,0x04}, /* | */
    {0x08,0x04,0x04,0x02,0x04,0x04,0x08}, /* } */
    {0x00,0x00,0x08,0x15,0x02,0x00,0x00}, /* ~ */
    {0x00,0x00,0x00,0x00,0x00,0x00,0x00}, /* DEL */
};

static uint32_t kengine_rgba_to_color(int rgba) {
    uint8_t r = rgba & 0xFF;
    uint8_t g = (rgba >> 8) & 0xFF;
    uint8_t b = (rgba >> 16) & 0xFF;
    uint8_t a = (rgba >> 24) & 0xFF;
    return graphics_make_color(r, g, b, a);
}

static void draw_clipped_box(surface_t* disp, int x, int y, int width, int height, uint32_t c) {
    int x0 = x < 0 ? 0 : x;
    int y0 = y < 0 ? 0 : y;
    int x1 = x + width;
    int y1 = y + height;
    if (x1 > FB_WIDTH) x1 = FB_WIDTH;
    if (y1 > FB_HEIGHT) y1 = FB_HEIGHT;

    if (x0 >= x1 || y0 >= y1) return;

    graphics_draw_box(disp, x0, y0, x1 - x0, y1 - y0, c);
}

static void draw_rect(surface_t* disp, int x, int y, int width, int height, int color) {
    draw_clipped_box(disp, x, y, width, height, kengine_rgba_to_color(color));
}

#if KENGINE_N64_USE_RDPQ_RENDER
static color_t kengine_rgba_to_rdpq_color(int rgba) {
    uint8_t r = rgba & 0xFF;
    uint8_t g = (rgba >> 8) & 0xFF;
    uint8_t b = (rgba >> 16) & 0xFF;
    uint8_t a = (rgba >> 24) & 0xFF;
    return RGBA32(r, g, b, a);
}

typedef enum {
    KENGINE_RDPQ_MODE_NONE = 0,
    KENGINE_RDPQ_MODE_FILL = 1,
    KENGINE_RDPQ_MODE_FLAT_TRIANGLE = 2,
    KENGINE_RDPQ_MODE_ZBUF_TRIANGLE = 3,
} KengineRdpqMode;

static int g_rdpq_attached = 0;
static KengineRdpqMode g_rdpq_mode = KENGINE_RDPQ_MODE_NONE;
static surface_t g_zbuffer;
static int g_zbuffer_allocated = 0;

static void kengine_ensure_zbuffer(void) {
    if (!g_zbuffer_allocated) {
        g_zbuffer = surface_alloc(FMT_RGBA16, FB_WIDTH, FB_HEIGHT);
        g_zbuffer_allocated = 1;
    }
}

static void rdpq_begin(surface_t* disp) {
    if (g_rdpq_attached) {
        return;
    }
    rdpq_attach(disp, NULL);
    g_rdpq_attached = 1;
    g_rdpq_mode = KENGINE_RDPQ_MODE_NONE;
}

static void rdpq_begin_zbuf(surface_t* disp) {
    if (g_rdpq_attached) {
        return;
    }
    kengine_ensure_zbuffer();
    rdpq_attach(disp, &g_zbuffer);
    rdpq_clear_z(0xFFFC);
    g_rdpq_attached = 1;
    g_rdpq_mode = KENGINE_RDPQ_MODE_NONE;
}

static void rdpq_flush(void) {
    if (!g_rdpq_attached) {
        return;
    }
    rdpq_detach_wait();
    g_rdpq_attached = 0;
    g_rdpq_mode = KENGINE_RDPQ_MODE_NONE;
}

static void rdpq_prepare_fill(color_t color) {
    if (g_rdpq_mode != KENGINE_RDPQ_MODE_FILL) {
        rdpq_set_mode_fill(color);
        g_rdpq_mode = KENGINE_RDPQ_MODE_FILL;
    } else {
        rdpq_set_fill_color(color);
    }
}

static void rdpq_prepare_flat_triangle(void) {
    if (g_rdpq_mode == KENGINE_RDPQ_MODE_FLAT_TRIANGLE) {
        return;
    }
    rdpq_set_mode_standard();
    rdpq_mode_combiner(RDPQ_COMBINER_FLAT);
    g_rdpq_mode = KENGINE_RDPQ_MODE_FLAT_TRIANGLE;
}

static void rdpq_prepare_zbuf_triangle(void) {
    if (g_rdpq_mode == KENGINE_RDPQ_MODE_ZBUF_TRIANGLE) {
        return;
    }
    rdpq_set_mode_standard();
    rdpq_mode_combiner(RDPQ_COMBINER_FLAT);
    rdpq_mode_zbuf(true, true);
    g_rdpq_mode = KENGINE_RDPQ_MODE_ZBUF_TRIANGLE;
}

static void draw_rect_rdpq(surface_t* disp, int x, int y, int width, int height, int color) {
    int x0 = x < 0 ? 0 : x;
    int y0 = y < 0 ? 0 : y;
    int x1 = x + width;
    int y1 = y + height;
    if (x1 > FB_WIDTH) x1 = FB_WIDTH;
    if (y1 > FB_HEIGHT) y1 = FB_HEIGHT;

    if (x0 >= x1 || y0 >= y1) return;

    rdpq_begin(disp);
    rdpq_prepare_fill(kengine_rgba_to_rdpq_color(color));
    rdpq_fill_rectangle(x0, y0, x1, y1);
}

static void clear_rdpq(surface_t* disp, int color) {
    rdpq_begin(disp);
    rdpq_prepare_fill(kengine_rgba_to_rdpq_color(color));
    rdpq_fill_rectangle(0, 0, FB_WIDTH, FB_HEIGHT);
}
#endif

static int line_clip_outcode(int x, int y) {
    int code = 0;
    if (x < 0) code |= 1;
    else if (x >= FB_WIDTH) code |= 2;
    if (y < 0) code |= 4;
    else if (y >= FB_HEIGHT) code |= 8;
    return code;
}

static int clip_line_to_screen(int* x0, int* y0, int* x1, int* y1) {
    int out0 = line_clip_outcode(*x0, *y0);
    int out1 = line_clip_outcode(*x1, *y1);

    while (1) {
        if ((out0 | out1) == 0) {
            return 1;
        }
        if ((out0 & out1) != 0) {
            return 0;
        }

        int out = out0 != 0 ? out0 : out1;
        int x = 0;
        int y = 0;

        if ((out & 8) != 0) {
            if (*y1 == *y0) return 0;
            y = FB_HEIGHT - 1;
            x = *x0 + (int)(((long long)(*x1 - *x0) * (y - *y0)) / (*y1 - *y0));
        } else if ((out & 4) != 0) {
            if (*y1 == *y0) return 0;
            y = 0;
            x = *x0 + (int)(((long long)(*x1 - *x0) * (y - *y0)) / (*y1 - *y0));
        } else if ((out & 2) != 0) {
            if (*x1 == *x0) return 0;
            x = FB_WIDTH - 1;
            y = *y0 + (int)(((long long)(*y1 - *y0) * (x - *x0)) / (*x1 - *x0));
        } else if ((out & 1) != 0) {
            if (*x1 == *x0) return 0;
            x = 0;
            y = *y0 + (int)(((long long)(*y1 - *y0) * (x - *x0)) / (*x1 - *x0));
        }

        if (out == out0) {
            *x0 = x;
            *y0 = y;
            out0 = line_clip_outcode(*x0, *y0);
        } else {
            *x1 = x;
            *y1 = y;
            out1 = line_clip_outcode(*x1, *y1);
        }
    }
}

static void draw_line(surface_t* disp, int x0, int y0, int x1, int y1, int color) {
    if (!clip_line_to_screen(&x0, &y0, &x1, &y1)) {
        return;
    }

    uint32_t c = kengine_rgba_to_color(color);
    graphics_draw_line(disp, x0, y0, x1, y1, c);
}

static void swap_int(int* a, int* b) {
    int value = *a;
    *a = *b;
    *b = value;
}

static int clamp_int_to_range(int value, int minimum, int maximum) {
    if (value < minimum) return minimum;
    if (value > maximum) return maximum;
    return value;
}

static int interpolate_triangle_x(int x0, int y0, int x1, int y1, int y) {
    if (y0 == y1) return x0;
    return x0 + (int)((((long long)x1 - (long long)x0) * ((long long)y - (long long)y0)) / ((long long)y1 - (long long)y0));
}

static void draw_triangle_span(surface_t* disp, int y, int x0, int x1, uint32_t color) {
    if (y < 0 || y >= FB_HEIGHT) return;
    if (x0 > x1) swap_int(&x0, &x1);
    if (x1 < 0 || x0 >= FB_WIDTH) return;

    x0 = clamp_int_to_range(x0, 0, FB_WIDTH - 1);
    x1 = clamp_int_to_range(x1, 0, FB_WIDTH - 1);
    graphics_draw_box(disp, x0, y, x1 - x0 + 1, 1, color);
}

static void draw_triangle(surface_t* disp, int x0, int y0, int x1, int y1, int x2, int y2, int color) {
    if ((y0 < 0 && y1 < 0 && y2 < 0) || (y0 >= FB_HEIGHT && y1 >= FB_HEIGHT && y2 >= FB_HEIGHT)) return;
    if ((x0 < 0 && x1 < 0 && x2 < 0) || (x0 >= FB_WIDTH && x1 >= FB_WIDTH && x2 >= FB_WIDTH)) return;

    if (y0 > y1) {
        swap_int(&x0, &x1);
        swap_int(&y0, &y1);
    }
    if (y1 > y2) {
        swap_int(&x1, &x2);
        swap_int(&y1, &y2);
    }
    if (y0 > y1) {
        swap_int(&x0, &x1);
        swap_int(&y0, &y1);
    }

    uint32_t native_color = kengine_rgba_to_color(color);
    if (y0 == y2) {
        int left = x0;
        int right = x0;
        if (x1 < left) left = x1;
        if (x2 < left) left = x2;
        if (x1 > right) right = x1;
        if (x2 > right) right = x2;
        draw_triangle_span(disp, y0, left, right, native_color);
        return;
    }

    int y_start = clamp_int_to_range(y0, 0, FB_HEIGHT - 1);
    int y_end = clamp_int_to_range(y2, 0, FB_HEIGHT - 1);
    for (int y = y_start; y <= y_end; ++y) {
        int long_x = interpolate_triangle_x(x0, y0, x2, y2, y);
        int short_x = y < y1
            ? interpolate_triangle_x(x0, y0, x1, y1, y)
            : interpolate_triangle_x(x1, y1, x2, y2, y);
        draw_triangle_span(disp, y, long_x, short_x, native_color);
    }
}

#if KENGINE_N64_USE_RDPQ_RENDER
static void draw_triangle_rdpq(surface_t* disp, int x0, int y0, int x1, int y1, int x2, int y2, int color) {
    if ((y0 < 0 && y1 < 0 && y2 < 0) || (y0 >= FB_HEIGHT && y1 >= FB_HEIGHT && y2 >= FB_HEIGHT)) return;
    if ((x0 < 0 && x1 < 0 && x2 < 0) || (x0 >= FB_WIDTH && x1 >= FB_WIDTH && x2 >= FB_WIDTH)) return;

    rdpq_begin(disp);
    rdpq_prepare_flat_triangle();
    rdpq_set_prim_color(kengine_rgba_to_rdpq_color(color));

    float v1[] = { (float)x0, (float)y0 };
    float v2[] = { (float)x1, (float)y1 };
    float v3[] = { (float)x2, (float)y2 };
    rdpq_triangle(&TRIFMT_FILL, v1, v2, v3);
}
#endif

static void draw_text(surface_t* disp, const char* text, int x, int y, uint32_t color, int scale) {
    if (!text) return;
    if (scale < 1) scale = 1;

    int cursor_x = x;
    int cursor_y = y;

    for (const char* p = text; *p; ++p) {
        unsigned char ch = (unsigned char)*p;
        if (ch == '\n') {
            cursor_x = x;
            cursor_y += 8 * scale;
            continue;
        }
        if (ch < 32 || ch > 127) ch = '?';

        const unsigned char* glyph = kengine_font[ch - 32];

        for (int row = 0; row < 7; ++row) {
            unsigned char bits = glyph[row];
            for (int col = 0; col < 5; ++col) {
                if (bits & (0x10 >> col)) {
                    int px = cursor_x + col * scale;
                    int py = cursor_y + row * scale;
                    if (scale == 1) {
                        if (px >= 0 && px < FB_WIDTH && py >= 0 && py < FB_HEIGHT) {
                            graphics_draw_pixel(disp, px, py, color);
                        }
                    } else {
                        draw_clipped_box(disp, px, py, scale, scale, color);
                    }
                }
            }
        }
        cursor_x += 6 * scale;
    }
}

static void draw_text_rgba(surface_t* disp, const char* text, int x, int y, int color, int scale) {
    draw_text(disp, text, x, y, kengine_rgba_to_color(color), scale);
}

typedef struct {
    int kotlin_us;
    int render_us;
    int native_audio_us;
    int total_us;
} KengineFrameTiming;

/* A phase spans less than one hardware counter wrap. Keep only the low
 * 32 bits across O32 Kotlin calls and compute the wrap-safe difference. */
static int elapsed_us(uint32_t start, uint32_t end) {
    return TIMER_MICROS(TICKS_DISTANCE(start, end));
}

/* ---------------------------------------------------------------------------
 * Native 3D world renderer — projects vertices in C, renders via rdpq/software
 * --------------------------------------------------------------------------- */
#ifdef KENGINE_N64_WORLD_MESH

#define WORLD3D_TRIG_SCALE 4096
#define WORLD3D_ANGLE_FULL 1024
#define WORLD3D_ANGLE_RIGHT (WORLD3D_ANGLE_FULL / 4)
#define WORLD3D_NEAR_PLANE 8
#define WORLD3D_OFFSCREEN 128
#define WORLD3D_COORD_LIMIT 2048
#define WORLD3D_DEGENERATE_AREA 2
#define WORLD3D_MAX_VERTICES 6500
#define WORLD3D_MAX_VISIBLE 2200
#define WORLD3D_DEPTH_BUCKETS 64

static int w3d_screen_x[WORLD3D_MAX_VERTICES];
static int w3d_screen_y[WORLD3D_MAX_VERTICES];
static int w3d_screen_z[WORLD3D_MAX_VERTICES];
static int w3d_view_x[WORLD3D_MAX_VERTICES];
static int w3d_view_y[WORLD3D_MAX_VERTICES];
static int w3d_view_z[WORLD3D_MAX_VERTICES];
static int w3d_visible[WORLD3D_MAX_VERTICES];
static int w3d_vis_tri[WORLD3D_MAX_VISIBLE];
static int w3d_vis_area[WORLD3D_MAX_VISIBLE];
static int w3d_bucket_head[WORLD3D_DEPTH_BUCKETS];
static int w3d_bucket_tail[WORLD3D_DEPTH_BUCKETS];
static int w3d_bucket_next[WORLD3D_MAX_VISIBLE];

/* GL-based 3D world renderer — hardware vertex transform, clipping, Z-buffer */
#ifdef KENGINE_N64_USE_GL

/* Legacy mesh headers have no count. Keep one legal array slot for room-only builds. */
#ifndef KENGINE_N64_RESIDENT_MESH_COUNT
#define KENGINE_N64_RESIDENT_MESH_COUNT 16
#endif
#if KENGINE_N64_RESIDENT_MESH_COUNT < 0 || KENGINE_N64_RESIDENT_MESH_COUNT > 64
#error "Resident mesh count exceeds the N64World budget"
#endif
#define WORLD3D_GL_MAX_MESHES (KENGINE_N64_RESIDENT_MESH_COUNT > 0 ? KENGINE_N64_RESIDENT_MESH_COUNT : 1)
#define WORLD3D_GL_MAX_TEXTURES 32

/* Generated positions use integer game units and UVs use 1/1024 units. Pack
 * both into libdragon's signed 16-bit fixed-point vertex format. Positions are
 * interpreted as 7-fractional-bit values, then scaled from 1/128 to the GL
 * world's 1/100 coordinate system by the model matrix. */
#define WORLD3D_GL_VERTEX_PRECISION 7
#define WORLD3D_GL_TEXCOORD_PRECISION 10
#define WORLD3D_GL_PACKED_VERTEX_SCALE (128.0f / 100.0f)

typedef struct {
    const KengineWorldMesh* mesh;
    GLuint textures[WORLD3D_GL_MAX_TEXTURES];
    int texture_count;
    int textures_initialized;
    GLuint display_list;
} KengineWorldGlResources;

static KengineWorldGlResources w3d_gl_resources[WORLD3D_GL_MAX_MESHES];
static int w3d_gl_resource_count = 0;
static int w3d_gl_dropped = 0;
#ifdef KENGINE_N64_ROOM_PACK
#include "kengine_n64_rooms.h"
#endif
static int w3d_gl_projection_set = 0;
static int w3d_gl_projection_distance = -1;

#define WORLD3D_GL_SCALE (1.0f / 100.0f)

static void w3d_gl_setup_projection(int projection_distance) {
    if (projection_distance <= 0) projection_distance = 200;
    if (w3d_gl_projection_set && w3d_gl_projection_distance == projection_distance) return;
    float aspect = 320.0f / 240.0f;
    float near = 0.2f;
    float far = 200.0f;
    /* Preserve the original 90-degree vertical view at the default value of
     * 200 while allowing games to zoom through the portable command field. */
    float half_height = near * (200.0f / (float)projection_distance);
    float half_width = half_height * aspect;
    glMatrixMode(GL_PROJECTION);
    glLoadIdentity();
    glFrustum(-half_width, half_width, -half_height, half_height, near, far);
    glMatrixMode(GL_MODELVIEW);
    glLoadIdentity();
    w3d_gl_projection_set = 1;
    w3d_gl_projection_distance = projection_distance;
}

static KengineWorldGlResources* w3d_gl_get_resources(const KengineWorldMesh* mesh) {
    for (int i = 0; i < w3d_gl_resource_count; i++) {
        if (w3d_gl_resources[i].mesh == mesh) return &w3d_gl_resources[i];
    }
    if (w3d_gl_resource_count >= WORLD3D_GL_MAX_MESHES) return NULL;
    KengineWorldGlResources* resources = &w3d_gl_resources[w3d_gl_resource_count++];
    memset(resources, 0, sizeof(*resources));
    resources->mesh = mesh;
    return resources;
}

static GLint w3d_gl_texture_wrap(int wrap) {
    switch (wrap) {
        case KENGINE_WORLD_TEXTURE_CLAMP_TO_EDGE:
            /* libdragon's N64 GL exposes edge clamping as GL_CLAMP. */
            return GL_CLAMP;
        case KENGINE_WORLD_TEXTURE_MIRRORED_REPEAT:
            return GL_MIRRORED_REPEAT_ARB;
        default:
            return GL_REPEAT;
    }
}

static void w3d_gl_init_textures(KengineWorldGlResources* resources) {
    const KengineWorldMesh* mesh = resources->mesh;
    if (resources->textures_initialized || !mesh->textures) return;
    resources->texture_count = mesh->texture_count < WORLD3D_GL_MAX_TEXTURES
        ? mesh->texture_count : WORLD3D_GL_MAX_TEXTURES;
    for (int resource_index = 0; resource_index < w3d_gl_resource_count; resource_index++) {
        KengineWorldGlResources* shared = &w3d_gl_resources[resource_index];
        if (shared != resources &&
            shared->textures_initialized &&
            shared->mesh->textures == mesh->textures &&
            shared->texture_count == resources->texture_count) {
            memcpy(resources->textures, shared->textures,
                   sizeof(GLuint) * resources->texture_count);
            resources->textures_initialized = 1;
            return;
        }
    }
    glGenTextures(resources->texture_count, resources->textures);
    for (int i = 0; i < resources->texture_count; i++) {
        const KengineWorldTexture* wt = &mesh->textures[i];
        glBindTexture(GL_TEXTURE_2D, resources->textures[i]);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, w3d_gl_texture_wrap(wt->wrap_s));
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, w3d_gl_texture_wrap(wt->wrap_t));
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        if (wt->format == KENGINE_WORLD_TEXTURE_IA16) {
            glTexImage2D(GL_TEXTURE_2D, 0, GL_LUMINANCE_ALPHA,
                         wt->width, wt->height, 0,
                         GL_LUMINANCE_ALPHA, GL_UNSIGNED_BYTE, wt->data);
        } else {
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA,
                         wt->width, wt->height, 0,
                         GL_RGBA, GL_UNSIGNED_SHORT_5_5_5_1_EXT, wt->data);
        }
    }
    resources->textures_initialized = 1;
}

static void w3d_gl_submit_mesh(
    const KengineWorldMesh* mesh,
    const KengineWorldGlResources* resources
) {
    int tc = mesh->triangle_count;
    const int* tris = mesh->triangles;
    const int16_t* verts = mesh->vertices;
    const int* colors = mesh->colors;
    int vstride = mesh->vertex_stride;
    uint16_t draw_indices[WORLD3D_GL_INDEX_BATCH_TRIANGLES * 3];

    glEnableClientState(GL_VERTEX_ARRAY);
    glVertexHalfFixedPrecisionN64(WORLD3D_GL_VERTEX_PRECISION);
    static KengineGlColorBatch batch;
    if (kengine_pack_color_batch(mesh, &batch, draw_indices)) {
        glDisable(GL_TEXTURE_2D);
        glDisableClientState(GL_TEXTURE_COORD_ARRAY);
        glDisable(GL_ALPHA_TEST);
        glDisable(GL_BLEND);
        glDepthFunc(GL_LESS);
        glDepthMask(GL_TRUE);
        glVertexPointer(3, GL_HALF_FIXED_N64, sizeof(KengineGlColorVertex), batch.vertices[0].xyz);
        glEnableClientState(GL_COLOR_ARRAY);
        glColorPointer(4, GL_SHORT, sizeof(KengineGlColorVertex), batch.vertices[0].rgba);
        glDrawElements(GL_TRIANGLES, tc * 3, GL_UNSIGNED_SHORT, draw_indices);
        glDisableClientState(GL_COLOR_ARRAY);
        glDisableClientState(GL_VERTEX_ARRAY);
        return;
    }
    glVertexPointer(
        3,
        GL_HALF_FIXED_N64,
        vstride * (int)sizeof(*verts),
        verts
    );
    if (vstride >= 5) {
        glTexCoordHalfFixedPrecisionN64(WORLD3D_GL_TEXCOORD_PRECISION);
        glTexCoordPointer(
            2,
            GL_HALF_FIXED_N64,
            vstride * (int)sizeof(*verts),
            verts + 3
        );
    }

    int tex_mat_map[32];
    int material_modes[32];
    memset(tex_mat_map, -1, sizeof(tex_mat_map));
    for (int i = 0; i < 32; i++) {
        material_modes[i] = KENGINE_WORLD_MATERIAL_OPAQUE;
    }
    if (mesh->textures) {
        for (int i = 0; i < mesh->texture_count && i < 32; i++) {
            int mi = mesh->textures[i].material_index;
            if (mi >= 0 && mi < 32) {
                tex_mat_map[mi] = i;
                material_modes[mi] = mesh->textures[i].material_mode;
            }
        }
    }

    /*
     * Static meshes are split into material passes at display-list compile
     * time. This is a backend feature: game asset generators only describe
     * each material and do not need to issue N64-specific render state.
     */
    for (int pass = KENGINE_WORLD_MATERIAL_OPAQUE;
         pass <= KENGINE_WORLD_MATERIAL_TRANSLUCENT_DECAL;
         pass++) {
        if (pass == KENGINE_WORLD_MATERIAL_OPAQUE) {
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_BLEND);
            glDepthFunc(GL_LESS);
            glDepthMask(GL_TRUE);
        } else if (pass == KENGINE_WORLD_MATERIAL_MASKED) {
            glDisable(GL_BLEND);
            glEnable(GL_ALPHA_TEST);
            glAlphaFunc(GL_GREATER, 0.5f);
            glDepthFunc(GL_LESS);
            glDepthMask(GL_TRUE);
        } else {
            glDisable(GL_ALPHA_TEST);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            /* libdragon maps GL_EQUAL to the RDP's coplanar decal Z mode. */
            glDepthFunc(GL_EQUAL);
            glDepthMask(GL_FALSE);
        }

        int current_mat = -1;
        int batch_count = 0;

        for (int ti = 0; ti < tc; ti++) {
            int tb = ti * 4;
            int a = tris[tb], b = tris[tb + 1], c = tris[tb + 2], ci = tris[tb + 3];
            int material_mode = (ci >= 0 && ci < 32)
                ? material_modes[ci]
                : KENGINE_WORLD_MATERIAL_OPAQUE;
            if (material_mode != pass) continue;

            if (ci != current_mat ||
                batch_count >= WORLD3D_GL_INDEX_BATCH_TRIANGLES) {
                if (batch_count > 0) {
                    glDrawElements(
                        GL_TRIANGLES,
                        batch_count * 3,
                        GL_UNSIGNED_SHORT,
                        draw_indices
                    );
                }
                batch_count = 0;
                if (ci != current_mat) {
                    current_mat = ci;
                    int tex_idx = (ci >= 0 && ci < 32) ? tex_mat_map[ci] : -1;
                    if (tex_idx >= 0 && tex_idx < resources->texture_count) {
                        glEnable(GL_TEXTURE_2D);
                        glEnableClientState(GL_TEXTURE_COORD_ARRAY);
                        glBindTexture(GL_TEXTURE_2D, resources->textures[tex_idx]);
                        glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
                    } else {
                        glDisable(GL_TEXTURE_2D);
                        glDisableClientState(GL_TEXTURE_COORD_ARRAY);
                        int bc = (ci >= 0 && ci < mesh->color_count) ? colors[ci] : 0xFFB4B4B4;
                        float r = (float)(bc & 0xFF) / 255.0f;
                        float g = (float)((bc >> 8) & 0xFF) / 255.0f;
                        float bl = (float)((bc >> 16) & 0xFF) / 255.0f;
                        glColor4f(r, g, bl, 1.0f);
                    }
                }
            }

            int index_base = batch_count * 3;
            draw_indices[index_base] = (uint16_t)a;
            draw_indices[index_base + 1] = (uint16_t)b;
            draw_indices[index_base + 2] = (uint16_t)c;
            batch_count++;
        }
        if (batch_count > 0) {
            glDrawElements(
                GL_TRIANGLES,
                batch_count * 3,
                GL_UNSIGNED_SHORT,
                draw_indices
            );
        }
    }

    glDisableClientState(GL_TEXTURE_COORD_ARRAY);
    glDisableClientState(GL_VERTEX_ARRAY);
    glDisable(GL_ALPHA_TEST);
    glDisable(GL_BLEND);
    glDepthFunc(GL_LESS);
    glDepthMask(GL_TRUE);
}

static void w3d_gl_prepare_mesh_list(KengineWorldGlResources* resources) {
    if (resources->display_list != 0) return;
    GLuint list = glGenLists(1);
    if (list == 0) return;

    kengine_recording_mesh = true;
    glNewList(list, GL_COMPILE);
    w3d_gl_submit_mesh(resources->mesh, resources);
    glEndList();
    kengine_recording_mesh = false;

    resources->display_list = list;
}

static void w3d_gl_begin_scene(
    surface_t* disp,
    int cam_x, int cam_y, int cam_z,
    int yaw, int pitch,
    int proj_dist,
    int clear_color
) {
    float yaw_rad = (float)yaw * 6.283185f / (float)WORLD3D_ANGLE_FULL;
    float pitch_rad = (float)pitch * 6.283185f / (float)WORLD3D_ANGLE_FULL;
    float fx = sinf(yaw_rad) * cosf(pitch_rad);
    float fy = sinf(pitch_rad);
    float fz = cosf(yaw_rad) * cosf(pitch_rad);

    w3d_gl_setup_projection(proj_dist);

    surface_t *zbuf = display_get_zbuf();
    rdpq_attach(disp, zbuf);
    gl_context_begin();

    uint32_t clear_rgba = (uint32_t)clear_color;
    glClearColor(
        (float)(clear_rgba & 0xFF) / 255.0f,
        (float)((clear_rgba >> 8) & 0xFF) / 255.0f,
        (float)((clear_rgba >> 16) & 0xFF) / 255.0f,
        (float)((clear_rgba >> 24) & 0xFF) / 255.0f
    );
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);

    glEnable(GL_DEPTH_TEST);
    glDisable(GL_CULL_FACE);

    glMatrixMode(GL_MODELVIEW);
    glLoadIdentity();
    gluLookAt(
        (double)cam_x * WORLD3D_GL_SCALE,
        (double)cam_y * WORLD3D_GL_SCALE,
        (double)cam_z * WORLD3D_GL_SCALE,
        ((double)cam_x + (double)fx * 1000.0) * WORLD3D_GL_SCALE,
        ((double)cam_y + (double)fy * 1000.0) * WORLD3D_GL_SCALE,
        ((double)cam_z + (double)fz * 1000.0) * WORLD3D_GL_SCALE,
        0.0, 1.0, 0.0
    );
}

static void w3d_gl_draw_mesh(
    const KengineWorldMesh* mesh,
    int x, int y, int z,
    int yaw,
    int pitch,
    int scale
) {
    if (scale <= 0) return;
    KengineWorldGlResources* resources = mesh ? w3d_gl_get_resources(mesh) : NULL;
    if (!resources) {
        ++w3d_gl_dropped;
        return;
    }

    w3d_gl_init_textures(resources);
    w3d_gl_prepare_mesh_list(resources);

    glMatrixMode(GL_MODELVIEW);
    glPushMatrix();
    glTranslatef(
        (float)x * WORLD3D_GL_SCALE,
        (float)y * WORLD3D_GL_SCALE,
        (float)z * WORLD3D_GL_SCALE
    );
    glRotatef((float)yaw * 360.0f / (float)WORLD3D_ANGLE_FULL, 0.0f, 1.0f, 0.0f);
    glRotatef((float)pitch * 360.0f / (float)WORLD3D_ANGLE_FULL, 1.0f, 0.0f, 0.0f);
    float mesh_scale =
        ((float)scale / 1000.0f) * WORLD3D_GL_PACKED_VERTEX_SCALE;
    glScalef(mesh_scale, mesh_scale, mesh_scale);

    if (resources->display_list != 0) {
        glCallList(resources->display_list);
    } else {
        w3d_gl_submit_mesh(mesh, resources);
    }
    glPopMatrix();
}

#ifdef KENGINE_N64_ROOM_PACK
/* Submit the baked index runs directly. A streamed room never acquires a GL
 * list or texture slot, so replacing its buffer cannot leave a dangling list. */
static void w3d_gl_draw_room(void) {
    glPushMatrix();
    glScalef(WORLD3D_GL_PACKED_VERTEX_SCALE, WORLD3D_GL_PACKED_VERTEX_SCALE, WORLD3D_GL_PACKED_VERTEX_SCALE);
    glDisable(GL_ALPHA_TEST);
    glDisable(GL_BLEND);
    glDisable(GL_TEXTURE_2D);
    glDepthFunc(GL_LESS);
    glDepthMask(GL_TRUE);
    glEnableClientState(GL_VERTEX_ARRAY);
    glVertexHalfFixedPrecisionN64(WORLD3D_GL_VERTEX_PRECISION);
    glVertexPointer(3, GL_HALF_FIXED_N64, 6, active_room.vertices);

    const uint16_t* indices = active_room.indices;
    for (int i = 0; i < active_room.run_count; ++i) {
        int count = active_room.runs[i * 2];
        int color = active_room.runs[i * 2 + 1];
        glColor4f((color & 255) / 255.0f, ((color >> 8) & 255) / 255.0f,
                  ((color >> 16) & 255) / 255.0f, 1.0f);
        while (count > 0) {
            int limit = WORLD3D_GL_INDEX_BATCH_TRIANGLES * 3;
            int batch = count < limit ? count : limit;
            glDrawElements(GL_TRIANGLES, batch, GL_UNSIGNED_SHORT, indices);
            indices += batch;
            count -= batch;
        }
    }
    glDisableClientState(GL_VERTEX_ARRAY);
    glPopMatrix();
}
#endif

static void w3d_gl_end_scene(void) {
    gl_context_end();
    /* Wait for GL/RDP work before the CPU writes the performance overlay. */
    rdpq_detach_wait();
}

static void draw_world_3d(
    surface_t* disp,
    const KengineWorldMesh* mesh,
    int cam_x, int cam_y, int cam_z,
    int yaw, int pitch,
    int proj_dist,
    int clear_color
) {
    if (!mesh) return;
    w3d_gl_begin_scene(
        disp, cam_x, cam_y, cam_z, yaw, pitch, proj_dist, clear_color
    );
    w3d_gl_draw_mesh(mesh, 0, 0, 0, 0, 0, 1000);
    w3d_gl_end_scene();
}

#else
/* Software fallback renderer */
static int w3d_quarter_sin(int v) {
    if (v < 0) v = 0;
    if (v > WORLD3D_ANGLE_RIGHT) v = WORLD3D_ANGLE_RIGHT;
    int num = v * (WORLD3D_ANGLE_RIGHT * 2 - v);
    int den = WORLD3D_ANGLE_RIGHT * WORLD3D_ANGLE_RIGHT;
    int scaled = num * WORLD3D_TRIG_SCALE;
    return scaled >= 0 ? (scaled + den / 2) / den : (scaled - den / 2) / den;
}
static int w3d_sin(int angle) {
    int w = angle & (WORLD3D_ANGLE_FULL - 1);
    if (w < WORLD3D_ANGLE_RIGHT) return w3d_quarter_sin(w);
    if (w < WORLD3D_ANGLE_RIGHT * 2) return w3d_quarter_sin(WORLD3D_ANGLE_RIGHT * 2 - w);
    if (w < WORLD3D_ANGLE_RIGHT * 3) return -w3d_quarter_sin(w - WORLD3D_ANGLE_RIGHT * 2);
    return -w3d_quarter_sin(WORLD3D_ANGLE_FULL - w);
}
static int w3d_cos(int angle) { return w3d_sin(angle + WORLD3D_ANGLE_RIGHT); }
static inline int w3d_abs(int v) { return v < 0 ? -v : v; }
static inline int w3d_clamp(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

static void draw_world_3d(
    surface_t* disp,
    const KengineWorldMesh* mesh,
    int cam_x, int cam_y, int cam_z,
    int yaw, int pitch,
    int proj_dist,
    int clear_color
) {
    (void)clear_color;
    if (!mesh || mesh->vertex_count > WORLD3D_MAX_VERTICES) return;

    int yaw_cos = w3d_cos(yaw), yaw_sin = w3d_sin(yaw);
    int pitch_cos = w3d_cos(pitch), pitch_sin = w3d_sin(pitch);
    int center_x = FB_WIDTH / 2, center_y = FB_HEIGHT / 2;
    int vc = mesh->vertex_count;
    const int16_t* verts = mesh->vertices;

    for (int vi = 0; vi < vc; vi++) {
        int base = vi * mesh->vertex_stride;
        int rx = verts[base] - cam_x, ry = verts[base+1] - cam_y, rz = verts[base+2] - cam_z;
        int vx = (rx * yaw_cos - rz * yaw_sin) / WORLD3D_TRIG_SCALE;
        int yz = (rx * yaw_sin + rz * yaw_cos) / WORLD3D_TRIG_SCALE;
        int vy = (ry * pitch_cos - yz * pitch_sin) / WORLD3D_TRIG_SCALE;
        int vz = (ry * pitch_sin + yz * pitch_cos) / WORLD3D_TRIG_SCALE;
        if (vz <= WORLD3D_NEAR_PLANE) { w3d_visible[vi] = 0; continue; }
        int sx = center_x - (vx * proj_dist + vz / 2) / vz;
        int sy = center_y - (vy * proj_dist + vz / 2) / vz;
        if (sx < -WORLD3D_COORD_LIMIT || sx > WORLD3D_COORD_LIMIT ||
            sy < -WORLD3D_COORD_LIMIT || sy > WORLD3D_COORD_LIMIT) { w3d_visible[vi] = 0; continue; }
        w3d_screen_x[vi] = sx; w3d_screen_y[vi] = sy; w3d_screen_z[vi] = vz;
        w3d_visible[vi] = 1;
    }

    int tc = mesh->triangle_count;
    const int* tris = mesh->triangles;
    const int* colors = mesh->colors;

    for (int ti = 0; ti < tc; ti++) {
        int tb = ti * 4;
        int a = tris[tb], b = tris[tb+1], c = tris[tb+2], ci = tris[tb+3];
        if (!w3d_visible[a] || !w3d_visible[b] || !w3d_visible[c]) continue;
        int ax = w3d_screen_x[a], ay = w3d_screen_y[a];
        int bx = w3d_screen_x[b], by = w3d_screen_y[b];
        int cx = w3d_screen_x[c], cy = w3d_screen_y[c];
        int area = (bx-ax)*(cy-ay) - (by-ay)*(cx-ax);
        if (w3d_abs(area) <= WORLD3D_DEGENERATE_AREA) continue;
        int base_color = (ci >= 0 && ci < mesh->color_count) ? colors[ci] : 0xFFB4B4B4;
        int shade = w3d_clamp(80 + w3d_clamp(w3d_abs(area)/200,0,40), 40, 255);
        int sr = ((base_color&0xFF)*shade)/255;
        int sg = (((base_color>>8)&0xFF)*shade)/255;
        int sb = (((base_color>>16)&0xFF)*shade)/255;
        draw_triangle(disp, ax, ay, bx, by, cx, cy, sr|(sg<<8)|(sb<<16)|(0xFF<<24));
    }
}
#endif /* KENGINE_N64_USE_GL */

#endif /* KENGINE_N64_WORLD_MESH */

#ifndef KENGINE_N64_C_ONLY
static int us_to_ms_rounded(int us) {
    return (us + 500) / 1000;
}

static void draw_perf_overlay_line(surface_t* disp, const char* text, int line, uint32_t color) {
    draw_text(
        disp,
        text,
        KENGINE_PERF_OVERLAY_X,
        KENGINE_PERF_OVERLAY_Y + line * KENGINE_PERF_OVERLAY_LINE_HEIGHT,
        color,
        1
    );
}

static void draw_perf_overlay(
    surface_t* disp,
    int frame,
    int render_count,
    int audio_count,
    uint32_t skipped_ticks,
    KengineFrameTiming timing
) {
#ifdef KENGINE_N64_HIDE_PERF
    return;
#endif
    // The Kotlin budgets retain every tick, even if only the last one
    // submitted sound on this frame. Missing GL resources are host drops.
    unsigned render_peak = kengine_n64_kotlin_kengineN64RuntimePeakRenderCommands();
    unsigned audio_peak = kengine_n64_kotlin_kengineN64RuntimePeakAudioCommands();
    unsigned render_drops = kengine_n64_kotlin_kengineN64RuntimeTotalDroppedRenderCommands();
    unsigned audio_drops = kengine_n64_kotlin_kengineN64RuntimeTotalDroppedAudioCommands();
#if defined(KENGINE_N64_USE_GL) && defined(KENGINE_N64_WORLD_MESH)
    static unsigned mesh_drops;
    mesh_drops += w3d_gl_dropped;
    render_drops += mesh_drops;
#endif
    char buf[80];
    uint32_t color = graphics_make_color(0x9A, 0xF0, 0xB8, 0xC0);
    uint32_t warning = graphics_make_color(255, 100, 80, 255);
    int fps = (int)(display_get_fps() + 0.5f);
    heap_stats_t heap;
    sys_get_heap_stats(&heap);
    static size_t least_free = SIZE_MAX;
    size_t available = heap.total - heap.used;
    if (available < least_free) least_free = available;

    snprintf(buf, sizeof(buf), "FPS=%d CMD=%d/%u+%u A=%d/%u+%u K=%d R=%d",
             fps, render_count, render_peak, render_drops,
             audio_count, audio_peak, audio_drops,
             us_to_ms_rounded(timing.kotlin_us), us_to_ms_rounded(timing.render_us));
    draw_perf_overlay_line(disp, buf, 0, (render_drops || audio_drops) ? warning : color);

    snprintf(buf, sizeof(buf), "F=%d H=%u/%uK MIN=%uK S=%u", frame,
             (unsigned)(heap.used / 1024), (unsigned)(heap.total / 1024),
             (unsigned)(least_free / 1024), (unsigned)skipped_ticks);
#ifdef KENGINE_N64_ROOM_PACK
    size_t used = strlen(buf);
    snprintf(buf + used, sizeof(buf) - used, " L=%u", room_loads);
#endif
    draw_perf_overlay_line(disp, buf, 1, color);
#if defined(KENGINE_N64_USE_GL) && defined(KENGINE_N64_WORLD_MESH)
    if (w3d_gl_dropped) draw_perf_overlay_line(disp, "WORLD OR MESH UNAVAILABLE", 2, warning);
#endif
}
#endif /* !KENGINE_N64_C_ONLY */

static void draw_vertical_gradient(surface_t* disp, int top_color, int bottom_color, int pulse) {
    (void)pulse;

    uint8_t tr = top_color & 0xFF;
    uint8_t tg = (top_color >> 8) & 0xFF;
    uint8_t tb = (top_color >> 16) & 0xFF;
    uint8_t br = bottom_color & 0xFF;
    uint8_t bg = (bottom_color >> 8) & 0xFF;
    uint8_t bb = (bottom_color >> 16) & 0xFF;

    for (int y = 0; y < FB_HEIGHT; ++y) {
        uint8_t r = tr + (br - tr) * y / FB_HEIGHT;
        uint8_t g = tg + (bg - tg) * y / FB_HEIGHT;
        uint8_t b = tb + (bb - tb) * y / FB_HEIGHT;
        uint32_t c = graphics_make_color(r, g, b, 0xFF);
        graphics_draw_line(disp, 0, y, FB_WIDTH - 1, y, c);
    }
}

#if KENGINE_N64_USE_RDPQ_RENDER
static void draw_vertical_gradient_rdpq(surface_t* disp, int top_color, int bottom_color, int pulse) {
    (void)pulse;

    uint8_t tr = top_color & 0xFF;
    uint8_t tg = (top_color >> 8) & 0xFF;
    uint8_t tb = (top_color >> 16) & 0xFF;
    uint8_t br = bottom_color & 0xFF;
    uint8_t bg = (bottom_color >> 8) & 0xFF;
    uint8_t bb = (bottom_color >> 16) & 0xFF;

    const int band_height = 12;
    for (int y = 0; y < FB_HEIGHT; y += band_height) {
        int y1 = y + band_height;
        if (y1 > FB_HEIGHT) y1 = FB_HEIGHT;
        uint8_t r = tr + (br - tr) * y / FB_HEIGHT;
        uint8_t g = tg + (bg - tg) * y / FB_HEIGHT;
        uint8_t b = tb + (bb - tb) * y / FB_HEIGHT;
        rdpq_begin(disp);
        rdpq_prepare_fill(RGBA32(r, g, b, 0xFF));
        rdpq_fill_rectangle(0, y, FB_WIDTH, y1);
    }
}
#endif

#ifdef KENGINE_N64_SPRITE_ASSETS
static void draw_sprite(surface_t* disp, int sprite_id, int x, int y, int width, int height, int tint, int frame) {
    (void)tint;

    const KengineN64SpriteAsset* asset = kengine_n64_find_sprite_asset(sprite_id);
    if (!asset) {
        draw_rect(disp, x, y, width > 0 ? width : 16, height > 0 ? height : 16, 0xFFFF00FF);
        return;
    }

    int tile_w = asset->tile_width > 0 ? asset->tile_width : asset->width;
    int tile_h = asset->tile_height > 0 ? asset->tile_height : asset->height;
    int columns = asset->columns > 0 ? asset->columns : (asset->width / tile_w);
    if (columns < 1) columns = 1;

    int tile_col = frame % columns;
    int tile_row = frame / columns;
    int src_x = tile_col * tile_w;
    int src_y = tile_row * tile_h;
    int src_stride = asset->width;

    const unsigned char* src = asset->data_start;
    size_t data_size = (size_t)(asset->data_end - asset->data_start);
    int total_pixels = (int)(data_size / 4);

    int draw_w = width > 0 ? width : tile_w;
    int draw_h = height > 0 ? height : tile_h;

    for (int dy = 0; dy < draw_h; ++dy) {
        int sample_y = src_y + ((dy * tile_h) / draw_h);
        for (int dx = 0; dx < draw_w; ++dx) {
            int sample_x = src_x + ((dx * tile_w) / draw_w);
            int src_pixel = sample_y * src_stride + sample_x;
            if (src_pixel < 0 || src_pixel >= total_pixels) continue;

            int offset = src_pixel * 4;
            uint8_t r = src[offset];
            uint8_t g = src[offset + 1];
            uint8_t b = src[offset + 2];
            uint8_t a = src[offset + 3];
            if (a < 128) continue;

            int px = x + dx;
            int py = y + dy;
            if (px < 0 || px >= FB_WIDTH || py < 0 || py >= FB_HEIGHT) continue;

            uint32_t c = graphics_make_color(r, g, b, 0xFF);
            graphics_draw_pixel(disp, px, py, c);
        }
    }
}
#endif

static int translate_input(joypad_inputs_t inputs, joypad_buttons_t held, joypad_buttons_t pressed) {
    uint32_t mask = 0;

    if (held.d_left || pressed.d_left || inputs.stick_x < -STICK_DEADZONE) mask |= KENGINE_INPUT_LEFT;
    if (held.d_right || pressed.d_right || inputs.stick_x > STICK_DEADZONE) mask |= KENGINE_INPUT_RIGHT;
    if (held.d_up || pressed.d_up || inputs.stick_y > STICK_DEADZONE) mask |= KENGINE_INPUT_UP;
    if (held.d_down || pressed.d_down || inputs.stick_y < -STICK_DEADZONE) mask |= KENGINE_INPUT_DOWN;
    if (held.a || pressed.a) mask |= KENGINE_INPUT_A;
    if (held.b || pressed.b) mask |= KENGINE_INPUT_B;
    if (held.start || pressed.start) mask |= KENGINE_INPUT_START;
    if (held.c_up || pressed.c_up) mask |= KENGINE_INPUT_C_UP;
    if (held.c_down || pressed.c_down) mask |= KENGINE_INPUT_C_DOWN;
    if (held.c_left || pressed.c_left) mask |= KENGINE_INPUT_C_LEFT;
    if (held.c_right || pressed.c_right) mask |= KENGINE_INPUT_C_RIGHT;
    if (held.l || pressed.l) mask |= KENGINE_INPUT_L;
    if (held.r || pressed.r) mask |= KENGINE_INPUT_R;
    if (held.z || pressed.z) mask |= KENGINE_INPUT_Z;

    // Keep both components of an active stick for shallow aiming angles. The
    // digital directions above still have their own per-axis thresholds.
    bool stick_active = inputs.stick_x < -STICK_DEADZONE || inputs.stick_x > STICK_DEADZONE ||
                        inputs.stick_y < -STICK_DEADZONE || inputs.stick_y > STICK_DEADZONE;
    int stick_x = stick_active ? inputs.stick_x : 0;
    int stick_y = stick_active ? inputs.stick_y : 0;
    /* Buttons occupy bits 0..13. Keep bit 31 clear so the packed word remains
     * non-negative across the experimental O64/O32 Kotlin ABI boundary. */
    mask |= (uint32_t)(uint8_t)stick_x << 14;
    mask |= (uint32_t)(uint8_t)stick_y << 22;

    return (int)mask;
}

static void execute_render_commands(
    surface_t* disp,
    int* commands,
    int command_start,
    int command_count,
    bool skip_clear,
    bool skip_world_3d
) {
    for (int i = command_start; i < command_count; ++i) {
        int base = i * KENGINE_RENDER_FIELD_COUNT;
        int type = commands[base + KENGINE_RENDER_FIELD_TYPE];
        int x = commands[base + KENGINE_RENDER_FIELD_X];
        int y = commands[base + KENGINE_RENDER_FIELD_Y];
        int w = commands[base + KENGINE_RENDER_FIELD_WIDTH];
        int h = commands[base + KENGINE_RENDER_FIELD_HEIGHT];
        int color = commands[base + KENGINE_RENDER_FIELD_COLOR];
        int color2 = commands[base + KENGINE_RENDER_FIELD_COLOR2];
        int param = commands[base + KENGINE_RENDER_FIELD_PARAM];

        switch (type) {
            case KENGINE_RENDER_CLEAR: {
                if (skip_clear) break;
#if KENGINE_N64_USE_RDPQ_RENDER
                clear_rdpq(disp, color);
#else
                uint32_t c = kengine_rgba_to_color(color);
                graphics_fill_screen(disp, c);
#endif
                break;
            }
            case KENGINE_RENDER_FILL_RECT:
#if KENGINE_N64_USE_RDPQ_RENDER
                draw_rect_rdpq(disp, x, y, w, h, color);
#else
                draw_rect(disp, x, y, w, h, color);
#endif
                break;
            case KENGINE_RENDER_VERTICAL_GRADIENT:
#if KENGINE_N64_USE_RDPQ_RENDER
                draw_vertical_gradient_rdpq(disp, color, color2, param);
#else
                draw_vertical_gradient(disp, color, color2, param);
#endif
                break;
            case KENGINE_RENDER_DRAW_LINE:
#if KENGINE_N64_USE_RDPQ_RENDER
                rdpq_flush();
#endif
                draw_line(disp, x, y, w, h, color);
                break;
            case KENGINE_RENDER_DRAW_TRIANGLE:
#if KENGINE_N64_USE_RDPQ_RENDER
                draw_triangle_rdpq(disp, x, y, w, h, color2, param, color);
#else
                draw_triangle(disp, x, y, w, h, color2, param, color);
#endif
                break;
            case KENGINE_RENDER_DRAW_WORLD_3D: {
                if (skip_world_3d) break;
#ifdef KENGINE_N64_WORLD_MESH
                int cam_x = x, cam_y = y, cam_z = w;
                int cam_yaw = h, cam_pitch = color;
                int mesh_id = color2;
                int proj_dist = param;
#if KENGINE_N64_USE_RDPQ_RENDER
                rdpq_flush();
#endif
                const KengineWorldMesh* mesh = kengine_find_world_mesh(mesh_id);
                if (mesh) {
                    draw_world_3d(
                        disp, mesh,
                        cam_x, cam_y, cam_z,
                        cam_yaw, cam_pitch,
                        proj_dist, (int)0xFF000000u
                    );
                }
#endif
                break;
            }
            case KENGINE_RENDER_DRAW_MESH_3D:
                /* GL batches these into the active world scene so they share
                 * its camera and depth buffer. The software fallback does not
                 * yet support transformed reusable meshes. */
                break;
            case KENGINE_RENDER_DRAW_SPRITE:
#if KENGINE_N64_USE_RDPQ_RENDER
                rdpq_flush();
#endif
#ifdef KENGINE_N64_SPRITE_ASSETS
                draw_sprite(disp, color2, x, y, w, h, color, param);
#else
                draw_rect(disp, x, y, w > 0 ? w : 16, h > 0 ? h : 16, 0xFFFF00FF);
#endif
                break;
            case KENGINE_RENDER_DRAW_TEXT: {
#if KENGINE_N64_USE_RDPQ_RENDER
                rdpq_flush();
#endif
#ifndef KENGINE_N64_C_ONLY
                const char* text = (const char*)kengine_n64_kotlin_kengineN64RuntimeCommandText(i);
                int scale = w > 0 ? w : 1;
                draw_text_rgba(disp, text, x, y, color, scale);
                kengine_n64_kotlin_DisposeString(text);
#endif
                break;
            }
            default:
                break;
        }
    }
#if KENGINE_N64_USE_RDPQ_RENDER
    rdpq_flush();
#endif
}

#ifdef KENGINE_N64_C_ONLY

int main(void) {
    display_init(RESOLUTION_320x240, DEPTH_16_BPP, 3, GAMMA_NONE, FILTERS_RESAMPLE);
#if KENGINE_N64_USE_RDPQ_RENDER
    rdpq_init();
#endif
    joypad_init();
    timer_init();

    int frame = 0;
    int square_x = 120;
    int square_y = 80;
    int square_size = 40;

    uint32_t bg_color = graphics_make_color(0x10, 0x10, 0x30, 0xFF);
    uint32_t fg_color = graphics_make_color(0x00, 0xFF, 0x00, 0xFF);
    uint32_t text_color = graphics_make_color(0xFF, 0xFF, 0xFF, 0xFF);
    uint32_t dim_color = graphics_make_color(0xAA, 0xAA, 0xAA, 0xFF);
    uint32_t border_color = graphics_make_color(0x44, 0x44, 0x88, 0xFF);

    while (1) {
        surface_t* disp = display_get();

        joypad_poll();
        joypad_inputs_t inputs = joypad_get_inputs(JOYPAD_PORT_1);
        joypad_buttons_t held = joypad_get_buttons_held(JOYPAD_PORT_1);
        joypad_buttons_t pressed = joypad_get_buttons_pressed(JOYPAD_PORT_1);

        int dx = 0, dy = 0;
        if (held.d_left || inputs.stick_x < -STICK_DEADZONE) dx = -2;
        if (held.d_right || inputs.stick_x > STICK_DEADZONE) dx = 2;
        if (held.d_up || inputs.stick_y > STICK_DEADZONE) dy = -2;
        if (held.d_down || inputs.stick_y < -STICK_DEADZONE) dy = 2;

        square_x += dx;
        square_y += dy;

        if (square_x < 0) square_x = 0;
        if (square_y < 0) square_y = 0;
        if (square_x + square_size > FB_WIDTH) square_x = FB_WIDTH - square_size;
        if (square_y + square_size > FB_HEIGHT) square_y = FB_HEIGHT - square_size;

        if (pressed.a) {
            fg_color = graphics_make_color(
                (frame * 73) & 0xFF,
                (frame * 137 + 100) & 0xFF,
                (frame * 53 + 200) & 0xFF,
                0xFF
            );
        }

        if (pressed.b) {
            square_size = (square_size < 48) ? square_size + 4 : 8;
        }

        graphics_fill_screen(disp, bg_color);

        /* Border */
        graphics_draw_box(disp, 0, 0, FB_WIDTH, 2, border_color);
        graphics_draw_box(disp, 0, FB_HEIGHT - 2, FB_WIDTH, 2, border_color);
        graphics_draw_box(disp, 0, 0, 2, FB_HEIGHT, border_color);
        graphics_draw_box(disp, FB_WIDTH - 2, 0, 2, FB_HEIGHT, border_color);

        /* Square */
        graphics_draw_box(disp, square_x, square_y, square_size, square_size, fg_color);

        /* Text */
        draw_text(disp, "Kengine N64", 80, 8, text_color, 2);
        draw_text(disp, "D-Pad: move  A: color  B: size", 10, 226, dim_color, 1);

        char buf[64];
        snprintf(buf, sizeof(buf), "Frame: %d  Pos: %d,%d", frame, square_x, square_y);
        draw_text(disp, buf, 10, 30, dim_color, 1);

        display_show(disp);
        frame++;
    }

    display_close();
    return 0;
}

#else

static void kotlin_runtime_start(void) {
#if defined(KENGINE_N64_USE_GL) && defined(KENGINE_N64_WORLD_MESH)
    kengine_n64_kotlin_kengineN64RuntimeStart(1);
#else
    kengine_n64_kotlin_kengineN64RuntimeStart(0);
#endif
}

static int kotlin_runtime_step(
    int host_frame,
    int input_mask
) {
    return kengine_n64_kotlin_kengineN64RuntimeStep(
        host_frame,
        input_mask,
        FB_WIDTH,
        FB_HEIGHT
    );
}

int main(void) {
    display_init(RESOLUTION_320x240, DEPTH_16_BPP, 3, GAMMA_NONE, FILTERS_RESAMPLE);
#if KENGINE_N64_USE_RDPQ_RENDER || defined(KENGINE_N64_USE_GL)
    rdpq_init();
#endif
#ifdef KENGINE_N64_USE_GL
    gl_init();
    w3d_gl_setup_projection(200);
#endif
#ifdef KENGINE_N64_ROOM_PACK
    init_rooms();
#endif
    joypad_init();
    timer_init();
#ifdef KENGINE_N64_RTC
    /* Joybus needs interrupts to finish clock detection and reads.
     * Cache the result before Kotlin starts with interrupts masked. */
    if (rtc_init()) boot_seconds = (uint32_t)time(NULL);
#endif
#if defined(KENGINE_N64_SOUND_ASSETS) && !defined(KENGINE_N64_CPU_MIXER)
    kengine_audio_init();
#endif

    memset(g_storage_slots, 0, sizeof(g_storage_slots));

    disable_interrupts();
    kotlin_runtime_start();
    /* Kotlin pins both transfer buffers for this runtime session. */
    int* render_commands = kengine_n64_kotlin_kengineN64RuntimeRenderBuffer();
    int* audio_commands = kengine_n64_kotlin_kengineN64RuntimeAudioBuffer();
    enable_interrupts();
    if (!render_commands || !audio_commands) return 1;
#if defined(KENGINE_N64_SOUND_ASSETS) && defined(KENGINE_N64_CPU_MIXER)
    // Start AI only when interrupts can service the new queue.
    kengine_audio_init();
#endif

    int frame = 0;
    uint32_t skipped_ticks = 0;
#ifdef KENGINE_N64_UPDATE_HZ
    uint32_t next_update = TICKS_READ();
#endif

    while (1) {
        surface_t* disp = display_get();
#ifdef KENGINE_N64_UPDATE_HZ
#if defined(KENGINE_N64_SOUND_ASSETS) && (defined(KENGINE_N64_USE_GL) || defined(KENGINE_N64_CPU_MIXER))
        int updates = kengine_updates_due(&next_update, &skipped_ticks, kengine_fill_audio);
#else
        int updates = kengine_updates_due(&next_update, &skipped_ticks, NULL);
#endif
#endif
        uint32_t work_start = TICKS_READ();
        KengineFrameTiming timing;
        memset(&timing, 0, sizeof(timing));

        joypad_poll();
        joypad_inputs_t inputs = joypad_get_inputs(JOYPAD_PORT_1);
        joypad_buttons_t held = joypad_get_buttons_held(JOYPAD_PORT_1);
        joypad_buttons_t pressed = joypad_get_buttons_pressed(JOYPAD_PORT_1);
        int input_mask = translate_input(inputs, held, pressed);

        uint32_t phase_start = TICKS_READ();
#ifdef KENGINE_N64_UPDATE_HZ
        // Reuse the poll for catch-up ticks. Draw only on the final step.
        for (int i = 1; i < updates; ++i) {
            kengine_n64_kotlin_kengineN64RuntimeUpdate(frame, input_mask);
            kengine_n64_kotlin_kengineN64RuntimeAudio(frame);
#ifdef KENGINE_N64_SOUND_ASSETS
            int count = kengine_n64_kotlin_kengineN64RuntimeCopyAudioCommands(KENGINE_AUDIO_MAX_COMMANDS);
            if (count > 0) execute_audio_commands(audio_commands, count);
#endif
        }
#endif
        int step_count = kotlin_runtime_step(frame, input_mask);
        int render_count = 0;
        int audio_count = 0;
        if (step_count >= 0) {
            render_count = kengine_n64_kotlin_kengineN64RuntimeCopyCommands(KENGINE_RENDER_MAX_COMMANDS);
            audio_count = kengine_n64_kotlin_kengineN64RuntimeCopyAudioCommands(KENGINE_AUDIO_MAX_COMMANDS);
        }
        uint32_t phase_end = TICKS_READ();
        timing.kotlin_us = elapsed_us(phase_start, phase_end);

#if defined(KENGINE_N64_SOUND_ASSETS) && (defined(KENGINE_N64_USE_GL) || defined(KENGINE_N64_CPU_MIXER))
        // Prepare the next audio block before starting a scene.
        if (audio_count > 0) execute_audio_commands(audio_commands, audio_count);
        kengine_fill_audio();
#endif

        phase_start = phase_end;

#if defined(KENGINE_N64_USE_GL) && defined(KENGINE_N64_WORLD_MESH)
        /*
         * GL renders the first 3D world and subsequent reusable 3D meshes in
         * one scene, then the ordinary command executor composites HUD,
         * sprites, text, and debug primitives. CLEAR is folded into the GL
         * clear so it cannot erase the completed world frame.
         */
        {
            w3d_gl_dropped = 0;
            int gl_rendered = 0;
            int world_command_index = -1;
            int clear_color = (int)0xFFFC945Cu;
            for (int ci = 0; ci < render_count && !gl_rendered; ci++) {
                int* cmd = &render_commands[ci * KENGINE_RENDER_FIELD_COUNT];
                int command_type = cmd[KENGINE_RENDER_FIELD_TYPE];
                if (command_type == KENGINE_RENDER_CLEAR) {
                    clear_color = cmd[KENGINE_RENDER_FIELD_COLOR];
                } else if (command_type == KENGINE_RENDER_DRAW_WORLD_3D) {
                    int cam_x = cmd[KENGINE_RENDER_FIELD_X];
                    int cam_y = cmd[KENGINE_RENDER_FIELD_Y];
                    int cam_z = cmd[KENGINE_RENDER_FIELD_WIDTH];
                    int cam_yaw = cmd[KENGINE_RENDER_FIELD_HEIGHT];
                    int cam_pitch = cmd[KENGINE_RENDER_FIELD_COLOR];
                    int mesh_id = cmd[KENGINE_RENDER_FIELD_COLOR2];
                    int proj_dist = cmd[KENGINE_RENDER_FIELD_PARAM];
                    const KengineWorldMesh* mesh = kengine_find_world_mesh(mesh_id);
                    bool ready = mesh != NULL;
#ifdef KENGINE_N64_ROOM_PACK
                    if (!ready) ready = load_room(mesh_id);
#endif
                    if (!ready) {
                        ++w3d_gl_dropped;
                    } else {
                        w3d_gl_begin_scene(
                            disp,
                            cam_x, cam_y, cam_z,
                            cam_yaw, cam_pitch,
                            proj_dist, clear_color
                        );
                        if (mesh) w3d_gl_draw_mesh(mesh, 0, 0, 0, 0, 0, 1000);
#ifdef KENGINE_N64_ROOM_PACK
                        else w3d_gl_draw_room();
#endif
                        for (int mi = ci + 1; mi < render_count; mi++) {
                            int* mesh_cmd = &render_commands[
                                mi * KENGINE_RENDER_FIELD_COUNT
                            ];
                            if (mesh_cmd[KENGINE_RENDER_FIELD_TYPE] !=
                                KENGINE_RENDER_DRAW_MESH_3D) continue;
                            const KengineWorldMesh* instance_mesh =
                                kengine_find_world_mesh(
                                    mesh_cmd[KENGINE_RENDER_FIELD_COLOR]
                                );
                            w3d_gl_draw_mesh(
                                instance_mesh,
                                mesh_cmd[KENGINE_RENDER_FIELD_X],
                                mesh_cmd[KENGINE_RENDER_FIELD_Y],
                                mesh_cmd[KENGINE_RENDER_FIELD_WIDTH],
                                mesh_cmd[KENGINE_RENDER_FIELD_HEIGHT],
                                mesh_cmd[KENGINE_RENDER_FIELD_PARAM],
                                mesh_cmd[KENGINE_RENDER_FIELD_COLOR2]
                            );
                        }
                        w3d_gl_end_scene();
                        gl_rendered = 1;
                        world_command_index = ci;
                    }
                }
            }
            if (gl_rendered) {
                execute_render_commands(
                    disp, render_commands,
                    world_command_index + 1, render_count,
                    true, true
                );
            } else {
                execute_render_commands(
                    disp, render_commands,
                    0, render_count,
                    false, false
                );
            }

            phase_end = TICKS_READ();
            timing.render_us = elapsed_us(phase_start, phase_end);
            timing.total_us = elapsed_us(work_start, TICKS_READ());
            draw_perf_overlay(disp, frame, render_count, audio_count, skipped_ticks, timing);
            display_show(disp);
        }
#else
        execute_render_commands(
            disp, render_commands,
            0, render_count,
            false, false
        );
        phase_end = TICKS_READ();
        timing.render_us = elapsed_us(phase_start, phase_end);

        timing.total_us = elapsed_us(work_start, TICKS_READ());
        draw_perf_overlay(disp, frame, render_count, audio_count, skipped_ticks, timing);
        display_show(disp);
#endif

        phase_start = phase_end;
#ifdef KENGINE_N64_SOUND_ASSETS
#if defined(KENGINE_N64_USE_GL) || defined(KENGINE_N64_CPU_MIXER)
        kengine_fill_audio();
#else
        if (audio_count > 0) execute_audio_commands(audio_commands, audio_count);
#endif
#endif
        frame++;
    }

    const char* cleanup_message = kengine_n64_kotlin_kengineN64RuntimeCleanup();
    kengine_n64_kotlin_DisposeString(cleanup_message);
    return 0;
}

#endif
