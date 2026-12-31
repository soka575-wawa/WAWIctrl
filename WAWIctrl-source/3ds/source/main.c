#include <3ds.h>
#include <3ds/env.h>
#include <3ds/services/soc.h>
#include <3ds/services/irrst.h>
#include <3ds/services/gsplcd.h>
#include <3ds/services/cfgu.h>
#include <3ds/services/mcuhwc.h>

#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <malloc.h>
#include <math.h>
#include <limits.h>
#include <netinet/in.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>
#include <sys/stat.h>

#include "config.h"
#include "touch_layout.h"
#include "stick_actions.h"
#include "network_discovery.h"
#include "motion_capture.h"
#include "motion_protocol.h"
#include "ui_logo.h"

#define SOC_ALIGN       0x1000
#define SOC_BUFFER_SIZE 0x100000
#define PACKET_SIZE     37
#define MOTION_BATCH_MAX WAWI_MOTION_BATCH_MAX
#define MOTION_PACKET_MAX_SIZE WAWI_MOTION_PACKET_MAX_SIZE
#define ACK_SIZE        8
#define DISCOVERY_REQUEST_SIZE 14u
#define DISCOVERY_RESPONSE_SIZE 48u
#define DISCOVERY_WINDOW_MS 1500u
#define DISCOVERY_RETRY_MS 400u
#define DISCOVERY_LOCAL_PORT_BASE 4951u
#define DISCOVERY_LOCAL_PORT_ATTEMPTS 8u
#define RECEIVER_TIMEOUT_MS 1500
#define ACK_POLL_WINDOW_MS 80
#define NETWORK_INFO_REFRESH_MS 3000u
#define SOCKET_RECOVERY_RETRY_MS 2000u
#define UI_REFRESH_EVERY_N_FRAMES 6   /* Se conserva el refresco visual actual de 10 Hz. */
#define CONFIG_DIR       "sdmc:/3ds/WAWIctrl"
#define LEGACY_CONFIG_DIR "sdmc:/3ds/3DSController"
#define IP_CONFIG_FILE   CONFIG_DIR "/ip.txt"
#define PORT_CONFIG_FILE CONFIG_DIR "/port.txt"
#define COMBO_CONFIG_FILE CONFIG_DIR "/shortcuts.txt"
#define LANG_CONFIG_FILE CONFIG_DIR "/language.txt"
#define TOUCH_LAYOUT_FILE CONFIG_DIR "/layout.txt"
#define THEME_CONFIG_FILE CONFIG_DIR "/theme.txt"
#define BRIGHTNESS_CONFIG_FILE CONFIG_DIR "/brightness.txt"
#define TUTORIAL_CONFIG_FILE CONFIG_DIR "/tutorial.txt"
#define EDITOR_MODE_CONFIG_FILE CONFIG_DIR "/editor_mode.txt"
#define UI_PREFERENCES_CONFIG_FILE CONFIG_DIR "/ui_preferences.txt"
#define PHYSICAL_REMAP_CONFIG_FILE CONFIG_DIR "/physical_remap.txt"
#define INPUT_SOURCES_CONFIG_FILE CONFIG_DIR "/input_sources.txt"
#define STICK_ACTIONS_CONFIG_FILE CONFIG_DIR "/stick_actions.txt"
#define PHYSICAL_REMAP_COUNT 14
#define REMAP_TARGET_COUNT 21
#define NETWORK_LOG_FILE CONFIG_DIR "/network.log"
#define COMBO_KEY_MASK (KEY_A | KEY_B | KEY_X | KEY_Y | KEY_L | KEY_R | KEY_START | KEY_SELECT | KEY_DUP | KEY_DDOWN | KEY_DLEFT | KEY_DRIGHT)

/* Bits del protocolo propio. No dependen de los valores internos de libctru. */
enum ControllerButton {
    BTN_A      = 1u << 0,
    BTN_B      = 1u << 1,
    BTN_X      = 1u << 2,
    BTN_Y      = 1u << 3,
    BTN_L      = 1u << 4,
    BTN_R      = 1u << 5,
    BTN_START  = 1u << 6,
    BTN_SELECT = 1u << 7,
    BTN_UP     = 1u << 8,
    BTN_DOWN   = 1u << 9,
    BTN_LEFT   = 1u << 10,
    BTN_RIGHT  = 1u << 11
};

static u32 *socBuffer = NULL;
static int udpSocket = -1;
static bool socReady = false;
static bool hidReady = false;
static WawiMotionCapture motionCapture;
static WawiMotionSample motionLatestAccel = { 0 };
static WawiMotionSample motionLatestGyro = { 0 };
static bool motionHaveAccelSample = false;
static bool motionHaveGyroSample = false;
static uint32_t motionSamplesRead = 0;
static uint32_t motionSamplesTransmitted = 0;
static uint32_t motionDatagramsTransmitted = 0;
static uint32_t motionSendErrors = 0;
static bool lcdReady = false;
static bool cfguReady = false;
static bool mcuReady = false;
static bool topScreenOff = false;
static int brightnessLevel = 3;
static int originalSystemBrightness = 3;
static bool originalSystemBrightnessValid = false;
static int batteryPercent = -1;
static u64 lastBatteryPollMs = 0;
static bool forceNetworkSend = true;
static bool bottomScreenOff = false;
static TouchLayout touchLayout;
static bool controllerMode = true;
static bool layoutEditorMode = false;
static bool layoutEditorDetail = false;
static bool layoutMacroEditMode = false;
static bool layoutHiddenListMode = false;
static bool tutorialMode = false;
static bool layoutTemplateMenuMode = false;
static bool physicalRemapMenuMode = false;
static bool receiverDiscoveryMenuMode = false;
static bool remapChoosingTarget = false;
static bool inputSourcesMenuMode = false;
static bool inputSourcesReturnToGamepad = false;
static bool stickActionsMenuMode = false;
static bool stickActionStickSelected = false;
static bool stickActionButtonMenuMode = false;
static unsigned int selectedStickAction = 0;
static StickActionConfig stickActions[2] = {
    { STICK_ACTION_NONE, 50, STICK_ACTION_HOLD },
    { STICK_ACTION_NONE, 50, STICK_ACTION_HOLD }
};
static StickActionRuntime stickActionRuntime[2];
static bool physicalControlsEnabled = true;
static bool touchscreenControlsEnabled = true;
static bool new3dsControlsEnabled = true;
static bool motionSensorsEnabled = true;
static bool newHudEnabled = true;
static bool soundEnabled = true;
static bool uiSoundReady = false;
static int16_t *uiSoundBuffer = NULL;
static ndspWaveBuf uiSoundWave = { 0 };
#define UI_SOUND_RATE 22050u
#define UI_SOUND_MAX_FRAMES 48000u

typedef enum {
    UI_SOUND_SUCCESS = 0,
    UI_SOUND_DISCONNECT,
    UI_SOUND_SEARCH,
    UI_SOUND_CLICK,
    UI_SOUND_BACK,
    UI_SOUND_GAMEPAD,
    UI_SOUND_CLOSE
} UiSoundId;
static bool new3dsInputsAvailable = false;
static bool new3dsCompatibilityOverride = false;
static bool new3dsOverrideConfirmPending = false;
static unsigned int unavailableNew3dsTapCount = 0;
static u64 lastUnavailableNew3dsTapMs = 0;

static bool new3ds_input_sources_available(void) {
    return new3dsInputsAvailable || new3dsCompatibilityOverride;
}
static unsigned int remapSelectedPhysical = 0;
static uint8_t physicalRemap[PHYSICAL_REMAP_COUNT];
static unsigned int selectedTemplateSlot = 0;
static bool layoutTapOpensEditor = true;
static bool tutorialSeen = false;
static unsigned int tutorialPage = 0;
static unsigned int selectedLayoutControl = 0;
static bool renderedRightStickActive = false;
static bool rightStickNeedsRedraw = false;
static int16_t renderedRightStickX = 0;
static int16_t renderedRightStickY = 0;
static bool touchControlFeedbackCacheValid = false;
static uint8_t touchControlFeedbackCache[TOUCH_LAYOUT_CONTROL_COUNT];
static char layoutEditorStatus[64] = "";
static bool layoutEditorDragActive = false;
static bool layoutEditorDragMoved = false;
static int layoutEditorGrabOffsetX = 0;
static int layoutEditorGrabOffsetY = 0;
static int configTab = 0;
static bool bottomUiNeedsRedraw = true;
static bool topUiNeedsRedraw = true;
static PrintConsole topConsole;
static PrintConsole bottomConsole;
static int topHudView = 0; /* 0 invalid, 1 dashboard, 2 editor help */

typedef enum { LANG_ES = 0, LANG_EN = 1 } UiLanguage;
static UiLanguage currentLanguage = LANG_ES;
#define UI_TEXT(es, en) (currentLanguage == LANG_ES ? (es) : (en))

static bool resetConfirmPending = false;
static bool returnToCaller = false;
static bool launchedFromHomebrew = false;
static bool receiverConnected = false;
static u64 lastReceiverAckMs = 0;
static u64 lastNetworkInfoPollMs = 0;
static u64 lastSocketRecoveryMs = 0;
static unsigned long socketRecoveryCount = 0;
static int lastSocketRecoveryError = 0;
static int lastNetworkInfoError = 0;
static bool networkInfoAvailable = false;
static int lastLoggedSendError = 0;

#define RECENT_ENDPOINT_COUNT 5
#define RECENT_ENDPOINT_FILE CONFIG_DIR "/recent_endpoints.txt"
typedef struct {
    char ip[INET_ADDRSTRLEN];
    int port;
} RecentEndpoint;
typedef struct {
    char ip[INET_ADDRSTRLEN];
    int port;
    char name[32];
} DiscoveredReceiver;
static DiscoveredReceiver discoveredReceivers[RECENT_ENDPOINT_COUNT];
static unsigned int discoveredReceiverCount = 0;
static struct in_addr localNetworkAddress = { 0 };
static struct in_addr localNetworkNetmask = { 0 };
static RecentEndpoint recentEndpoints[RECENT_ENDPOINT_COUNT];
static unsigned int recentEndpointCount = 0;

#define UI_CACHE_ROWS 30
#define UI_CACHE_WIDTH 160

typedef struct {
    uint8_t r;
    uint8_t g;
    uint8_t b;
} UiColor;

typedef struct {
    UiColor background;
    UiColor panel;
    UiColor muted;
    UiColor active;
    UiColor accent;
} UiTheme;

/* Las cinco paletas son las mismas que ofrece WAWIctrl para Android. */
static const UiTheme UI_THEMES[5] = {
    { { 11, 13, 18 }, { 21, 27, 39 }, { 147, 157, 177 }, { 49, 190, 139 }, { 155, 140, 255 } },
    { { 9, 15, 24 }, { 19, 31, 47 }, { 145, 166, 190 }, { 49, 190, 139 }, { 75, 166, 255 } },
    { { 9, 17, 14 }, { 20, 34, 28 }, { 151, 175, 163 }, { 55, 207, 148 }, { 67, 197, 145 } },
    { { 20, 16, 10 }, { 39, 32, 21 }, { 183, 169, 143 }, { 83, 202, 151 }, { 239, 181, 68 } },
    { { 20, 11, 19 }, { 39, 23, 37 }, { 181, 157, 177 }, { 55, 199, 147 }, { 231, 123, 194 } }
};
static const char *const UI_THEME_NAMES_ES[5] = {
    "VIOLETA", "AZUL", "ESMERALDA", "AMBAR", "ROSA"
};
static const char *const UI_THEME_NAMES_EN[5] = {
    "PURPLE", "BLUE", "EMERALD", "AMBER", "PINK"
};
static unsigned int currentThemeIndex = 0;

static UiColor UI_BACKGROUND = { 11, 13, 18 };
static UiColor UI_PANEL = { 21, 27, 39 };
static UiColor UI_PANEL_ALT = { 36, 36, 53 };
static UiColor UI_BORDER = { 55, 51, 68 };
static UiColor UI_ACCENT = { 155, 140, 255 };
static UiColor UI_GOOD = { 49, 190, 139 };
static UiColor UI_WARNING = { 244, 184, 96 };
static UiColor UI_TEXT_COLOR = { 240, 244, 250 };
static UiColor UI_MUTED = { 147, 157, 177 };
static UiColor uiLineFg = { 240, 244, 250 };
static UiColor uiLineBg = { 11, 13, 18 };

static UiColor ui_blend_color(UiColor base, UiColor tint, unsigned int weight) {
    UiColor result;
    if (weight > 100) weight = 100;
    result.r = (uint8_t)(((unsigned int)base.r * (100 - weight) +
                          (unsigned int)tint.r * weight) / 100);
    result.g = (uint8_t)(((unsigned int)base.g * (100 - weight) +
                          (unsigned int)tint.g * weight) / 100);
    result.b = (uint8_t)(((unsigned int)base.b * (100 - weight) +
                          (unsigned int)tint.b * weight) / 100);
    return result;
}

static void apply_ui_theme(void) {
    const UiTheme *theme = &UI_THEMES[currentThemeIndex % 5u];
    UI_BACKGROUND = theme->background;
    UI_PANEL = theme->panel;
    UI_PANEL_ALT = ui_blend_color(theme->panel, theme->accent, 12);
    UI_BORDER = ui_blend_color(theme->panel, theme->accent, 28);
    UI_ACCENT = theme->accent;
    UI_GOOD = theme->active;
    UI_MUTED = theme->muted;
    UI_TEXT_COLOR = (UiColor){ 240, 244, 250 };
    UI_WARNING = (UiColor){ 244, 184, 96 };
    uiLineFg = UI_TEXT_COLOR;
    uiLineBg = UI_BACKGROUND;
}

/*
 * Temporary procedural sound bank. Replace the frequency profiles here with
 * streamed WAV/PCM assets when the final WAWIctrl sounds are ready.
 * Audio is optional: NDSP may be unavailable when dspfirm.cdc is missing.
 */
static void ui_sound_init(void) {
    if (!soundEnabled || uiSoundReady) return;
    if (R_FAILED(ndspInit())) return;

    uiSoundBuffer = (int16_t *)linearAlloc(UI_SOUND_MAX_FRAMES * 2u * sizeof(int16_t));
    if (!uiSoundBuffer) {
        ndspExit();
        return;
    }

    memset(&uiSoundWave, 0, sizeof(uiSoundWave));
    ndspSetOutputMode(NDSP_OUTPUT_STEREO);
    ndspSetMasterVol(1.0f);
    ndspChnSetInterp(0, NDSP_INTERP_LINEAR);
    ndspChnSetRate(0, (float)UI_SOUND_RATE);
    ndspChnSetFormat(0, NDSP_FORMAT_STEREO_PCM16);
    float mix[12] = { 0 };
    mix[0] = 1.0f;
    mix[1] = 1.0f;
    ndspChnSetMix(0, mix);
    uiSoundReady = true;
}

static void ui_sound_shutdown(void) {
    if (uiSoundReady) {
        ndspExit();
        uiSoundReady = false;
    }
    if (uiSoundBuffer) {
        linearFree(uiSoundBuffer);
        uiSoundBuffer = NULL;
    }
    memset(&uiSoundWave, 0, sizeof(uiSoundWave));
}

static void ui_sound_wait_for_playback(void) {
    const u64 deadline = osGetTime() + 1200u;
    while (uiSoundReady &&
           (uiSoundWave.status == NDSP_WBUF_QUEUED ||
            uiSoundWave.status == NDSP_WBUF_PLAYING) &&
           osGetTime() < deadline) {
        svcSleepThread(10 * 1000 * 1000LL);
    }
}

static const char *ui_sound_filename(UiSoundId sound) {
    switch (sound) {
        case UI_SOUND_SUCCESS: return "connection_success.wav";
        case UI_SOUND_DISCONNECT: return "disconnect.wav";
        case UI_SOUND_SEARCH: return "search_receivers.wav";
        case UI_SOUND_CLICK: return "click.wav";
        case UI_SOUND_BACK: return "back.wav";
        case UI_SOUND_GAMEPAD: return "gamepad_button.wav";
        case UI_SOUND_CLOSE: return "close.wav";
        default: return NULL;
    }
}

static uint16_t ui_read_u16_le(const uint8_t *bytes) {
    return (uint16_t)((uint16_t)bytes[0] | ((uint16_t)bytes[1] << 8));
}

static uint32_t ui_read_u32_le(const uint8_t *bytes) {
    return (uint32_t)bytes[0] |
           ((uint32_t)bytes[1] << 8) |
           ((uint32_t)bytes[2] << 16) |
           ((uint32_t)bytes[3] << 24);
}

static bool ui_sound_queue(unsigned int frames) {
    if (!uiSoundReady || !uiSoundBuffer || frames == 0u ||
        frames > UI_SOUND_MAX_FRAMES) return false;

    uiSoundWave.data_vaddr = uiSoundBuffer;
    uiSoundWave.nsamples = frames;
    uiSoundWave.looping = false;
    uiSoundWave.offset = 0;
    uiSoundWave.status = NDSP_WBUF_FREE;
    uiSoundWave.next = NULL;
    DSP_FlushDataCache(uiSoundBuffer, frames * 2u * sizeof(int16_t));
    ndspChnWaveBufAdd(0, &uiSoundWave);
    return true;
}

/*
 * User-replaceable sound files:
 * sdmc:/3ds/WAWIctrl/sounds/<name>.wav
 * PCM WAV, 16-bit, mono/stereo, 8-48 kHz. One second is buffered;
 * unsupported/missing files fall back to the temporary synthesized tones.
 */
static bool ui_sound_load_custom(UiSoundId sound) {
    const char *filename = ui_sound_filename(sound);
    if (!filename || !uiSoundBuffer) return false;

    char path[128];
    snprintf(path, sizeof(path), CONFIG_DIR "/sounds/%s", filename);
    FILE *file = fopen(path, "rb");
    if (!file) return false;

    uint8_t riff[12];
    if (fread(riff, 1, sizeof(riff), file) != sizeof(riff) ||
        memcmp(riff, "RIFF", 4) != 0 || memcmp(riff + 8, "WAVE", 4) != 0) {
        fclose(file);
        return false;
    }

    uint16_t channels = 0;
    uint16_t bitsPerSample = 0;
    uint16_t audioFormat = 0;
    uint32_t sampleRate = 0;
    bool haveFormat = false;
    bool loaded = false;

    for (;;) {
        uint8_t chunkHeader[8];
        if (fread(chunkHeader, 1, sizeof(chunkHeader), file) != sizeof(chunkHeader))
            break;
        const uint32_t chunkSize = ui_read_u32_le(chunkHeader + 4);

        if (memcmp(chunkHeader, "fmt ", 4) == 0) {
            uint8_t format[16];
            if (chunkSize < sizeof(format) ||
                fread(format, 1, sizeof(format), file) != sizeof(format)) break;
            audioFormat = ui_read_u16_le(format);
            channels = ui_read_u16_le(format + 2);
            sampleRate = ui_read_u32_le(format + 4);
            bitsPerSample = ui_read_u16_le(format + 14);
            haveFormat = true;
            const uint32_t extra = chunkSize - (uint32_t)sizeof(format);
            if (extra > 0x7fffffffu ||
                fseek(file, (long)(extra + (chunkSize & 1u)), SEEK_CUR) != 0) break;
        } else if (memcmp(chunkHeader, "data", 4) == 0) {
            if (!haveFormat || audioFormat != 1u ||
                (channels != 1u && channels != 2u) ||
                bitsPerSample != 16u || sampleRate < 8000u ||
                sampleRate > 48000u) break;

            const uint32_t bytesPerFrame = (uint32_t)channels * 2u;
            uint32_t frames = chunkSize / bytesPerFrame;
            if (frames > UI_SOUND_MAX_FRAMES) frames = UI_SOUND_MAX_FRAMES;
            const size_t sampleCount = (size_t)frames * channels;
            if (frames == 0u ||
                fread(uiSoundBuffer, sizeof(int16_t), sampleCount, file) != sampleCount)
                break;

            int32_t peak = 0;
            for (size_t i = 0; i < sampleCount; ++i) {
                int32_t magnitude = uiSoundBuffer[i];
                if (magnitude < 0) magnitude = -magnitude;
                if (magnitude > peak) peak = magnitude;
            }
            if (peak > 0 && peak < 24000) {
                for (size_t i = 0; i < sampleCount; ++i) {
                    int32_t normalized = ((int32_t)uiSoundBuffer[i] * 24000) / peak;
                    if (normalized > 32767) normalized = 32767;
                    if (normalized < -32768) normalized = -32768;
                    uiSoundBuffer[i] = (int16_t)normalized;
                }
            }
            if (channels == 1u) {
                for (uint32_t i = frames; i > 0u; --i) {
                    const int16_t sample = uiSoundBuffer[i - 1u];
                    uiSoundBuffer[(i - 1u) * 2u] = sample;
                    uiSoundBuffer[(i - 1u) * 2u + 1u] = sample;
                }
            }
            ndspChnSetRate(0, (float)sampleRate);
            loaded = ui_sound_queue(frames);
            break;
        } else {
            if (chunkSize > 0x7fffffffu ||
                fseek(file, (long)(chunkSize + (chunkSize & 1u)), SEEK_CUR) != 0) break;
        }
    }

    fclose(file);
    return loaded;
}

static void ui_play_sound(UiSoundId sound) {
    if (!soundEnabled) return;
    if (!uiSoundReady) ui_sound_init();
    if (!uiSoundReady || !uiSoundBuffer) return;
    if (uiSoundWave.status == NDSP_WBUF_QUEUED ||
        uiSoundWave.status == NDSP_WBUF_PLAYING) return;
    if (ui_sound_load_custom(sound)) return;

    ndspChnSetRate(0, (float)UI_SOUND_RATE);
    float startFrequency = 620.0f;
    float endFrequency = 620.0f;
    unsigned int durationMs = 55u;
    switch (sound) {
        case UI_SOUND_SUCCESS:
            startFrequency = 620.0f; endFrequency = 920.0f; durationMs = 145u; break;
        case UI_SOUND_DISCONNECT:
            startFrequency = 720.0f; endFrequency = 390.0f; durationMs = 155u; break;
        case UI_SOUND_SEARCH:
            startFrequency = 420.0f; endFrequency = 760.0f; durationMs = 105u; break;
        case UI_SOUND_CLICK:
            startFrequency = 880.0f; endFrequency = 880.0f; durationMs = 28u; break;
        case UI_SOUND_BACK:
            startFrequency = 690.0f; endFrequency = 470.0f; durationMs = 78u; break;
        case UI_SOUND_GAMEPAD:
            startFrequency = 560.0f; endFrequency = 560.0f; durationMs = 24u; break;
        case UI_SOUND_CLOSE:
            startFrequency = 740.0f; endFrequency = 360.0f; durationMs = 205u; break;
        default:
            return;
    }

    unsigned int frames = (UI_SOUND_RATE * durationMs) / 1000u;
    if (frames == 0u) frames = 1u;
    if (frames > UI_SOUND_MAX_FRAMES) frames = UI_SOUND_MAX_FRAMES;
    float phase = 0.0f;
    for (unsigned int i = 0; i < frames; ++i) {
        const float progress = (float)i / (float)frames;
        const float frequency = startFrequency +
            (endFrequency - startFrequency) * progress;
        const float fadeIn = progress < 0.08f ? progress / 0.08f : 1.0f;
        const float fadeOut = progress > 0.82f ? (1.0f - progress) / 0.18f : 1.0f;
        const float envelope = fadeIn < fadeOut ? fadeIn : fadeOut;
        const int16_t sample = (int16_t)(sinf(phase) * 22000.0f * envelope);
        phase += 6.28318530718f * frequency / (float)UI_SOUND_RATE;
        if (phase >= 6.28318530718f) phase -= 6.28318530718f;
        uiSoundBuffer[i * 2u] = sample;
        uiSoundBuffer[i * 2u + 1u] = sample;
    }

    (void)ui_sound_queue(frames);
}

/* Geometria tactil compartida: consola inferior de 40x30 celdas (8x8 px).
 * Los botones dibujados empiezan en estas filas y columnas exactas.
 */
#define UI_CELL_SIZE 8
#define TOUCH_LEFT_COL 1
#define TOUCH_ROW_IP_PORT 8
#define TOUCH_ROW_SHORTCUTS 8
#define TOUCH_ROW_BRIGHTNESS 14
#define TOUCH_ROW_THEME 18
#define TOUCH_ROW_CONFIRM 12
#define TOUCH_ROW_UI_SOUNDS 22
#define TOUCH_ROW_TUTORIAL 26
#define TOUCH_ROW_INPUT_SOURCES 26
#define TOUCH_ROW_CAPTURE 9
static char topUiCache[UI_CACHE_ROWS][UI_CACHE_WIDTH];
static char bottomUiCache[UI_CACHE_ROWS][UI_CACHE_WIDTH];
static uint64_t topUiCacheStyle[UI_CACHE_ROWS];
static uint64_t bottomUiCacheStyle[UI_CACHE_ROWS];
static bool drawingBottomUi = false;
static unsigned int drawingUiRow = 1;

static void invalidate_bottom_ui_cache(void) {
    memset(bottomUiCache, 0, sizeof(bottomUiCache));
    memset(bottomUiCacheStyle, 0, sizeof(bottomUiCacheStyle));
    bottomUiNeedsRedraw = true;
}

static void invalidate_ui_cache(void) {
    memset(topUiCache, 0, sizeof(topUiCache));
    memset(bottomUiCache, 0, sizeof(bottomUiCache));
    memset(topUiCacheStyle, 0, sizeof(topUiCacheStyle));
    memset(bottomUiCacheStyle, 0, sizeof(bottomUiCacheStyle));
    topUiNeedsRedraw = true;
    bottomUiNeedsRedraw = true;
    topHudView = 0;
}

typedef enum {
    CAPTURE_NONE = 0,
    CAPTURE_IP_COMBO,
    CAPTURE_SCREEN_COMBO
} ComboCaptureMode;

static ComboCaptureMode comboCaptureMode = CAPTURE_NONE;
static u32 configuredIpCombo = KEY_L | KEY_R | KEY_DUP | KEY_X | KEY_START | KEY_SELECT;
static u32 configuredScreenCombo = KEY_L | KEY_R | KEY_DDOWN | KEY_B | KEY_START | KEY_SELECT;

static bool configMigrationDone = false;

static void migrate_config_file(const char *legacyPath, const char *newPath) {
    if (access(newPath, F_OK) == 0) return;

    FILE *source = fopen(legacyPath, "rb");
    if (!source) return;

    FILE *destination = fopen(newPath, "wb");
    if (!destination) {
        fclose(source);
        return;
    }

    char buffer[128];
    size_t count;
    bool ok = true;
    while ((count = fread(buffer, 1, sizeof(buffer), source)) > 0) {
        if (fwrite(buffer, 1, count, destination) != count) {
            ok = false;
            break;
        }
    }
    if (ferror(source)) ok = false;
    if (fclose(source) != 0) ok = false;
    if (fclose(destination) != 0) ok = false;
    if (!ok) remove(newPath);
}

static void ensure_config_dir(void) {
    mkdir("sdmc:/3ds", 0777);
    mkdir(CONFIG_DIR, 0777);
    mkdir(CONFIG_DIR "/sounds", 0777);
    if (configMigrationDone) return;

    /* Conserva automaticamente los ajustes creados por versiones anteriores. */
    static const char *legacyNames[] = { "ip.txt", "port.txt", "shortcuts.txt", "language.txt" };
    static const char *newPaths[] = { IP_CONFIG_FILE, PORT_CONFIG_FILE, COMBO_CONFIG_FILE, LANG_CONFIG_FILE };
    char legacyPath[96];
    for (size_t i = 0; i < sizeof(legacyNames) / sizeof(legacyNames[0]); ++i) {
        snprintf(legacyPath, sizeof(legacyPath), "%s/%s", LEGACY_CONFIG_DIR, legacyNames[i]);
        migrate_config_file(legacyPath, newPaths[i]);
    }
    configMigrationDone = true;
}

static const u32 physicalButtonMasks[PHYSICAL_REMAP_COUNT] = {
    KEY_A, KEY_B, KEY_X, KEY_Y, KEY_L, KEY_R,
    KEY_START, KEY_SELECT, KEY_DUP, KEY_DDOWN, KEY_DLEFT, KEY_DRIGHT,
    KEY_ZL, KEY_ZR
};

static const char *physicalButtonNames[PHYSICAL_REMAP_COUNT] = {
    "A", "B", "X", "Y", "L", "R", "START", "SELECT",
    "UP", "DOWN", "LEFT", "RIGHT", "ZL", "ZR"
};

static const char *remapTargetNames[REMAP_TARGET_COUNT] = {
    "A", "B", "X", "Y", "L", "R", "START", "SELECT",
    "UP", "DOWN", "LEFT", "RIGHT", "L3", "R3",
    "M1", "M2", "M3", "M4", "HOME", "L2 DIG", "R2 DIG"
};

static void reset_physical_remap(void) {
    for (unsigned int i = 0; i < PHYSICAL_REMAP_COUNT; ++i) {
        physicalRemap[i] = (uint8_t)i;
    }
    physicalRemap[12] = 19;
    physicalRemap[13] = 20;
}

static void load_physical_remap(void) {
    reset_physical_remap();
    FILE *file = fopen(PHYSICAL_REMAP_CONFIG_FILE, "r");
    if (!file) return;

    unsigned int version = 0;
    if (fscanf(file, "WAWICTRL_REMAP %u", &version) != 1 || (version != 1 && version != 2)) {
        fclose(file);
        return;
    }
    const unsigned int savedCount = version == 1 ? 12u : PHYSICAL_REMAP_COUNT;
    for (unsigned int i = 0; i < savedCount; ++i) {
        unsigned int target = 0;
        if (fscanf(file, "%u", &target) != 1 || target >= REMAP_TARGET_COUNT) {
            reset_physical_remap();
            break;
        }
        physicalRemap[i] = (uint8_t)target;
    }
    fclose(file);
}

static bool save_physical_remap(void) {
    ensure_config_dir();
    FILE *file = fopen(PHYSICAL_REMAP_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "WAWICTRL_REMAP 2\n") > 0;
    for (unsigned int i = 0; ok && i < PHYSICAL_REMAP_COUNT; ++i) {
        ok = fprintf(file, "%u\n", (unsigned int)physicalRemap[i]) > 0;
    }
    if (fclose(file) != 0) ok = false;
    return ok;
}

static uint32_t map_physical_buttons(
    u32 held,
    uint8_t *macroMask,
    bool *leftTriggerDigitalMode,
    bool *leftTriggerPressed,
    bool *rightTriggerDigitalMode,
    bool *rightTriggerPressed
) {
    uint32_t result = 0;
    if (macroMask) *macroMask = 0;
    if (leftTriggerDigitalMode) *leftTriggerDigitalMode = false;
    if (leftTriggerPressed) *leftTriggerPressed = false;
    if (rightTriggerDigitalMode) *rightTriggerDigitalMode = false;
    if (rightTriggerPressed) *rightTriggerPressed = false;

    for (unsigned int i = 0; i < PHYSICAL_REMAP_COUNT; ++i) {
        if (i >= 12u && (!new3ds_input_sources_available() || !new3dsControlsEnabled)) continue;
        const unsigned int target = physicalRemap[i];
        const bool isPressed = (held & physicalButtonMasks[i]) != 0;

        if (target == 19) {
            if (leftTriggerDigitalMode) *leftTriggerDigitalMode = true;
            if (isPressed && leftTriggerPressed) *leftTriggerPressed = true;
        } else if (target == 20) {
            if (rightTriggerDigitalMode) *rightTriggerDigitalMode = true;
            if (isPressed && rightTriggerPressed) *rightTriggerPressed = true;
        } else if (isPressed) {
            if (target <= 11) result |= (1u << target);
            else if (target == 12) result |= (1u << 12);
            else if (target == 13) result |= (1u << 13);
            else if (target >= 14 && target <= 17) {
                const unsigned int macroIndex = target - 14u;
                if (macroMask) *macroMask |= (uint8_t)(1u << macroIndex);
                const unsigned int controlIndex = TOUCH_CONTROL_MACRO1 + macroIndex;
                if (controlIndex < TOUCH_LAYOUT_CONTROL_COUNT) {
                    result |= touchLayout.controls[controlIndex].buttonMask & 0x0FFFu;
                }
            } else if (target == 18) result |= (1u << 18);
        }
    }
    return result;
}

static void load_editor_mode(void) {
    FILE *file = fopen(EDITOR_MODE_CONFIG_FILE, "r");
    unsigned int value = 1;
    layoutTapOpensEditor = true;
    if (file) {
        if (fscanf(file, "%u", &value) == 1 && value <= 1u) {
            layoutTapOpensEditor = value != 0;
        }
        fclose(file);
    }
}

static void save_editor_mode(void) {
    ensure_config_dir();
    FILE *file = fopen(EDITOR_MODE_CONFIG_FILE, "w");
    if (!file) return;
    (void)fprintf(file, "%u\n", layoutTapOpensEditor ? 1u : 0u);
    (void)fclose(file);
}

static void load_ui_preferences(void) {
    unsigned int hudValue = 1u;
    unsigned int soundValue = 1u;
    newHudEnabled = true;
    soundEnabled = true;
    FILE *file = fopen(UI_PREFERENCES_CONFIG_FILE, "r");
    if (!file) return;
    if (fscanf(file, "%u %u", &hudValue, &soundValue) == 2) {
        if (hudValue <= 1u) newHudEnabled = hudValue != 0u;
        if (soundValue <= 1u) soundEnabled = soundValue != 0u;
    }
    fclose(file);
}

static bool save_ui_preferences(void) {
    ensure_config_dir();
    FILE *file = fopen(UI_PREFERENCES_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "%u %u\n",
                      newHudEnabled ? 1u : 0u,
                      soundEnabled ? 1u : 0u) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static void toggle_hud_style(char statusMessage[96]) {
    newHudEnabled = !newHudEnabled;
    const bool saved = save_ui_preferences();
    snprintf(statusMessage, 96, UI_TEXT(
        saved ? "Interfaz %s guardada." : "Interfaz %s aplicada; no se pudo guardar.",
        saved ? "%s interface saved." : "%s interface applied; could not save."),
        newHudEnabled ? UI_TEXT("nueva", "new") : UI_TEXT("clasica", "classic"));
    invalidate_ui_cache();
}

static void toggle_sound_setting(char statusMessage[96]) {
    const bool enabling = !soundEnabled;
    if (soundEnabled) ui_play_sound(UI_SOUND_CLICK);
    soundEnabled = enabling;
    const bool saved = save_ui_preferences();
    if (soundEnabled) {
        ui_sound_init();
        ui_play_sound(UI_SOUND_CLICK);
    } else {
        ui_sound_wait_for_playback();
        ui_sound_shutdown();
    }
    snprintf(statusMessage, 96, UI_TEXT(
        saved ? "Sonidos %s." : "Sonidos %s; no se pudo guardar.",
        saved ? "turned %s." : "turned %s; could not save."),
        soundEnabled ? UI_TEXT("activados", "on") : UI_TEXT("desactivados", "off"));
}

static void load_tutorial_seen(void) {
    FILE *file = fopen(TUTORIAL_CONFIG_FILE, "r");
    unsigned int value = 0;
    tutorialSeen = false;
    if (file) {
        if (fscanf(file, "%u", &value) == 1 && value == 1u) tutorialSeen = true;
        fclose(file);
    }
}

static bool save_tutorial_seen(void) {
    ensure_config_dir();
    FILE *file = fopen(TUTORIAL_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "1\n") > 0;
    if (fclose(file) != 0) ok = false;
    if (ok) tutorialSeen = true;
    return ok;
}

static void load_saved_language(void) {
    FILE *file = fopen(LANG_CONFIG_FILE, "r");
    char value[8] = "";
    currentLanguage = LANG_ES;
    if (!file) return;
    if (fgets(value, sizeof(value), file)) {
        value[strcspn(value, "\r\n")] = '\0';
        if (strcmp(value, "en") == 0) currentLanguage = LANG_EN;
    }
    fclose(file);
}

static bool save_language(void) {
    ensure_config_dir();
    FILE *file = fopen(LANG_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "%s\n", currentLanguage == LANG_EN ? "en" : "es") > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static bool save_theme(void) {
    ensure_config_dir();
    FILE *file = fopen(THEME_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "%u\n", currentThemeIndex % 5u) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static void load_saved_theme(void) {
    FILE *file = fopen(THEME_CONFIG_FILE, "r");
    unsigned int value = 0;
    currentThemeIndex = 0;
    if (file) {
        if (fscanf(file, "%u", &value) == 1 && value < 5u) {
            currentThemeIndex = value;
        }
        fclose(file);
    }
    apply_ui_theme();
}

static bool save_brightness_level(int level) {
    ensure_config_dir();
    FILE *file = fopen(BRIGHTNESS_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "%d\n", level) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static bool apply_brightness_level(int level) {
    if (!lcdReady || level < 1 || level > 5) return false;

    const int previousLevel = brightnessLevel;
    Result topResult = GSPLCD_SetBrightness(GSPLCD_SCREEN_TOP, (u32)level);
    if (R_FAILED(topResult)) return false;

    Result bottomResult = GSPLCD_SetBrightness(GSPLCD_SCREEN_BOTTOM, (u32)level);
    if (R_FAILED(bottomResult)) {
        (void)GSPLCD_SetBrightness(GSPLCD_SCREEN_TOP, (u32)previousLevel);
        return false;
    }

    brightnessLevel = level;
    return true;
}

static bool set_display_brightness(int level, char statusMessage[96]) {
    if (!lcdReady) {
        snprintf(statusMessage, 96, "%s",
                 UI_TEXT("No se pudo cambiar el brillo.", "Could not change screen brightness."));
        return false;
    }
    if (level < 1) level = 1;
    if (level > 5) level = 5;

    if (!apply_brightness_level(level)) {
        snprintf(statusMessage, 96, "%s",
                 UI_TEXT("Error al aplicar el brillo a las pantallas.",
                         "Could not apply brightness to both screens."));
        return false;
    }
    if (!save_brightness_level(brightnessLevel)) {
        snprintf(statusMessage, 96, UI_TEXT("Brillo %d/5 aplicado; no se pudo guardar.",
                                              "Brightness %d/5 applied; could not save."), brightnessLevel);
        return false;
    }
    snprintf(statusMessage, 96, UI_TEXT("Brillo de ambas pantallas: %d/5.",
                                          "Both screen brightness: %d/5."), brightnessLevel);
    return true;
}

static void load_saved_brightness(void) {
    u8 systemSettings[2] = { 0, 0 };
    originalSystemBrightnessValid = false;
    originalSystemBrightness = 3;

    if (cfguReady &&
        R_SUCCEEDED(CFGU_GetConfigInfoBlk2(sizeof(systemSettings), 0x00050001u, systemSettings)) &&
        systemSettings[1] >= 1 && systemSettings[1] <= 5) {
        originalSystemBrightness = systemSettings[1];
        originalSystemBrightnessValid = true;
    }

    int selectedLevel = originalSystemBrightness;
    FILE *file = fopen(BRIGHTNESS_CONFIG_FILE, "r");
    int savedLevel = 0;
    if (file) {
        if (fscanf(file, "%d", &savedLevel) == 1 && savedLevel >= 1 && savedLevel <= 5) {
            selectedLevel = savedLevel;
        }
        fclose(file);
    }

    /* Let apply_brightness_level() know the level actually present before applying the preference. */
    brightnessLevel = originalSystemBrightness;
    if (lcdReady && (selectedLevel != originalSystemBrightness ||
                     !originalSystemBrightnessValid)) {
        if (!apply_brightness_level(selectedLevel)) {
            brightnessLevel = originalSystemBrightness;
        }
    } else {
        brightnessLevel = selectedLevel;
    }
}

static void update_battery_status(bool force) {
    if (!mcuReady) return;
    const u64 now = osGetTime();
    if (!force && lastBatteryPollMs != 0 &&
        now - lastBatteryPollMs < 60000u) return;

    lastBatteryPollMs = now;
    u8 level = 0;
    if (R_SUCCEEDED(MCUHWC_GetBatteryLevel(&level)) && level <= 100) {
        batteryPercent = (int)level;
    } else {
        batteryPercent = -1;
    }
}

static const char *current_theme_name(void) {
    unsigned int index = currentThemeIndex % 5u;
    return currentLanguage == LANG_ES
        ? UI_THEME_NAMES_ES[index] : UI_THEME_NAMES_EN[index];
}

static void cycle_ui_theme(char statusMessage[96]) {
    currentThemeIndex = (currentThemeIndex + 1u) % 5u;
    apply_ui_theme();
    if (save_theme()) {
        snprintf(statusMessage, 96, UI_TEXT("Paleta aplicada: %s", "Palette applied: %s"),
                 current_theme_name());
    } else {
        snprintf(statusMessage, 96, "%s",
                 UI_TEXT("Paleta aplicada, pero no guardada en SD.",
                         "Palette applied but not saved to SD card."));
    }
    invalidate_ui_cache();
}

static void toggle_language(char statusMessage[96]) {
    currentLanguage = currentLanguage == LANG_ES ? LANG_EN : LANG_ES;
    if (save_language())
        snprintf(statusMessage, 96, "%s", UI_TEXT("Idioma guardado.", "Language saved."));
    else
        snprintf(statusMessage, 96, "%s", UI_TEXT("Idioma aplicado, pero no guardado.", "Language applied but not saved."));
    invalidate_ui_cache();
}

static void put_u16_be(uint8_t *dst, uint16_t value) {
    dst[0] = (uint8_t)((value >> 8) & 0xff);
    dst[1] = (uint8_t)(value & 0xff);
}

static void put_u32_be(uint8_t *dst, uint32_t value) {
    dst[0] = (uint8_t)((value >> 24) & 0xff);
    dst[1] = (uint8_t)((value >> 16) & 0xff);
    dst[2] = (uint8_t)((value >> 8) & 0xff);
    dst[3] = (uint8_t)(value & 0xff);
}

/* Comprueba IPv4 decimal estricta y devuelve una version normalizada. */
static bool parse_ipv4(const char *text, char normalized[INET_ADDRSTRLEN],
                       struct in_addr *address) {
    unsigned int octets[4] = {0, 0, 0, 0};
    unsigned int part = 0;
    unsigned int digits = 0;
    unsigned int value = 0;

    if (!text || !*text) return false;

    for (const char *p = text; ; ++p) {
        if (*p >= '0' && *p <= '9') {
            value = value * 10u + (unsigned int)(*p - '0');
            digits++;
            if (digits > 3 || value > 255) return false;
        } else if (*p == '.' || *p == '\0') {
            if (digits == 0 || part >= 4) return false;
            octets[part++] = value;
            value = 0;
            digits = 0;
            if (*p == '\0') break;
        } else {
            return false;
        }
    }

    if (part != 4) return false;
    if (octets[0] == 0 && octets[1] == 0 &&
        octets[2] == 0 && octets[3] == 0) return false;

    snprintf(normalized, INET_ADDRSTRLEN, "%u.%u.%u.%u",
             octets[0], octets[1], octets[2], octets[3]);
    return inet_aton(normalized, address) != 0;
}

static void load_saved_ip(char targetIp[INET_ADDRSTRLEN],
                          struct in_addr *targetAddress) {
    FILE *file = fopen(IP_CONFIG_FILE, "r");
    char input[32];
    char normalized[INET_ADDRSTRLEN];
    struct in_addr parsed;

    if (!file) return;

    if (fgets(input, sizeof(input), file)) {
        input[strcspn(input, "\r\n")] = '\0';
        if (parse_ipv4(input, normalized, &parsed)) {
            snprintf(targetIp, INET_ADDRSTRLEN, "%s", normalized);
            *targetAddress = parsed;
        }
    }

    fclose(file);
}

static bool save_ip(const char *targetIp) {
    ensure_config_dir();
    FILE *file = fopen(IP_CONFIG_FILE, "w");
    if (!file) return false;

    bool ok = fprintf(file, "%s\n", targetIp) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static void load_saved_port(int *port) {
    FILE *file = fopen(PORT_CONFIG_FILE, "r");
    int value = 0;
    if (!file) return;
    if (fscanf(file, "%d", &value) == 1 && value >= 1024 && value <= 65535) {
        *port = value;
    }
    fclose(file);
}

static bool save_port(int port) {
    ensure_config_dir();
    FILE *file = fopen(PORT_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "%d\n", port) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static bool save_recent_endpoints(void) {
    ensure_config_dir();
    FILE *file = fopen(RECENT_ENDPOINT_FILE, "w");
    if (!file) return false;
    bool ok = true;
    for (unsigned int i = 0; i < recentEndpointCount && i < RECENT_ENDPOINT_COUNT; ++i) {
        if (fprintf(file, "%s %d\n", recentEndpoints[i].ip, recentEndpoints[i].port) < 0) {
            ok = false;
            break;
        }
    }
    if (fclose(file) != 0) ok = false;
    return ok;
}

static void load_recent_endpoints(void) {
    FILE *file = fopen(RECENT_ENDPOINT_FILE, "r");
    char line[64];
    recentEndpointCount = 0;
    memset(recentEndpoints, 0, sizeof(recentEndpoints));
    if (!file) return;

    while (fgets(line, sizeof(line), file) &&
           recentEndpointCount < RECENT_ENDPOINT_COUNT) {
        char inputIp[INET_ADDRSTRLEN];
        char normalized[INET_ADDRSTRLEN];
        int port = 0;
        struct in_addr parsed;
        if (sscanf(line, "%15s %d", inputIp, &port) != 2 ||
            port < 1024 || port > 65535 ||
            !parse_ipv4(inputIp, normalized, &parsed)) {
            continue;
        }

        bool duplicate = false;
        for (unsigned int i = 0; i < recentEndpointCount; ++i) {
            if (strcmp(recentEndpoints[i].ip, normalized) == 0 &&
                recentEndpoints[i].port == port) {
                duplicate = true;
                break;
            }
        }
        if (!duplicate) {
            snprintf(recentEndpoints[recentEndpointCount].ip, INET_ADDRSTRLEN, "%s", normalized);
            recentEndpoints[recentEndpointCount].port = port;
            recentEndpointCount++;
        }
    }
    fclose(file);
}

static void remember_recent_endpoint(const struct sockaddr_in *destination) {
    if (!destination || destination->sin_family != AF_INET) return;
    const char *addressText = inet_ntoa(destination->sin_addr);
    if (!addressText) return;

    RecentEndpoint candidate;
    snprintf(candidate.ip, sizeof(candidate.ip), "%s", addressText);
    candidate.port = (int)ntohs(destination->sin_port);

    if (recentEndpointCount > 0 &&
        strcmp(recentEndpoints[0].ip, candidate.ip) == 0 &&
        recentEndpoints[0].port == candidate.port) {
        return;
    }

    RecentEndpoint updated[RECENT_ENDPOINT_COUNT];
    memset(updated, 0, sizeof(updated));
    updated[0] = candidate;
    unsigned int count = 1;
    for (unsigned int i = 0; i < recentEndpointCount && count < RECENT_ENDPOINT_COUNT; ++i) {
        bool duplicate = strcmp(recentEndpoints[i].ip, candidate.ip) == 0 &&
                         recentEndpoints[i].port == candidate.port;
        if (!duplicate) updated[count++] = recentEndpoints[i];
    }
    memcpy(recentEndpoints, updated, sizeof(recentEndpoints));
    recentEndpointCount = count;
    (void)save_recent_endpoints();
}

static void format_recent_endpoint_label(unsigned int index, char output[32]) {
    if (index >= recentEndpointCount || index >= RECENT_ENDPOINT_COUNT) {
        snprintf(output, 32, "%s", UI_TEXT("SIN HISTORIAL", "NO HISTORY"));
        return;
    }
    snprintf(output, 32, "%s", recentEndpoints[index].ip);
}

static bool valid_combo_mask(u32 mask) {
    return (mask & ~COMBO_KEY_MASK) == 0 && __builtin_popcount(mask) >= 2;
}

static bool ambiguous_combo_pair(u32 first, u32 second) {
    u32 shared = first & second;
    return shared == first || shared == second;
}

static void load_saved_combos(void) {
    FILE *file = fopen(COMBO_CONFIG_FILE, "r");
    unsigned int ipMask = 0;
    unsigned int screenMask = 0;
    if (!file) return;
    if (fscanf(file, "%u %u", &ipMask, &screenMask) == 2 &&
        valid_combo_mask((u32)ipMask) && valid_combo_mask((u32)screenMask) &&
        !ambiguous_combo_pair((u32)ipMask, (u32)screenMask)) {
        configuredIpCombo = (u32)ipMask;
        configuredScreenCombo = (u32)screenMask;
    }
    fclose(file);
}

static bool save_combos(void) {
    ensure_config_dir();
    FILE *file = fopen(COMBO_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "%u %u\n",
                      (unsigned int)configuredIpCombo,
                      (unsigned int)configuredScreenCombo) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static void change_target_port(int *targetPort, struct sockaddr_in *destination,
                               char statusMessage[96]) {
    SwkbdState keyboard;
    char input[8];
    snprintf(input, sizeof(input), "%d", *targetPort);
    swkbdInit(&keyboard, SWKBD_TYPE_NUMPAD, 2, 5);
    swkbdSetFeatures(&keyboard, SWKBD_DARKEN_TOP_SCREEN | SWKBD_FIXED_WIDTH);
    swkbdSetValidation(&keyboard, SWKBD_NOTEMPTY, 0, 0);
    swkbdSetHintText(&keyboard, UI_TEXT("Puerto UDP (1024 a 65535)", "UDP port (1024 to 65535)"));
    swkbdSetInitialText(&keyboard, input);

    SwkbdButton button = swkbdInputText(&keyboard, input, sizeof(input));
    invalidate_ui_cache();
    if (button != SWKBD_BUTTON_RIGHT) return;

    char *end = NULL;
    long value = strtol(input, &end, 10);
    if (end == input || *end != '\0' || value < 1024 || value > 65535) {
        snprintf(statusMessage, 96, UI_TEXT("Puerto invalido (1024-65535). Se mantiene %d.", "Invalid port (1024-65535). Keeping %d."), *targetPort);
        return;
    }

    *targetPort = (int)value;
    destination->sin_port = htons((uint16_t)*targetPort);
    receiverConnected = false;
    lastReceiverAckMs = 0;
    forceNetworkSend = true;
    if (save_port(*targetPort)) {
        snprintf(statusMessage, 96, UI_TEXT("Puerto UDP actualizado: %d", "UDP port updated: %d"), *targetPort);
    } else {
        snprintf(statusMessage, 96, UI_TEXT("Puerto aplicado, pero no guardado en SD: %d", "Port applied but not saved to SD: %d"), *targetPort);
    }
}

static void begin_combo_capture(ComboCaptureMode mode, char statusMessage[96]) {
    comboCaptureMode = mode;
    statusMessage[0] = '\0';
}

static bool finish_combo_capture(u32 held, char statusMessage[96]) {
    u32 captured = held & COMBO_KEY_MASK;
    if (!valid_combo_mask(captured)) {
        snprintf(statusMessage, 96, UI_TEXT("Usa al menos dos botones fisicos y vuelve a guardar.", "Hold at least two physical buttons, then save again."));
        return false;
    }

    if (comboCaptureMode == CAPTURE_IP_COMBO) {
        if (ambiguous_combo_pair(captured, configuredScreenCombo)) {
            snprintf(statusMessage, 96, UI_TEXT("El atajo debe tener botones propios, distintos al de pantalla.", "The shortcut must have buttons not shared with the screen shortcut."));
            return false;
        }
        configuredIpCombo = captured;
    } else if (comboCaptureMode == CAPTURE_SCREEN_COMBO) {
        if (ambiguous_combo_pair(captured, configuredIpCombo)) {
            snprintf(statusMessage, 96, UI_TEXT("El atajo debe tener botones propios, distintos al de IP.", "The shortcut must have buttons not shared with the IP shortcut."));
            return false;
        }
        configuredScreenCombo = captured;
    } else {
        return false;
    }

    comboCaptureMode = CAPTURE_NONE;
    if (save_combos()) {
        snprintf(statusMessage, 96, UI_TEXT("Combinacion guardada en la SD.", "Shortcut saved to SD."));
    } else {
        snprintf(statusMessage, 96, UI_TEXT("Combinacion aplicada, pero no guardada en SD.", "Shortcut applied but not saved to SD."));
    }
    return true;
}

static bool save_input_sources(void);
static void log_network_event(const char *event, int code, const char *detail);
static void start_motion_sensors(char statusMessage[96]);
static void stop_motion_sensors(void);
static void set_motion_sensors_enabled(bool enabled, char statusMessage[96]);
static void reset_stick_actions(void);
static bool save_stick_actions(void);
static void draw_stick_actions_menu(void);

static void reset_configuration(char targetIp[INET_ADDRSTRLEN], int *targetPort,
                                struct sockaddr_in *destination, char statusMessage[96]) {
    (void)targetIp; /* La IP depende de la red local; se conserva para evitar perder el destino valido. */
    *targetPort = TARGET_PORT;
    receiverDiscoveryMenuMode = false;
    discoveredReceiverCount = 0;
    destination->sin_port = htons((uint16_t)TARGET_PORT);
    receiverConnected = false;
    lastReceiverAckMs = 0;
    forceNetworkSend = true;
    configuredIpCombo = KEY_L | KEY_R | KEY_DUP | KEY_X | KEY_START | KEY_SELECT;
    configuredScreenCombo = KEY_L | KEY_R | KEY_DDOWN | KEY_B | KEY_START | KEY_SELECT;
    currentLanguage = LANG_ES;
    newHudEnabled = true;
    soundEnabled = true;
    resetConfirmPending = false;
    physicalControlsEnabled = true;
    touchscreenControlsEnabled = true;
    new3dsControlsEnabled = true;
    new3dsCompatibilityOverride = false;
    const bool restartMotionSensors = !motionSensorsEnabled;
    motionSensorsEnabled = true;
    if (restartMotionSensors) start_motion_sensors(statusMessage);
    new3dsOverrideConfirmPending = false;
    unavailableNew3dsTapCount = 0;
    bool inputSourcesOk = save_input_sources();
    bool portOk = save_port(*targetPort);
    bool comboOk = save_combos();
    bool langOk = save_language();
    bool uiPreferencesOk = save_ui_preferences();
    ui_sound_init();
    currentThemeIndex = 0;
    apply_ui_theme();
    bool themeOk = save_theme();
    bool brightnessOk = set_display_brightness(3, statusMessage);
    touch_layout_init_defaults(&touchLayout);
    bool layoutOk = touch_layout_save(&touchLayout, TOUCH_LAYOUT_FILE);
    reset_physical_remap();
    bool remapOk = save_physical_remap();
    reset_stick_actions();
    bool stickActionsOk = save_stick_actions();
    layoutTapOpensEditor = true;
    save_editor_mode();
    layoutTemplateMenuMode = false;
    physicalRemapMenuMode = false;
    remapChoosingTarget = false;
    stickActionsMenuMode = false;
    stickActionStickSelected = false;
    stickActionButtonMenuMode = false;
    if (portOk && comboOk && langOk && uiPreferencesOk && themeOk && brightnessOk && layoutOk && remapOk && inputSourcesOk && stickActionsOk)
        snprintf(statusMessage, 96, "%s", UI_TEXT("Ajustes restaurados. IP conservada.", "Settings restored. IP kept."));
    else
        snprintf(statusMessage, 96, "%s", UI_TEXT("Valores restaurados; hubo un error al guardar en SD.", "Settings restored; there was an error saving to SD."));
}



/* 3DCP v5: source flags, relative touchpad data and raw New 3DS inputs. */
typedef struct {
    uint8_t flags, sourceFlags, touchpadFlags, new3dsButtonFlags;
    uint32_t buttons;
    int16_t circleX, circleY;
    uint16_t touchX, touchY;
    int16_t rightStickX, rightStickY;
    uint8_t leftTrigger, rightTrigger;
    int16_t mouseDx, mouseDy;
    int16_t new3dsCStickX, new3dsCStickY;
} ControllerFrameState;

static bool controller_frame_state_equal(const ControllerFrameState *a, const ControllerFrameState *b) {
    return a->flags == b->flags && a->sourceFlags == b->sourceFlags &&
           a->touchpadFlags == b->touchpadFlags && a->buttons == b->buttons &&
           a->circleX == b->circleX && a->circleY == b->circleY &&
           a->touchX == b->touchX && a->touchY == b->touchY &&
           a->rightStickX == b->rightStickX && a->rightStickY == b->rightStickY &&
           a->leftTrigger == b->leftTrigger && a->rightTrigger == b->rightTrigger &&
           a->mouseDx == b->mouseDx && a->mouseDy == b->mouseDy &&
           a->new3dsButtonFlags == b->new3dsButtonFlags &&
           a->new3dsCStickX == b->new3dsCStickX &&
           a->new3dsCStickY == b->new3dsCStickY;
}

static size_t build_motion_packet(
    uint8_t packet[MOTION_PACKET_MAX_SIZE],
    uint16_t sequence,
    const WawiMotionSample *samples,
    size_t sampleCount
) {
    uint16_t flags = 0;
    if (wawi_motion_capture_accelerometer_enabled(&motionCapture)) {
        flags |= WAWI_MOTION_FLAG_ACCEL_ENABLED;
    }
    if (wawi_motion_capture_gyroscope_enabled(&motionCapture)) {
        flags |= WAWI_MOTION_FLAG_GYRO_ENABLED;
    }
    if (wawi_motion_capture_accel_calibrated(&motionCapture)) {
        flags |= WAWI_MOTION_FLAG_ACCEL_CALIBRATED;
    }
    if (wawi_motion_capture_gyro_calibrated(&motionCapture)) {
        flags |= WAWI_MOTION_FLAG_GYRO_CALIBRATED;
    }

    return wawi_motion_packet_encode(
        packet, MOTION_PACKET_MAX_SIZE, sequence, flags,
        wawi_motion_capture_accel_raw_per_g(&motionCapture),
        wawi_motion_capture_gyro_raw_per_dps_x1000(&motionCapture),
        samples, sampleCount
    );
}

static void build_packet(uint8_t packet[PACKET_SIZE], uint16_t sequence, const ControllerFrameState *state) {
    packet[0] = '3'; packet[1] = 'D'; packet[2] = 'C'; packet[3] = 'P';
    packet[4] = 5; packet[5] = state->flags;
    put_u16_be(&packet[6], sequence);
    put_u32_be(&packet[8], state->buttons);
    put_u16_be(&packet[12], (uint16_t)state->circleX);
    put_u16_be(&packet[14], (uint16_t)state->circleY);
    put_u16_be(&packet[16], state->touchX);
    put_u16_be(&packet[18], state->touchY);
    put_u16_be(&packet[20], (uint16_t)state->rightStickX);
    put_u16_be(&packet[22], (uint16_t)state->rightStickY);
    packet[24] = state->leftTrigger; packet[25] = state->rightTrigger;
    packet[26] = state->sourceFlags; packet[27] = state->touchpadFlags;
    put_u16_be(&packet[28], (uint16_t)state->mouseDx);
    put_u16_be(&packet[30], (uint16_t)state->mouseDy);
    put_u16_be(&packet[32], (uint16_t)state->new3dsCStickX);
    put_u16_be(&packet[34], (uint16_t)state->new3dsCStickY);
    packet[36] = state->new3dsButtonFlags;
}
/* ACK 3DCA v1: confirma que Android recibio y valido un paquete 3DCP. */
static bool is_receiver_ack(const uint8_t *packet, ssize_t length) {
    return length == ACK_SIZE &&
           packet[0] == '3' && packet[1] == 'D' &&
           packet[2] == 'C' && packet[3] == 'A' &&
           packet[4] == 1 && packet[5] == 0;
}

static bool poll_receiver_ack(const struct sockaddr_in *destination,
                              uint16_t nextSequence) {
    uint8_t ack[ACK_SIZE];
    struct sockaddr_in source;
    socklen_t sourceLength;
    bool acknowledged = false;

    for (;;) {
        memset(&source, 0, sizeof(source));
        sourceLength = sizeof(source);
        ssize_t received = recvfrom(udpSocket, ack, sizeof(ack), 0,
                                    (struct sockaddr *)&source, &sourceLength);
        if (received < 0) {
            if (errno == EAGAIN || errno == EWOULDBLOCK || errno == EINTR) break;
            break;
        }

        if (!is_receiver_ack(ack, received)) continue;
        if (source.sin_addr.s_addr != destination->sin_addr.s_addr ||
            ntohs(source.sin_port) != ntohs(destination->sin_port)) continue;

        uint16_t ackSequence = (uint16_t)(((uint16_t)ack[6] << 8) | ack[7]);
        uint16_t age = (uint16_t)(nextSequence - ackSequence);
        if (age >= 120) continue;

        if (!receiverConnected) remember_recent_endpoint(destination);
        receiverConnected = true;
        lastReceiverAckMs = osGetTime();
        acknowledged = true;
    }
    return acknowledged;
}

static bool save_input_sources(void) {
    FILE *file = fopen(INPUT_SOURCES_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "WAWICTRL_SOURCES 4\n%u %u %u %u %u\n",
        physicalControlsEnabled ? 1u : 0u,
        touchscreenControlsEnabled ? 1u : 0u,
        new3dsControlsEnabled ? 1u : 0u,
        new3dsCompatibilityOverride ? 1u : 0u,
        motionSensorsEnabled ? 1u : 0u) > 0;
    if (fclose(file) != 0) ok = false;
    return ok;
}

static void load_input_sources(void) {
    physicalControlsEnabled = true;
    touchscreenControlsEnabled = true;
    new3dsControlsEnabled = true;
    new3dsCompatibilityOverride = false;
    motionSensorsEnabled = true;
    FILE *file = fopen(INPUT_SOURCES_CONFIG_FILE, "r");
    if (!file) return;
    char header[40];
    unsigned int version = 0;
    if (fgets(header, sizeof(header), file) &&
        sscanf(header, "WAWICTRL_SOURCES %u", &version) == 1 &&
        (version == 2 || version == 3 || version == 4)) {
        unsigned int physical = 1, touch = 1, new3ds = 1, override = 0, motion = 1;
        int fields = version == 4
            ? fscanf(file, "%u %u %u %u %u", &physical, &touch, &new3ds, &override, &motion)
            : (version == 3
                ? fscanf(file, "%u %u %u %u", &physical, &touch, &new3ds, &override)
                : fscanf(file, "%u %u %u", &physical, &touch, &new3ds));
        if (fields == (version == 4 ? 5 : (version == 3 ? 4 : 3))) {
            physicalControlsEnabled = physical != 0;
            touchscreenControlsEnabled = touch != 0;
            new3dsControlsEnabled = new3ds != 0;
            new3dsCompatibilityOverride = version >= 3 && override != 0;
            motionSensorsEnabled = version >= 4 ? motion != 0 : true;
        }
    } else {
        rewind(file);
        unsigned int legacyFirst = 0, legacySecond = 0, physical = 1, touch = 1;
        if (fscanf(file, "%u %u %u %u", &legacyFirst, &legacySecond, &physical, &touch) == 4) {
            physicalControlsEnabled = physical != 0;
            touchscreenControlsEnabled = touch != 0;
        }
    }
    fclose(file);
}

static void set_new3ds_controls_enabled(bool enabled) {
    new3dsControlsEnabled = enabled;
    (void)save_input_sources();
}

static void set_physical_controls_enabled(bool enabled) {
    physicalControlsEnabled = enabled; (void)save_input_sources();
}

static void set_touchscreen_controls_enabled(bool enabled) {
    touchscreenControlsEnabled = enabled;
    if (!enabled) { touch_layout_cancel_touchpad(&touchLayout); touchLayout.holdMask = 0; }
    (void)save_input_sources();
}

static void stop_motion_sensors(void) {
    wawi_motion_capture_stop(&motionCapture);
    memset(&motionLatestAccel, 0, sizeof(motionLatestAccel));
    memset(&motionLatestGyro, 0, sizeof(motionLatestGyro));
    motionHaveAccelSample = false;
    motionHaveGyroSample = false;
}

static void start_motion_sensors(char statusMessage[96]) {
    stop_motion_sensors();
    if (wawi_motion_capture_start(&motionCapture)) {
        log_network_event(
            "Sensores de movimiento HID activados",
            0,
            "accelerometer/gyroscope capture worker started; keep the console still during accel scale and gyro bias calibration"
        );
        if (lcdReady && motionCapture.gyroscope_enabled) {
            snprintf(statusMessage, 96,
                     UI_TEXT("Calibrando IMU: manten la 3DS quieta.",
                             "Calibrating IMU: keep the 3DS still."));
        } else if (lcdReady && motionCapture.accelerometer_enabled) {
            snprintf(statusMessage, 96,
                     UI_TEXT("Acelerometro activo; giroscopio no disponible.",
                             "Accelerometer active; gyroscope unavailable."));
        } else if (statusMessage[0] != '\0') {
            statusMessage[0] = '\0';
        }
    } else {
        log_network_event(
            "Sensores de movimiento no disponibles",
            -1,
            "HID sensor activation or capture-thread startup failed; controller input remains active"
        );
        if (lcdReady) {
            snprintf(statusMessage, 96,
                     UI_TEXT("IMU no disponible; mando normal activo.",
                             "IMU unavailable; standard controls remain active."));
        }
    }
}

static void set_motion_sensors_enabled(bool enabled, char statusMessage[96]) {
    if (motionSensorsEnabled == enabled) return;
    motionSensorsEnabled = enabled;
    if (enabled) {
        start_motion_sensors(statusMessage);
    } else {
        stop_motion_sensors();
        snprintf(statusMessage, 96,
                 UI_TEXT("Sensores de movimiento desactivados.",
                         "Motion sensors disabled."));
        log_network_event("Sensores de movimiento desactivados", 0,
                          "capture worker stopped; 3DMS calculations and transmission disabled");
    }
    (void)save_input_sources();
}

static void reset_stick_actions(void) {
    for (unsigned int i = 0; i < 2; ++i) {
        stickActions[i].target = STICK_ACTION_NONE;
        stickActions[i].thresholdPercent = 50;
        stickActions[i].mode = STICK_ACTION_HOLD;
        stick_action_reset_runtime(&stickActionRuntime[i]);
    }
}

static void load_stick_actions(void) {
    reset_stick_actions();
    FILE *file = fopen(STICK_ACTIONS_CONFIG_FILE, "r");
    if (!file) return;

    char header[48];
    unsigned int version = 0;
    if (!fgets(header, sizeof(header), file) ||
        sscanf(header, "WAWICTRL_STICK_ACTIONS %u", &version) != 1 ||
        version != 1u) {
        fclose(file);
        return;
    }

    bool valid = true;
    for (unsigned int i = 0; i < 2; ++i) {
        unsigned int target = STICK_ACTION_NONE, threshold = 50, mode = STICK_ACTION_HOLD;
        if (fscanf(file, "%u %u %u", &target, &threshold, &mode) != 3 ||
            target > STICK_ACTION_NONE || threshold < 5u || threshold > 100u ||
            (mode != STICK_ACTION_HOLD && mode != STICK_ACTION_PULSE)) {
            valid = false;
            break;
        }
        stickActions[i].target = (uint8_t)target;
        stickActions[i].thresholdPercent = (uint8_t)threshold;
        stickActions[i].mode = (uint8_t)mode;
    }
    fclose(file);
    if (!valid) reset_stick_actions();
}

static bool save_stick_actions(void) {
    ensure_config_dir();
    FILE *file = fopen(STICK_ACTIONS_CONFIG_FILE, "w");
    if (!file) return false;
    bool ok = fprintf(file, "WAWICTRL_STICK_ACTIONS 1\n") > 0;
    for (unsigned int i = 0; ok && i < 2; ++i) {
        const StickActionConfig *action = &stickActions[i];
        ok = fprintf(file, "%u %u %u\n",
                     (unsigned int)action->target,
                     (unsigned int)action->thresholdPercent,
                     (unsigned int)action->mode) > 0;
    }
    if (fclose(file) != 0) ok = false;
    return ok;
}

static const char *stick_action_target_label(uint8_t target) {
    static const char *const names[] = {
        "A", "B", "X", "Y", "L", "R", "START", "SELECT",
        "UP", "DOWN", "LEFT", "RIGHT", "L3", "R3",
        "M1", "M2", "M3", "M4", "HOME", "L2", "R2", "NONE"
    };
    return target <= STICK_ACTION_NONE ? names[target] : "NONE";
}



static void cleanup(void) {
    ui_sound_shutdown();
    /* Stop the sensor worker before HID/SOC resources are released. */
    wawi_motion_capture_stop(&motionCapture);
    if (hidReady) {
        hidExit();
        hidReady = false;
    }
    /* Restaurar siempre las dos pantallas al cerrar el homebrew. */
    if (lcdReady) {
        (void)GSPLCD_PowerOnAllBacklights();
        topScreenOff = false;
        bottomScreenOff = false;
        if (originalSystemBrightnessValid) {
            (void)GSPLCD_SetBrightness(GSPLCD_SCREEN_TOP, (u32)originalSystemBrightness);
            (void)GSPLCD_SetBrightness(GSPLCD_SCREEN_BOTTOM, (u32)originalSystemBrightness);
        }
        gspLcdExit();
        lcdReady = false;
    }
    if (mcuReady) {
        mcuHwcExit();
        mcuReady = false;
    }
    if (cfguReady) {
        cfguExit();
        cfguReady = false;
    }
    if (udpSocket >= 0) {
        close(udpSocket);
        udpSocket = -1;
    }
    if (socReady) {
        socExit();
        socReady = false;
    }
    if (socBuffer) {
        free(socBuffer);
        socBuffer = NULL;
    }
}

static void wait_for_b_exit(void) {
    consoleSelect(&topConsole);
    printf("\n\n%s\n", UI_TEXT("Pulsa B para salir del mensaje de error.", "Press B to leave this error screen."));
    while (aptMainLoop()) {
        if (aptCheckHomePressRejected()) {
            returnToCaller = launchedFromHomebrew;
            break;
        }
        hidScanInput();
        if (hidKeysDown() & KEY_B) break;
        gspWaitForVBlank();
    }
}

static bool set_screen_power(bool turnTopOff, bool turnBottomOff,
                             char statusMessage[96]) {
    if (!lcdReady) {
        snprintf(statusMessage, 96, "%s",
                 UI_TEXT("Control de pantalla LCD no disponible.",
                         "LCD backlight control is unavailable."));
        return false;
    }

    if (turnTopOff != topScreenOff) {
        Result result = turnTopOff
            ? GSPLCD_PowerOffBacklight(GSPLCD_SCREEN_TOP)
            : GSPLCD_PowerOnBacklight(GSPLCD_SCREEN_TOP);
        if (R_FAILED(result)) {
            snprintf(statusMessage, 96, UI_TEXT("Error LCD: 0x%08X",
                                                 "LCD error: 0x%08X"),
                     (unsigned int)result);
            return false;
        }
        topScreenOff = turnTopOff;
    }

    if (turnBottomOff != bottomScreenOff) {
        Result result = turnBottomOff
            ? GSPLCD_PowerOffBacklight(GSPLCD_SCREEN_BOTTOM)
            : GSPLCD_PowerOnBacklight(GSPLCD_SCREEN_BOTTOM);
        if (R_FAILED(result)) {
            snprintf(statusMessage, 96, UI_TEXT("Error LCD: 0x%08X",
                                                 "LCD error: 0x%08X"),
                     (unsigned int)result);
            return false;
        }
        bottomScreenOff = turnBottomOff;
    }

    if (!topScreenOff) {
        topUiNeedsRedraw = true;
        topHudView = 0;
    }
    if (!bottomScreenOff) bottomUiNeedsRedraw = true;
    statusMessage[0] = '\0';
    return true;
}

static bool both_screens_off(void) {
    return topScreenOff && bottomScreenOff;
}

/* En modo mando solo se apaga la pantalla superior.
 * En menus se apagan ambas y un toque vuelve a encenderlas.
 */
static void toggle_screen_power(char statusMessage[96]) {
    if (controllerMode) {
        (void)set_screen_power(!topScreenOff, false, statusMessage);
    } else {
        bool turnOff = !both_screens_off();
        (void)set_screen_power(turnOff, turnOff, statusMessage);
    }
}

/* Salir de modo mando siempre vuelve a encender ambas pantallas. */
static void enter_settings_mode(char statusMessage[96]) {
    controllerMode = false;
    (void)set_screen_power(false, false, statusMessage);
    layoutEditorMode = false;
    layoutEditorDetail = false;
    layoutMacroEditMode = false;
    layoutHiddenListMode = false;
    layoutEditorDragActive = false;
    comboCaptureMode = CAPTURE_NONE;
    resetConfirmPending = false;
    renderedRightStickActive = false;
    renderedRightStickX = 0;
    renderedRightStickY = 0;
}

static void enter_gamepad_mode(char statusMessage[96]) {
    controllerMode = true;
    layoutEditorMode = false;
    layoutEditorDetail = false;
    layoutMacroEditMode = false;
    layoutHiddenListMode = false;
    layoutEditorDragActive = false;
    comboCaptureMode = CAPTURE_NONE;
    resetConfirmPending = false;
    renderedRightStickActive = false;
    renderedRightStickX = 0;
    renderedRightStickY = 0;
    (void)set_screen_power(false, false, statusMessage);
}

static void log_network_event(const char *event, int code, const char *detail) {
    static bool writeErrorReported = false;
    ensure_config_dir();

    struct stat fileInfo;
    bool rotate = stat(NETWORK_LOG_FILE, &fileInfo) == 0 && fileInfo.st_size >= 32768;
    FILE *file = fopen(NETWORK_LOG_FILE, rotate ? "w" : "a");
    if (!file) {
        int savedError = errno ? errno : EIO;
        if (!writeErrorReported) {
            consoleSelect(&topConsole);
            printf("\n%s\n%s\n%s: %d (%s)\n",
                   UI_TEXT("ERROR: no se pudo crear/escribir el registro de red.",
                           "ERROR: could not create/write the network log."),
                   UI_TEXT("Comprueba que la SD este insertada y tenga espacio.",
                           "Check that the SD card is inserted and has free space."),
                   NETWORK_LOG_FILE, savedError, strerror(savedError));
            writeErrorReported = true;
        }
        return;
    }

    bool ok = true;
    if (rotate && fprintf(file, "WAWIctrl network diagnostics log (rotated)\n") < 0) {
        ok = false;
    }
    if (fprintf(file, "%llu ms | %s | code=%d | %s\n",
                (unsigned long long)osGetTime(),
                event ? event : "Network event",
                code,
                detail ? detail : "-") < 0) {
        ok = false;
    }
    if (fflush(file) != 0) ok = false;
    int closeResult = fclose(file);
    if (closeResult != 0) ok = false;

    if (!ok && !writeErrorReported) {
        int savedError = errno ? errno : EIO;
        consoleSelect(&topConsole);
        printf("\n%s\n%s: %d (%s)\n",
               UI_TEXT("ERROR: fallo al escribir el registro de red.",
                       "ERROR: failed to write the network log."),
               NETWORK_LOG_FILE, savedError, strerror(savedError));
        writeErrorReported = true;
    }
}
static bool open_udp_socket(void) {
    int newSocket = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (newSocket < 0) {
        lastSocketRecoveryError = errno;
        return false;
    }

    int socketFlags = fcntl(newSocket, F_GETFL, 0);
    if (socketFlags < 0 || fcntl(newSocket, F_SETFL, socketFlags | O_NONBLOCK) < 0) {
        int savedError = errno;
        close(newSocket);
        lastSocketRecoveryError = savedError;
        errno = savedError;
        return false;
    }

    int previousSocket = udpSocket;
    udpSocket = newSocket;
    if (previousSocket >= 0) close(previousSocket);
    lastSocketRecoveryError = 0;
    return true;
}

static bool recreate_udp_socket(void) {
    if (!open_udp_socket()) return false;
    socketRecoveryCount++;
    return true;
}

static bool is_recoverable_network_error(int errorCode) {
    switch (errorCode) {
#ifdef ENETDOWN
        case ENETDOWN:
#endif
#ifdef ENETUNREACH
        case ENETUNREACH:
#endif
#ifdef EHOSTUNREACH
        case EHOSTUNREACH:
#endif
#ifdef ENETRESET
        case ENETRESET:
#endif
#ifdef ECONNRESET
        case ECONNRESET:
#endif
#ifdef EADDRNOTAVAIL
        case EADDRNOTAVAIL:
#endif
#ifdef ENOTSOCK
        case ENOTSOCK:
#endif
#ifdef EBADF
        case EBADF:
#endif
            return true;
        default:
            return false;
    }
}

/* Consulta periodicamente la IP asignada; no mide ni muestra intensidad Wi-Fi. */
static bool refresh_local_network_info(char localIp[INET_ADDRSTRLEN], bool *addressChanged) {
    struct in_addr localAddress;
    struct in_addr netmask;
    struct in_addr broadcast;
    int result = SOCU_GetIPInfo(&localAddress, &netmask, &broadcast);

    if (addressChanged) *addressChanged = false;
    if (result != 0 || localAddress.s_addr == htonl(INADDR_ANY)) {
        networkInfoAvailable = false;
        localNetworkAddress.s_addr = htonl(INADDR_ANY);
        localNetworkNetmask.s_addr = htonl(INADDR_ANY);
        lastNetworkInfoError = result != 0 ? result : -1;
        return false;
    }

    const char *ipText = inet_ntoa(localAddress);
    if (!ipText) {
        networkInfoAvailable = false;
        localNetworkAddress.s_addr = htonl(INADDR_ANY);
        localNetworkNetmask.s_addr = htonl(INADDR_ANY);
        lastNetworkInfoError = -1;
        return false;
    }

    if (strcmp(localIp, ipText) != 0) {
        snprintf(localIp, INET_ADDRSTRLEN, "%s", ipText);
        if (addressChanged) *addressChanged = true;
    }

    localNetworkAddress = localAddress;
    localNetworkNetmask = netmask;
    networkInfoAvailable = true;
    lastNetworkInfoError = 0;
    return true;
}

static void write_discovery_u64(uint8_t *destination, uint64_t value) {
    for (unsigned int i = 0; i < 8; ++i) {
        destination[i] = (uint8_t)(value >> (56u - i * 8u));
    }
}

static bool discovery_response_matches(const uint8_t *response, ssize_t length,
                                       const uint8_t nonce[8], int targetPort,
                                       const struct sockaddr_in *source) {
    if (length != (ssize_t)DISCOVERY_RESPONSE_SIZE || !response || !nonce || !source) return false;
    if (memcmp(response, "3DCR", 4) != 0 || response[4] != 1u ||
        response[5] < 1u || response[5] > 3u) return false;
    if (memcmp(response + 8, nonce, 8) != 0) return false;
    const unsigned int responsePort = ((unsigned int)response[6] << 8) | response[7];
    if (responsePort != (unsigned int)targetPort || ntohs(source->sin_port) != responsePort) return false;
    if (source->sin_addr.s_addr == htonl(INADDR_ANY) ||
        source->sin_addr.s_addr == htonl(INADDR_BROADCAST)) return false;
    return true;
}

static bool is_ignored_discovery_probe_error(int errorCode) {
    switch (errorCode) {
#ifdef ECONNREFUSED
        case ECONNREFUSED:
#endif
#ifdef ECONNRESET
        case ECONNRESET:
#endif
#ifdef EHOSTUNREACH
        case EHOSTUNREACH:
#endif
#ifdef ENETUNREACH
        case ENETUNREACH:
#endif
#ifdef ETIMEDOUT
        case ETIMEDOUT:
#endif
            return true;
        default:
            return false;
    }
}

static int collect_discovery_responses(int discoverySocket,
                                       const uint8_t nonce[8],
                                       int targetPort) {
    uint8_t response[DISCOVERY_RESPONSE_SIZE];
    for (;;) {
        struct sockaddr_in source;
        socklen_t sourceLength = sizeof(source);
        memset(&source, 0, sizeof(source));
        const ssize_t received = recvfrom(discoverySocket, response, sizeof(response), 0,
                                          (struct sockaddr *)&source, &sourceLength);
        if (received < 0) {
            const int errorCode = errno ? errno : EIO;
            if (errorCode == EAGAIN || errorCode == EWOULDBLOCK) return 0;
            if (errorCode == EINTR || is_ignored_discovery_probe_error(errorCode)) continue;
            return errorCode;
        }
        if (!discovery_response_matches(response, received, nonce, targetPort, &source)) continue;

        const char *sourceIp = inet_ntoa(source.sin_addr);
        if (!sourceIp) continue;
        bool duplicate = false;
        for (unsigned int i = 0; i < discoveredReceiverCount; ++i) {
            if (discoveredReceivers[i].port == targetPort &&
                strcmp(discoveredReceivers[i].ip, sourceIp) == 0) {
                duplicate = true;
                break;
            }
        }
        if (duplicate || discoveredReceiverCount >= RECENT_ENDPOINT_COUNT) continue;

        DiscoveredReceiver *receiver = &discoveredReceivers[discoveredReceiverCount++];
        snprintf(receiver->ip, sizeof(receiver->ip), "%s", sourceIp);
        receiver->port = targetPort;
        memcpy(receiver->name, response + 16, sizeof(receiver->name));
        receiver->name[sizeof(receiver->name) - 1] = '\0';
    }
}

static int send_discovery_probe_pass(int discoverySocket,
                                     const WawiDiscoverySubnet *subnet,
                                     const uint8_t request[DISCOVERY_REQUEST_SIZE],
                                     const uint8_t nonce[8],
                                     int targetPort) {
    struct sockaddr_in probeDestination;
    memset(&probeDestination, 0, sizeof(probeDestination));
    probeDestination.sin_family = AF_INET;
    probeDestination.sin_port = htons((uint16_t)targetPort);

    unsigned int probesSent = 0;
    for (uint32_t index = 0; index < subnet->host_count; ++index) {
        struct in_addr hostAddress;
        if (!wawi_discovery_subnet_get_host(subnet, index, &hostAddress)) continue;
        probeDestination.sin_addr = hostAddress;

        const ssize_t sent = sendto(discoverySocket, request, DISCOVERY_REQUEST_SIZE, 0,
                                    (struct sockaddr *)&probeDestination,
                                    sizeof(probeDestination));
        if (sent != (ssize_t)DISCOVERY_REQUEST_SIZE) {
            const int errorCode = errno ? errno : EIO;
            if (is_ignored_discovery_probe_error(errorCode)) continue;
            return errorCode;
        }

        ++probesSent;
        /* Drain replies while scanning so a subnet with many closed ports cannot
         * fill the receive queue with expected ICMP port-unreachable notifications. */
        if ((probesSent & 7u) == 0u) {
            const int receiveError = collect_discovery_responses(
                discoverySocket, nonce, targetPort);
            if (receiveError != 0) return receiveError;
            svcSleepThread(1u * 1000u * 1000u);
        }
    }

    return collect_discovery_responses(discoverySocket, nonce, targetPort);
}

static int send_discovery_broadcast_probe(int discoverySocket,
                                             const WawiDiscoverySubnet *subnet,
                                             const uint8_t request[DISCOVERY_REQUEST_SIZE],
                                             const uint8_t nonce[8],
                                             int targetPort) {
    int allowBroadcast = 1;
    if (setsockopt(discoverySocket, SOL_SOCKET, SO_BROADCAST,
                   &allowBroadcast, sizeof(allowBroadcast)) < 0) {
        return errno ? errno : EIO;
    }

    const uint32_t broadcastHost =
        subnet->network_address_host | subnet->host_mask_host;
    struct sockaddr_in broadcastDestination;
    memset(&broadcastDestination, 0, sizeof(broadcastDestination));
    broadcastDestination.sin_family = AF_INET;
    broadcastDestination.sin_port = htons((uint16_t)targetPort);
    broadcastDestination.sin_addr.s_addr = htonl(broadcastHost);

    for (unsigned int attempt = 0; attempt < 2u; ++attempt) {
        const ssize_t sent = sendto(
            discoverySocket, request, DISCOVERY_REQUEST_SIZE, 0,
            (struct sockaddr *)&broadcastDestination,
            sizeof(broadcastDestination)
        );
        if (sent != (ssize_t)DISCOVERY_REQUEST_SIZE) {
            const int errorCode = errno ? errno : EIO;
            if (!is_ignored_discovery_probe_error(errorCode)) return errorCode;
        }

        const u64 startedAt = osGetTime();
        while (osGetTime() - startedAt < 300u) {
            const int receiveError = collect_discovery_responses(
                discoverySocket, nonce, targetPort
            );
            if (receiveError != 0) return receiveError;
            svcSleepThread(10u * 1000u * 1000u);
        }
    }
    return 0;
}

static bool select_discovered_receiver(unsigned int index,
                                       char targetIp[INET_ADDRSTRLEN],
                                       struct in_addr *targetAddress,
                                       int *targetPort,
                                       struct sockaddr_in *destination,
                                       char statusMessage[96]) {
    if (index >= discoveredReceiverCount || index >= RECENT_ENDPOINT_COUNT) return false;
    struct in_addr parsed;
    char normalized[INET_ADDRSTRLEN];
    if (!parse_ipv4(discoveredReceivers[index].ip, normalized, &parsed)) return false;

    snprintf(targetIp, INET_ADDRSTRLEN, "%s", normalized);
    *targetAddress = parsed;
    *targetPort = discoveredReceivers[index].port;
    destination->sin_addr = parsed;
    destination->sin_port = htons((uint16_t)*targetPort);
    receiverConnected = false;
    lastReceiverAckMs = 0;
    forceNetworkSend = true;

    const bool ipSaved = save_ip(targetIp);
    const bool portSaved = save_port(*targetPort);
    if (ipSaved && portSaved) {
        snprintf(statusMessage, 96, UI_TEXT("Receptor encontrado: %s:%d. Conectando...",
                                             "Receiver found: %s:%d. Connecting..."),
                 targetIp, *targetPort);
    } else {
        snprintf(statusMessage, 96, UI_TEXT("Receptor aplicado; no se pudo guardar en SD.",
                                             "Receiver selected; could not save to SD."));
    }
    return true;
}

static unsigned int discover_receivers(char targetIp[INET_ADDRSTRLEN],
                                       struct in_addr *targetAddress,
                                       int *targetPort,
                                       struct sockaddr_in *destination,
                                       char statusMessage[96]) {
    discoveredReceiverCount = 0;
    receiverDiscoveryMenuMode = false;

    /* Refresh DHCP data at the moment of the scan. A menu opened immediately
     * after Wi-Fi association must not rely on a stale/unavailable netmask. */
    char refreshedLocalIp[INET_ADDRSTRLEN] = "";
    (void)refresh_local_network_info(refreshedLocalIp, NULL);

    WawiDiscoverySubnet subnet;
    if (!networkInfoAvailable ||
        !wawi_discovery_subnet_init(&subnet, localNetworkAddress,
                                    localNetworkNetmask,
                                    WAWICTRL_DISCOVERY_MAX_HOSTS)) {
        snprintf(statusMessage, 96, UI_TEXT(
            "No se puede explorar esta subred (maximo 1022 direcciones). Usa la IP manual.",
            "This subnet cannot be scanned automatically (maximum 1022 addresses). Enter the IP manually."));
        log_network_event("Subred no compatible con busqueda automatica", 0,
                          "missing network info, invalid netmask, or more than 1022 usable hosts");
        return 0;
    }

    int discoverySocket = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (discoverySocket < 0) {
        const int savedError = errno ? errno : EIO;
        snprintf(statusMessage, 96, UI_TEXT("No se pudo abrir el socket de busqueda.",
                                             "Could not open the discovery socket."));
        log_network_event("Fallo al abrir socket de descubrimiento", savedError, strerror(savedError));
        return 0;
    }

    /* 3DS SOC sockets can miss replies when they rely on an automatically
     * assigned ephemeral source port. Bind a dedicated fixed local port first. */
    struct sockaddr_in localDiscoveryAddress;
    memset(&localDiscoveryAddress, 0, sizeof(localDiscoveryAddress));
    localDiscoveryAddress.sin_family = AF_INET;
    localDiscoveryAddress.sin_addr = localNetworkAddress;
    bool discoveryBound = false;
    int localDiscoveryPort = (int)DISCOVERY_LOCAL_PORT_BASE;
    int bindError = EADDRINUSE;
    for (unsigned int attempt = 0; attempt < DISCOVERY_LOCAL_PORT_ATTEMPTS; ++attempt) {
        localDiscoveryAddress.sin_port = htons((uint16_t)localDiscoveryPort);
        if (bind(discoverySocket, (struct sockaddr *)&localDiscoveryAddress,
                 sizeof(localDiscoveryAddress)) == 0) {
            discoveryBound = true;
            break;
        }
        bindError = errno ? errno : EIO;
        if (bindError != EADDRINUSE) break;
        ++localDiscoveryPort;
    }
    if (!discoveryBound) {
        close(discoverySocket);
        snprintf(statusMessage, 96, UI_TEXT("No se pudo reservar el puerto local de busqueda UDP.",
                                             "Could not reserve the local UDP discovery port."));
        log_network_event("Fallo al enlazar socket de descubrimiento", bindError, strerror(bindError));
        return 0;
    }

    const int socketFlags = fcntl(discoverySocket, F_GETFL, 0);
    if (socketFlags < 0 ||
        fcntl(discoverySocket, F_SETFL, socketFlags | O_NONBLOCK) < 0) {
        const int savedError = errno ? errno : EIO;
        close(discoverySocket);
        snprintf(statusMessage, 96, UI_TEXT("No se pudo preparar la busqueda UDP.",
                                             "Could not prepare UDP discovery."));
        log_network_event("Fallo al configurar socket de descubrimiento", savedError, strerror(savedError));
        return 0;
    }

    uint8_t request[DISCOVERY_REQUEST_SIZE] = { '3', 'D', 'C', 'D', 1, 0 };
    uint8_t nonce[8];
    const uint64_t nonceValue = (((uint64_t)osGetTime()) << 32) ^ (uint64_t)svcGetSystemTick();
    write_discovery_u64(nonce, nonceValue);
    memcpy(request + 6, nonce, sizeof(nonce));

    int discoveryError = 0;
    log_network_event("Inicio de busqueda de receptores", 0,
                      "unicast UDP scan of local IPv4 subnet");
    discoveryError = send_discovery_probe_pass(
        discoverySocket, &subnet, request, nonce, *targetPort);

    if (discoveryError == 0) {
        const u64 listenStartedAt = osGetTime();
        const u64 retryAt = listenStartedAt + DISCOVERY_RETRY_MS;
        bool retrySent = false;

        while (osGetTime() - listenStartedAt < DISCOVERY_WINDOW_MS) {
            discoveryError = collect_discovery_responses(
                discoverySocket, nonce, *targetPort);
            if (discoveryError != 0) break;

            const u64 now = osGetTime();
            if (!retrySent && now >= retryAt) {
                discoveryError = send_discovery_probe_pass(
                    discoverySocket, &subnet, request, nonce, *targetPort);
                retrySent = true;
                if (discoveryError != 0) break;
            }
            svcSleepThread(10u * 1000u * 1000u);
        }
    }

    if (discoveryError == 0 && discoveredReceiverCount == 0) {
        log_network_event("Busqueda unicast sin resultados; probando broadcast local",
                          0, "directed subnet broadcast fallback");
        const int broadcastError = send_discovery_broadcast_probe(
            discoverySocket, &subnet, request, nonce, *targetPort
        );
        /* Some APs suppress directed broadcasts. It is only a fallback: retain
         * the useful "no receivers" result instead of turning that into a hard error. */
        if (broadcastError != 0) {
            log_network_event("Broadcast de descubrimiento no disponible",
                              broadcastError, strerror(broadcastError));
        }
    }

    close(discoverySocket);
    if (discoveryError) {
        log_network_event("Error durante la busqueda de receptores",
                          discoveryError, strerror(discoveryError));
        snprintf(statusMessage, 96, UI_TEXT("Fallo la busqueda UDP: %d",
                                             "UDP discovery failed: %d"), discoveryError);
        return 0;
    }

    if (discoveredReceiverCount == 0) {
        log_network_event("Busqueda de receptores sin resultados", 0,
                          "no valid discovery replies; check subnet, port and client isolation");
        snprintf(statusMessage, 96, UI_TEXT("No se encontraron receptores. Verifica red y puerto.",
                                             "No receivers found. Check the network and port."));
    } else if (discoveredReceiverCount == 1) {
        (void)select_discovered_receiver(0, targetIp, targetAddress, targetPort,
                                         destination, statusMessage);
    } else {
        receiverDiscoveryMenuMode = true;
        snprintf(statusMessage, 96, UI_TEXT("Se encontraron %u receptores. Selecciona uno.",
                                             "%u receivers found. Select one."),
                 discoveredReceiverCount);
    }
    return discoveredReceiverCount;
}

static bool initialize_network(struct sockaddr_in *destination,
                               char localIp[INET_ADDRSTRLEN],
                               const struct in_addr *targetAddress,
                               int targetPort) {
    socBuffer = (u32 *)memalign(SOC_ALIGN, SOC_BUFFER_SIZE);
    if (!socBuffer) {
        int memoryError = errno ? errno : ENOMEM;
        log_network_event("Fallo al reservar memoria para la red", memoryError, "memalign SOC buffer");
        printf(UI_TEXT("ERROR: no se pudo reservar\nmemoria para la red.\n", "ERROR: could not allocate\nnetwork memory.\n"));
        return false;
    }

    int result = socInit(socBuffer, SOC_BUFFER_SIZE);
    if (result != 0) {
        log_network_event("Fallo al iniciar SOC", result, "socInit");
        printf(UI_TEXT("ERROR al iniciar SOC: 0x%08X\n", "SOC init error: 0x%08X\n"), (unsigned int)result);
        return false;
    }
    socReady = true;

    bool addressChanged = false;
    if (!refresh_local_network_info(localIp, &addressChanged)) {
        snprintf(localIp, INET_ADDRSTRLEN, UI_TEXT("no disponible", "unavailable"));
        log_network_event("No se obtuvo IP local al iniciar", lastNetworkInfoError, "SOCU_GetIPInfo");
    } else {
        log_network_event("Red local inicializada", 0, "SOCU_GetIPInfo OK");
    }
    lastNetworkInfoPollMs = osGetTime();

    if (!open_udp_socket()) {
        int socketError = lastSocketRecoveryError;
        printf(UI_TEXT("ERROR al crear/configurar socket: %d\n%s\n",
                       "Socket creation/configuration error: %d\n%s\n"),
               socketError, strerror(socketError));
        log_network_event("Fallo al crear socket UDP", socketError, strerror(socketError));
        return false;
    }

    log_network_event("Socket UDP inicializado", 0, "socket ready");
    memset(destination, 0, sizeof(*destination));
    destination->sin_family = AF_INET;
    destination->sin_port = htons((uint16_t)targetPort);
    destination->sin_addr = *targetAddress;
    return true;
}

static void change_target_ip(char targetIp[INET_ADDRSTRLEN],
                             struct in_addr *targetAddress,
                             struct sockaddr_in *destination,
                             char statusMessage[96]) {
    SwkbdState keyboard;
    char input[INET_ADDRSTRLEN];
    char normalized[INET_ADDRSTRLEN];
    struct in_addr parsed;

    snprintf(input, sizeof(input), "%s", targetIp);
    swkbdInit(&keyboard, SWKBD_TYPE_NUMPAD, 2, 15);
    swkbdSetNumpadKeys(&keyboard, L'.', 0);
    swkbdSetFeatures(&keyboard, SWKBD_DARKEN_TOP_SCREEN | SWKBD_FIXED_WIDTH);
    swkbdSetValidation(&keyboard, SWKBD_NOTEMPTY, 0, 0);
    swkbdSetHintText(&keyboard, UI_TEXT("IP del receptor (ej. 192.168.1.10)", "Receiver IP (e.g. 192.168.1.10)"));
    swkbdSetInitialText(&keyboard, input);

    SwkbdButton button = swkbdInputText(&keyboard, input, sizeof(input));
    invalidate_ui_cache();
    if (button != SWKBD_BUTTON_RIGHT) {
        snprintf(statusMessage, 96, UI_TEXT("Cambio de IP cancelado; se mantiene %s.", "IP change cancelled; keeping %s."), targetIp);
        return;
    }

    if (!parse_ipv4(input, normalized, &parsed)) {
        snprintf(statusMessage, 96, UI_TEXT("IP no valida. Se mantiene %s.", "Invalid IP. Keeping %s."), targetIp);
        return;
    }

    snprintf(targetIp, INET_ADDRSTRLEN, "%s", normalized);
    *targetAddress = parsed;
    destination->sin_addr = parsed;
    receiverConnected = false;
    lastReceiverAckMs = 0;
    forceNetworkSend = true;

    if (save_ip(targetIp))
        snprintf(statusMessage, 96, UI_TEXT("IP actualizada y guardada: %s", "IP updated and saved: %s"), targetIp);
    else
        snprintf(statusMessage, 96, UI_TEXT("IP aplicada, pero no se pudo guardar en SD: %s", "IP applied but could not be saved to SD: %s"), targetIp);
}

static bool select_recent_endpoint(unsigned int index,
                                   char targetIp[INET_ADDRSTRLEN],
                                   struct in_addr *targetAddress,
                                   int *targetPort,
                                   struct sockaddr_in *destination,
                                   char statusMessage[96]) {
    if (index >= recentEndpointCount || index >= RECENT_ENDPOINT_COUNT) return false;

    char normalized[INET_ADDRSTRLEN];
    struct in_addr parsed;
    RecentEndpoint selected = recentEndpoints[index];
    if (!parse_ipv4(selected.ip, normalized, &parsed) ||
        selected.port < 1024 || selected.port > 65535) {
        snprintf(statusMessage, 96, "%s", UI_TEXT("Entrada de historial invalida.", "Invalid history entry."));
        return false;
    }

    snprintf(targetIp, INET_ADDRSTRLEN, "%s", normalized);
    *targetAddress = parsed;
    *targetPort = selected.port;
    destination->sin_addr = parsed;
    destination->sin_port = htons((uint16_t)selected.port);
    receiverConnected = false;
    lastReceiverAckMs = 0;
    forceNetworkSend = true;

    bool ipSaved = save_ip(targetIp);
    bool portSaved = save_port(*targetPort);
    if (ipSaved && portSaved) {
        snprintf(statusMessage, 96, UI_TEXT("Conectando con %s:%d...", "Connecting to %s:%d..."),
                 targetIp, *targetPort);
    } else {
        snprintf(statusMessage, 96, UI_TEXT("Destino aplicado; no se pudo guardar en SD.", "Endpoint applied; could not save to SD."));
    }
    return true;
}

static u16 ui_rgb565(UiColor color) {
    return (u16)(((color.r >> 3) << 11) | ((color.g >> 2) << 5) | (color.b >> 3));
}

static void ui_fill_rect(PrintConsole *console, int x, int y, int width, int height, UiColor color) {
    if (!console || !console->frameBuffer || width <= 0 || height <= 0) return;
    int screenWidth = console == &topConsole ? 400 : 320;
    if (x < 0) { width += x; x = 0; }
    if (y < 0) { height += y; y = 0; }
    if (x + width > screenWidth) width = screenWidth - x;
    if (y + height > 240) height = 240 - y;
    if (width <= 0 || height <= 0) return;

    const u16 pixel = ui_rgb565(color);
    u16 *framebuffer = console->frameBuffer;
    for (int px = x; px < x + width; ++px) {
        u16 *column = &framebuffer[px * 240 + (239 - y)];
        for (int py = 0; py < height; ++py) column[-py] = pixel;
    }
}

static void ui_fill_circle_solid(PrintConsole *console, int centerX, int centerY,
                                  int radius, UiColor color) {
    if (!console || !console->frameBuffer || radius < 1) return;
    const int radius2 = radius * radius;
    const int screenWidth = console == &topConsole ? 400 : 320;
    u16 *framebuffer = console->frameBuffer;
    const u16 pixel = ui_rgb565(color);
    for (int dy = -radius; dy <= radius; ++dy) {
        int span = 0;
        while ((span + 1) * (span + 1) + dy * dy <= radius2) ++span;
        const int y = centerY + dy;
        if (y < 0 || y >= 240) continue;
        int left = centerX - span;
        int right = centerX + span;
        if (left < 0) left = 0;
        if (right >= screenWidth) right = screenWidth - 1;
        for (int x = left; x <= right; ++x)
            framebuffer[x * 240 + (239 - y)] = pixel;
    }
}

static void ui_fill_round_rect(PrintConsole *console, int x, int y, int width,
                               int height, int radius, UiColor color) {
    if (!console || !console->frameBuffer || width <= 0 || height <= 0) return;
    if (radius < 1) {
        ui_fill_rect(console, x, y, width, height, color);
        return;
    }
    if (radius > height / 2) radius = height / 2;
    if (radius > width / 2) radius = width / 2;
    if (radius < 1) {
        ui_fill_rect(console, x, y, width, height, color);
        return;
    }
    ui_fill_rect(console, x + radius, y, width - radius * 2, height, color);
    ui_fill_rect(console, x, y + radius, width, height - radius * 2, color);
    ui_fill_circle_solid(console, x + radius, y + radius, radius, color);
    ui_fill_circle_solid(console, x + width - radius - 1, y + radius, radius, color);
    ui_fill_circle_solid(console, x + radius, y + height - radius - 1, radius, color);
    ui_fill_circle_solid(console, x + width - radius - 1, y + height - radius - 1, radius, color);
}

/* Compact 5x7 alphabet: a crisp, deliberately restrained HUD font. */
static void ui_font_glyph(char character, uint8_t rows[7]) {
    static const uint8_t glyphs[36][7] = {
        {14,17,17,31,17,17,17}, {30,17,17,30,17,17,30},
        {15,16,16,16,16,16,15}, {30,17,17,17,17,17,30},
        {31,16,16,30,16,16,31}, {31,16,16,30,16,16,16},
        {15,16,16,23,17,17,15}, {17,17,17,31,17,17,17},
        {14,4,4,4,4,4,14}, {7,2,2,2,18,18,12},
        {17,18,20,24,20,18,17}, {16,16,16,16,16,16,31},
        {17,27,21,21,17,17,17}, {17,25,21,19,17,17,17},
        {14,17,17,17,17,17,14}, {30,17,17,30,16,16,16},
        {14,17,17,17,21,18,13}, {30,17,17,30,20,18,17},
        {15,16,16,14,1,1,30}, {31,4,4,4,4,4,4},
        {17,17,17,17,17,17,14}, {17,17,17,17,17,10,4},
        {17,17,17,21,21,21,10}, {17,17,10,4,10,17,17},
        {17,17,10,4,4,4,4}, {31,1,2,4,8,16,31},
        {14,17,19,21,25,17,14}, {4,12,4,4,4,4,14},
        {14,17,1,2,4,8,31}, {30,1,1,14,1,1,30},
        {2,6,10,18,31,2,2}, {31,16,16,30,1,1,30},
        {14,16,16,30,17,17,14}, {31,1,2,4,8,8,8},
        {14,17,17,14,17,17,14}, {14,17,17,15,1,1,14}
    };
    if (character >= 'a' && character <= 'z') character = (char)(character - 'a' + 'A');
    memset(rows, 0, 7);
    if (character >= 'A' && character <= 'Z') {
        memcpy(rows, glyphs[character - 'A'], 7);
        return;
    }
    if (character >= '0' && character <= '9') {
        memcpy(rows, glyphs[26 + character - '0'], 7);
        return;
    }
    switch (character) {
        case ':': rows[1]=4; rows[2]=4; rows[4]=4; rows[5]=4; break;
        case '.': rows[6]=4; break;
        case ',': rows[5]=4; rows[6]=8; break;
        case '-': rows[3]=14; break;
        case '_': rows[6]=31; break;
        case '/': rows[0]=1; rows[1]=2; rows[2]=2; rows[3]=4; rows[4]=8; rows[5]=8; rows[6]=16; break;
        case '+': rows[2]=4; rows[3]=14; rows[4]=4; break;
        case '%': rows[0]=17; rows[1]=2; rows[2]=4; rows[3]=8; rows[4]=17; break;
        case '?': rows[0]=14; rows[1]=17; rows[2]=1; rows[3]=2; rows[4]=4; rows[6]=4; break;
        case '!': rows[0]=4; rows[1]=4; rows[2]=4; rows[3]=4; rows[5]=4; rows[6]=4; break;
        case '[': rows[0]=14; rows[1]=8; rows[2]=8; rows[3]=8; rows[4]=8; rows[5]=8; rows[6]=14; break;
        case ']': rows[0]=14; rows[1]=2; rows[2]=2; rows[3]=2; rows[4]=2; rows[5]=2; rows[6]=14; break;
        case '(': rows[0]=2; rows[1]=4; rows[2]=8; rows[3]=8; rows[4]=8; rows[5]=4; rows[6]=2; break;
        case ')': rows[0]=8; rows[1]=4; rows[2]=2; rows[3]=2; rows[4]=2; rows[5]=4; rows[6]=8; break;
        case '=': rows[2]=14; rows[4]=14; break;
        case ' ': default: break;
    }
}

static int ui_draw_text_scaled(PrintConsole *console, int x, int y, int maxWidth,
                               const char *text, UiColor foreground, unsigned int scale) {
    if (!console || !console->frameBuffer || !text || maxWidth <= 0) return 0;
    if (scale < 1u) scale = 1u;
    if (scale > 3u) scale = 3u;
    const int screenWidth = console == &topConsole ? 400 : 320;
    const int advance = 6 * (int)scale;
    const u16 pixel = ui_rgb565(foreground);
    int drawn = 0;
    for (const char *cursor = text; *cursor && (drawn + 1) * advance <= maxWidth; ++cursor) {
        uint8_t glyph[7];
        ui_font_glyph(*cursor, glyph);
        for (int row = 0; row < 7; ++row) {
            for (int sy = 0; sy < (int)scale; ++sy) {
                const int py = y + row * (int)scale + sy;
                if (py < 0 || py >= 240) continue;
                for (int column = 0; column < 5; ++column) {
                    if ((glyph[row] & (1u << (4 - column))) == 0u) continue;
                    for (int sx = 0; sx < (int)scale; ++sx) {
                        const int px = x + drawn * advance + column * (int)scale + sx;
                        if (px >= 0 && px < screenWidth)
                            console->frameBuffer[px * 240 + (239 - py)] = pixel;
                    }
                }
            }
        }
        ++drawn;
    }
    return drawn * advance;
}

static int ui_draw_text(PrintConsole *console, int x, int y, int maxWidth,
                        const char *text, UiColor foreground) {
    return ui_draw_text_scaled(console, x, y, maxWidth, text, foreground, 1u);
}

static void ui_draw_text_wrapped(PrintConsole *console, int x, int y, int maxWidth,
                                 const char *text, UiColor foreground,
                                 unsigned int scale, unsigned int lineHeight,
                                 unsigned int maxLines) {
    if (!console || !text || !text[0] || maxWidth <= 0 || scale == 0u) return;
    const size_t maxChars = (size_t)(maxWidth / (6u * scale));
    if (maxChars == 0u) return;
    unsigned int line = 0;
    while (*text && line < maxLines) {
        size_t remaining = strlen(text);
        size_t take = remaining < maxChars ? remaining : maxChars;
        if (remaining > maxChars) {
            size_t split = take;
            while (split > 0u && text[split] != ' ') --split;
            if (split > 0u) take = split;
        }
        ui_draw_text_scaled(console, x, y + (int)(line * lineHeight),
                            maxWidth, text, foreground, scale);
        text += take;
        while (*text == ' ') ++text;
        ++line;
    }
}

static void ui_draw_logo(PrintConsole *console, int x, int y, int size) {
    if (!console || !console->frameBuffer || size <= 0) return;
    const int screenWidth = console == &topConsole ? 400 : 320;
    for (int dy = 0; dy < size; ++dy) {
        const int py = y + dy;
        if (py < 0 || py >= 240) continue;
        const int sourceY = (dy * WAWI_UI_LOGO_HEIGHT) / size;
        for (int dx = 0; dx < size; ++dx) {
            const int px = x + dx;
            if (px < 0 || px >= screenWidth) continue;
            const int sourceX = (dx * WAWI_UI_LOGO_WIDTH) / size;
            const unsigned int pixelIndex = (unsigned int)(sourceY * WAWI_UI_LOGO_WIDTH + sourceX);
            const uint8_t packed = WAWI_UI_LOGO_PIXELS[pixelIndex / 2u];
            const unsigned int paletteIndex =
                (pixelIndex & 1u) ? (packed & 0x0Fu) : (packed >> 4);
            if (paletteIndex == 0u) continue;
            console->frameBuffer[px * 240 + (239 - py)] =
                WAWI_UI_LOGO_PALETTE[paletteIndex];
        }
    }
}

static void ui_draw_panel(PrintConsole *console, int x, int y, int width, int height,
                          UiColor fill, UiColor border) {
    if (!newHudEnabled) {
        ui_fill_rect(console, x, y, width, height, border);
        ui_fill_rect(console, x + 1, y + 1, width - 2, height - 2, fill);
        return;
    }
    ui_fill_round_rect(console, x + 1, y + 2, width, height, 7, UI_BACKGROUND);
    ui_fill_round_rect(console, x, y, width, height, 7, border);
    ui_fill_round_rect(console, x + 1, y + 1, width - 2, height - 2, 6, fill);
}

static void ui_draw_circle(PrintConsole *console, int centerX, int centerY, int radius,
                           UiColor fill, UiColor rim) {
    if (!console || !console->frameBuffer || radius < 2) return;
    const int outer2 = radius * radius;
    const int innerRadius = radius > 4 ? radius - 3 : radius - 1;
    const int inner2 = innerRadius * innerRadius;
    const u16 fillPixel = ui_rgb565(fill);
    const u16 rimPixel = ui_rgb565(rim);
    int screenWidth = console == &topConsole ? 400 : 320;
    u16 *framebuffer = console->frameBuffer;
    for (int dx = -radius; dx <= radius; ++dx) {
        int px = centerX + dx;
        if (px < 0 || px >= screenWidth) continue;
        for (int dy = -radius; dy <= radius; ++dy) {
            int py = centerY + dy;
            if (py < 0 || py >= 240) continue;
            int distance2 = dx * dx + dy * dy;
            if (distance2 > outer2) continue;
            framebuffer[px * 240 + (239 - py)] = distance2 >= inner2 ? rimPixel : fillPixel;
        }
    }
}

static uint64_t ui_style_key(UiColor fg, UiColor bg) {
    return ((uint64_t)fg.r << 40) | ((uint64_t)fg.g << 32) |
           ((uint64_t)fg.b << 24) | ((uint64_t)bg.r << 16) |
           ((uint64_t)bg.g << 8) | (uint64_t)bg.b;
}

static void ui_set_text_style(UiColor foreground, UiColor background) {
    uiLineFg = foreground;
    uiLineBg = background;
}

static void ui_print_label(PrintConsole *console, int x, int y, int width,
                           const char *label, UiColor foreground, UiColor background) {
    if (!console || !label || width < 6) return;
    if (newHudEnabled) {
        (void)background;
        (void)ui_draw_text(console, x, y, width, label, foreground);
        return;
    }
    size_t length = strlen(label);
    int maxCells = width / 8;
    if (length > (size_t)maxCells) length = (size_t)maxCells;
    int col = x / 8 + 1;
    int row = y / 8 + 1;
    consoleSelect(console);
    printf("\x1b[%d;%dH\x1b[38;2;%u;%u;%u;48;2;%u;%u;%um%.*s\x1b[0m",
           row, col,
           (unsigned int)foreground.r, (unsigned int)foreground.g, (unsigned int)foreground.b,
           (unsigned int)background.r, (unsigned int)background.g, (unsigned int)background.b,
           (int)length, label);
}

static void ui_draw_button(PrintConsole *console, int x, int y, int width, int height,
                           const char *label, UiColor fill, bool selected) {
    ui_draw_panel(console, x, y, width, height, fill,
                  selected ? UI_ACCENT : UI_BORDER);
    char visible[UI_CACHE_WIDTH];
    const int charWidth = newHudEnabled ? 6 : 8;
    const int maxCells = width > 8 ? (width - 8) / charWidth : 0;
    snprintf(visible, sizeof(visible), "%.*s", maxCells, label ? label : "");
    const int textWidth = (int)strlen(visible) * charWidth;
    const int textHeight = newHudEnabled ? 7 : 8;
    const int textX = x + (width - textWidth) / 2;
    const int textY = y + (height - textHeight) / 2;
    ui_print_label(console, textX, textY, textWidth,
                   visible, UI_TEXT_COLOR, fill);
}

static void ui_draw_top_base(void) {
    ui_fill_rect(&topConsole, 0, 0, 400, 240, UI_BACKGROUND);
    ui_draw_panel(&topConsole, 8, 2, 384, 14, UI_PANEL_ALT, UI_BORDER);
    ui_draw_panel(&topConsole, 8, 16, 384, 40, UI_PANEL, UI_BORDER);
    ui_draw_panel(&topConsole, 8, 56, 384, 40, UI_PANEL_ALT, UI_BORDER);
    ui_draw_panel(&topConsole, 8, 104, 384, 64, UI_PANEL, UI_BORDER);
}

static void ui_draw_bottom_base(void) {
    /* Sin cabecera fija: deja libre toda la pantalla tactil para controles. */
    ui_fill_rect(&bottomConsole, 0, 0, 320, 240, UI_BACKGROUND);
}

static void print_ui_line(int width, const char *format, ...) {
    if (drawingUiRow > UI_CACHE_ROWS) return;

    char line[UI_CACHE_WIDTH];
    char rendered[UI_CACHE_WIDTH];
    va_list args;
    va_start(args, format);
    vsnprintf(line, sizeof(line), format, args);
    va_end(args);

    if (width < 0) width = 0;
    if (width >= UI_CACHE_WIDTH) width = UI_CACHE_WIDTH - 1;
    if (!drawingBottomUi && width > 48) width = 48;
    snprintf(rendered, sizeof(rendered), "%-*.*s", width, width, line);

    char (*cache)[UI_CACHE_WIDTH] = drawingBottomUi ? bottomUiCache : topUiCache;
    uint64_t *styleCache = drawingBottomUi ? bottomUiCacheStyle : topUiCacheStyle;
    unsigned int rowIndex = drawingUiRow - 1;
    uint64_t style = ui_style_key(uiLineFg, uiLineBg);
    if (strcmp(cache[rowIndex], rendered) != 0 || styleCache[rowIndex] != style) {
        unsigned int startColumn = drawingBottomUi ? 1 : 2;
        if (newHudEnabled) {
            PrintConsole *console = drawingBottomUi ? &bottomConsole : &topConsole;
            const int x = 8;
            const int y = ((int)drawingUiRow - 1) * 8;
            const int pixelWidth = drawingBottomUi
                ? (width > 2 ? (width - 2) * 8 : width * 8)
                : width * 8;
            (void)ui_draw_text(console, x, y, pixelWidth, line, uiLineFg);
        } else {
            printf("\x1b[%u;%uH\x1b[38;2;%u;%u;%u;48;2;%u;%u;%um%s\x1b[0m",
                   drawingUiRow, startColumn,
                   (unsigned int)uiLineFg.r, (unsigned int)uiLineFg.g, (unsigned int)uiLineFg.b,
                   (unsigned int)uiLineBg.r, (unsigned int)uiLineBg.g, (unsigned int)uiLineBg.b,
                   rendered);
        }
        snprintf(cache[rowIndex], UI_CACHE_WIDTH, "%s", rendered);
        styleCache[rowIndex] = style;
    }
    drawingUiRow++;
}
static void print_ui_wrapped(int width, const char *text) {
    if (!text || !text[0]) {
        print_ui_line(width, "");
        return;
    }

    while (*text && drawingUiRow <= UI_CACHE_ROWS) {
        size_t remaining = strlen(text);
        size_t take = remaining < (size_t)width ? remaining : (size_t)width;
        if (remaining > (size_t)width) {
            size_t split = take;
            while (split > 0 && text[split] != ' ') split--;
            if (split > 0) take = split;
        }
        print_ui_line(width, "%.*s", (int)take, text);
        text += take;
        while (*text == ' ') text++;
    }
}

static int lastBatteryDrawnPercent = -2;

static void draw_battery_indicator(bool forceRedraw) {
    if (!forceRedraw && lastBatteryDrawnPercent == batteryPercent) return;

    /* Mantiene cuatro caracteres para que 9%, 99% y 100% no desplacen el icono. */
    char percentText[5] = " --%";
    unsigned int segmentCount = 0;
    const bool validPercent = batteryPercent >= 0 && batteryPercent <= 100;

    if (validPercent) {
        const unsigned int percent = (unsigned int)batteryPercent;
        /* 1-25: 1 barra; 26-50: 2; 51-75: 3; 76-100: 4. */
        segmentCount = (percent + 24u) / 25u;
        if (percent == 100u) {
            memcpy(percentText, "100%", sizeof(percentText));
        } else if (percent >= 10u) {
            percentText[1] = (char)('0' + (percent / 10u));
            percentText[2] = (char)('0' + (percent % 10u));
        } else {
            percentText[1] = ' ';
            percentText[2] = (char)('0' + percent);
        }
    }

    /* Indicador abajo a la derecha, bajo el panel de estado.
     * El porcentaje reserva cuatro celdas (incluido 100%) antes del icono.
     */
    const int x = 365;
    const int y = 223;
    const int bodyWidth = 22;
    const UiColor outline = UI_TEXT_COLOR;
    const UiColor chargeColor =
        validPercent && batteryPercent <= 25 ? UI_WARNING : UI_GOOD;

    /* Fondo uniforme fuera de los paneles; espacio fijo para 100%. */
    ui_fill_rect(&topConsole, 327, 223, 65, 14, UI_BACKGROUND);
    ui_print_label(&topConsole, 329, 225, 32, percentText, UI_TEXT_COLOR, UI_BACKGROUND);

    /* El icono de 10 px queda centrado con la celda de texto de 8 px. */
    ui_fill_rect(&topConsole, x, y, bodyWidth, 1, outline);
    ui_fill_rect(&topConsole, x, y + 9, bodyWidth, 1, outline);
    ui_fill_rect(&topConsole, x, y, 1, 10, outline);
    ui_fill_rect(&topConsole, x + bodyWidth - 1, y, 1, 10, outline);
    ui_fill_rect(&topConsole, x + bodyWidth, y + 3, 3, 4, outline);

    /* Cada segmento representa un cuarto de carga. */
    for (unsigned int i = 0; i < segmentCount; ++i) {
        ui_fill_rect(&topConsole, x + 3 + (int)i * 4, y + 3, 2, 4, chargeColor);
    }
    lastBatteryDrawnPercent = batteryPercent;
}

static void draw_status_hud(const char *targetIp, int targetPort,
                             uint32_t buttons, int16_t circleX, int16_t circleY,
                             bool touchActive, uint16_t touchX, uint16_t touchY,
                             int lastError, const char *connectionStatus,
                             const char *statusMessage) {
    static bool connectionCacheValid = false;
    static bool buttonCacheValid = false;
    static bool circleCacheValid = false;
    static bool sensorCacheValid = false;
    static bool diagnosticCacheValid = false;
    static bool batteryCacheValid = false;
    static char cachedConnection[96] = "";
    static char cachedEndpoint[64] = "";
    static uint32_t cachedButtons = 0;
    static char cachedCircle[64] = "";
    static char cachedAccel[64] = "";
    static char cachedGyro[64] = "";
    static char cachedRates[64] = "";
    static char cachedError[128] = "";
    static char cachedRecovery[128] = "";
    static char cachedFooter[128] = "";
    static int cachedBattery = -2;

    if (topHudView != 1 || topUiNeedsRedraw) {
        /* One full clear per view entry, never during routine status refresh. */
        ui_fill_rect(&topConsole, 0, 0, 400, 240, UI_BACKGROUND);
        ui_draw_panel(&topConsole, 8, 7, 384, 28, UI_PANEL, UI_BORDER);
        ui_draw_logo(&topConsole, 14, 9, 24);
        ui_draw_text_scaled(&topConsole, 47, 14, 118, "WAWIctrl",
                            UI_TEXT_COLOR, 2u);

        ui_draw_panel(&topConsole, 8, 40, 384, 44, UI_PANEL, UI_BORDER);
        ui_print_label(&topConsole, 18, 45, 100,
                       UI_TEXT("CONEXION", "CONNECTION"), UI_ACCENT, UI_PANEL);

        ui_draw_panel(&topConsole, 8, 90, 190, 74, UI_PANEL, UI_BORDER);
        ui_print_label(&topConsole, 18, 97, 172,
                       UI_TEXT("ENTRADAS FISICAS", "PHYSICAL INPUTS"),
                       UI_ACCENT, UI_PANEL);

        ui_draw_panel(&topConsole, 204, 90, 188, 74, UI_PANEL, UI_BORDER);
        ui_print_label(&topConsole, 214, 97, 168,
                       UI_TEXT("MOVIMIENTO / IMU", "MOTION / IMU"),
                       UI_ACCENT, UI_PANEL);

        ui_draw_panel(&topConsole, 8, 170, 384, 62, UI_PANEL, UI_BORDER);
        ui_print_label(&topConsole, 18, 177, 140,
                       UI_TEXT("DIAGNOSTICO", "DIAGNOSTICS"),
                       UI_ACCENT, UI_PANEL);

        /* Battery outline stays fixed; the percentage is immediately beside it. */
        ui_fill_rect(&topConsole, 360, 15, 20, 1, UI_TEXT_COLOR);
        ui_fill_rect(&topConsole, 360, 24, 20, 1, UI_TEXT_COLOR);
        ui_fill_rect(&topConsole, 360, 15, 1, 10, UI_TEXT_COLOR);
        ui_fill_rect(&topConsole, 379, 15, 1, 10, UI_TEXT_COLOR);
        ui_fill_rect(&topConsole, 380, 18, 3, 4, UI_TEXT_COLOR);

        connectionCacheValid = false;
        buttonCacheValid = false;
        circleCacheValid = false;
        sensorCacheValid = false;
        diagnosticCacheValid = false;
        batteryCacheValid = false;
        topHudView = 1;
        topUiNeedsRedraw = false;
    }

    char batteryLabel[8] = "--%";
    if (batteryPercent >= 0 && batteryPercent <= 100)
        snprintf(batteryLabel, sizeof(batteryLabel), "%d%%", batteryPercent);
    if (!batteryCacheValid || cachedBattery != batteryPercent) {
        ui_fill_rect(&topConsole, 329, 14, 27, 13, UI_PANEL);
        ui_print_label(&topConsole, 331, 17, 24, batteryLabel, UI_TEXT_COLOR, UI_PANEL);
        ui_fill_rect(&topConsole, 362, 17, 16, 6, UI_PANEL);
        unsigned int segments = batteryPercent < 0 ? 0u :
            (batteryPercent >= 100 ? 4u : (unsigned int)(batteryPercent + 24) / 25u);
        const UiColor batteryColor =
            batteryPercent >= 0 && batteryPercent <= 25 ? UI_WARNING : UI_GOOD;
        for (unsigned int i = 0; i < segments; ++i)
            ui_fill_rect(&topConsole, 363 + (int)i * 4, 18, 3, 4, batteryColor);
        cachedBattery = batteryPercent;
        batteryCacheValid = true;
    }

    char endpoint[64];
    snprintf(endpoint, sizeof(endpoint), "%s:%d  |  UDP %s",
             targetIp, targetPort,
             lastError ? UI_TEXT("ERROR", "ERROR") : UI_TEXT("ACTIVO", "ACTIVE"));
    const char *status = connectionStatus
        ? connectionStatus : UI_TEXT("INICIANDO", "STARTING");
    if (!connectionCacheValid || strcmp(cachedConnection, status) != 0 ||
        strcmp(cachedEndpoint, endpoint) != 0) {
        ui_fill_rect(&topConsole, 16, 57, 370, 25, UI_PANEL);
        const UiColor connectionColor = receiverConnected && !lastError
            ? UI_GOOD : UI_WARNING;
        ui_draw_circle(&topConsole, 25, 64, 4, connectionColor, UI_TEXT_COLOR);
        ui_print_label(&topConsole, 37, 60, 348, status, connectionColor, UI_PANEL);
        ui_print_label(&topConsole, 18, 72, 366, endpoint, UI_TEXT_COLOR, UI_PANEL);
        snprintf(cachedConnection, sizeof(cachedConnection), "%s", status);
        snprintf(cachedEndpoint, sizeof(cachedEndpoint), "%s", endpoint);
        connectionCacheValid = true;
    }

    static const uint32_t inputMasks[12] = {
        BTN_A, BTN_B, BTN_X, BTN_Y, BTN_L, BTN_R,
        BTN_START, BTN_SELECT, BTN_UP, BTN_DOWN, BTN_LEFT, BTN_RIGHT
    };
    static const char *const inputNames[12] = {
        "A", "B", "X", "Y", "L", "R",
        "ST", "SE", "UP", "DN", "LT", "RT"
    };
    for (unsigned int i = 0; i < 12; ++i) {
        const bool wasPressed = buttonCacheValid && (cachedButtons & inputMasks[i]) != 0u;
        const bool isPressed = (buttons & inputMasks[i]) != 0u;
        if (!buttonCacheValid || wasPressed != isPressed) {
            const int row = (int)(i / 6u);
            const int column = (int)(i % 6u);
            ui_draw_button(&topConsole, 17 + column * 28, 110 + row * 18,
                           25, 15, inputNames[i],
                           isPressed ? UI_ACCENT : UI_PANEL_ALT, isPressed);
        }
    }
    cachedButtons = buttons;
    buttonCacheValid = true;

    char stickLabel[64];
    snprintf(stickLabel, sizeof(stickLabel), "CIRCLE X:%d  Y:%d", circleX, circleY);
    if (!circleCacheValid || strcmp(cachedCircle, stickLabel) != 0) {
        ui_fill_rect(&topConsole, 17, 148, 174, 10, UI_PANEL);
        ui_print_label(&topConsole, 18, 149, 170, stickLabel, UI_TEXT_COLOR, UI_PANEL);
        snprintf(cachedCircle, sizeof(cachedCircle), "%s", stickLabel);
        circleCacheValid = true;
    }

    char accelLine[64], gyroLine[64], rateLine[64];
    if (motionHaveAccelSample)
        snprintf(accelLine, sizeof(accelLine), "ACC %d %d %d",
                 motionLatestAccel.x, motionLatestAccel.y, motionLatestAccel.z);
    else
        snprintf(accelLine, sizeof(accelLine), "ACC %s",
                 UI_TEXT("SIN MUESTRAS", "NO SAMPLES"));
    if (motionHaveGyroSample)
        snprintf(gyroLine, sizeof(gyroLine), "GYR %d %d %d",
                 motionLatestGyro.x, motionLatestGyro.y, motionLatestGyro.z);
    else
        snprintf(gyroLine, sizeof(gyroLine), "GYR %s",
                 UI_TEXT("SIN MUESTRAS", "NO SAMPLES"));
    snprintf(rateLine, sizeof(rateLine), "HZ A:%.0f G:%.0f",
             wawi_motion_capture_accel_hz(&motionCapture),
             wawi_motion_capture_gyro_hz(&motionCapture));
    if (!sensorCacheValid || strcmp(cachedAccel, accelLine) != 0) {
        ui_fill_rect(&topConsole, 213, 111, 170, 10, UI_PANEL);
        ui_print_label(&topConsole, 214, 112, 168, accelLine, UI_TEXT_COLOR, UI_PANEL);
        snprintf(cachedAccel, sizeof(cachedAccel), "%s", accelLine);
    }
    if (!sensorCacheValid || strcmp(cachedGyro, gyroLine) != 0) {
        ui_fill_rect(&topConsole, 213, 125, 170, 10, UI_PANEL);
        ui_print_label(&topConsole, 214, 126, 168, gyroLine, UI_TEXT_COLOR, UI_PANEL);
        snprintf(cachedGyro, sizeof(cachedGyro), "%s", gyroLine);
    }
    if (!sensorCacheValid || strcmp(cachedRates, rateLine) != 0) {
        ui_fill_rect(&topConsole, 213, 143, 170, 10, UI_PANEL);
        ui_print_label(&topConsole, 214, 144, 168, rateLine, UI_MUTED, UI_PANEL);
        snprintf(cachedRates, sizeof(cachedRates), "%s", rateLine);
    }
    sensorCacheValid = true;

    char diagnostic[128];
    snprintf(diagnostic, sizeof(diagnostic), "ERROR: %s  [%d]",
             lastError ? strerror(lastError) : UI_TEXT("NINGUNO", "NONE"), lastError);
    if (!diagnosticCacheValid || strcmp(cachedError, diagnostic) != 0) {
        ui_fill_rect(&topConsole, 17, 192, 374, 10, UI_PANEL);
        ui_print_label(&topConsole, 18, 193, 366, diagnostic,
                       lastError ? UI_WARNING : UI_MUTED, UI_PANEL);
        snprintf(cachedError, sizeof(cachedError), "%s", diagnostic);
    }
    snprintf(diagnostic, sizeof(diagnostic), "SOCKET REOPEN: %lu  |  RECOVERY: %d",
             socketRecoveryCount, lastSocketRecoveryError);
    if (!diagnosticCacheValid || strcmp(cachedRecovery, diagnostic) != 0) {
        ui_fill_rect(&topConsole, 17, 206, 374, 10, UI_PANEL);
        ui_print_label(&topConsole, 18, 207, 366, diagnostic, UI_MUTED, UI_PANEL);
        snprintf(cachedRecovery, sizeof(cachedRecovery), "%s", diagnostic);
    }
    if (touchActive) {
        snprintf(diagnostic, sizeof(diagnostic), "TOUCH %u,%u",
                 (unsigned int)touchX, (unsigned int)touchY);
    } else if (statusMessage && statusMessage[0]) {
        snprintf(diagnostic, sizeof(diagnostic), "%s", statusMessage);
    } else {
        snprintf(diagnostic, sizeof(diagnostic), "WAWIctrl  |  UDP 4950");
    }
    if (!diagnosticCacheValid || strcmp(cachedFooter, diagnostic) != 0) {
        ui_fill_rect(&topConsole, 17, 220, 374, 10, UI_PANEL);
        ui_print_label(&topConsole, 18, 221, 366, diagnostic,
                       touchActive ? UI_TEXT_COLOR : UI_WARNING, UI_PANEL);
        snprintf(cachedFooter, sizeof(cachedFooter), "%s", diagnostic);
    }
    diagnosticCacheValid = true;
}
static void draw_gamepad_help_hud(void) {
    if (topHudView != 2 || topUiNeedsRedraw) {
        ui_fill_rect(&topConsole, 0, 0, 400, 240, UI_BACKGROUND);
        ui_draw_panel(&topConsole, 8, 8, 384, 30, UI_PANEL, UI_BORDER);
        ui_draw_text_scaled(&topConsole, 18, 16, 360,
                            UI_TEXT("EDITOR DE MANDO TACTIL", "TOUCH GAMEPAD EDITOR"),
                            UI_ACCENT, 2u);

        static const char *const titlesEs[4] = {
            "CONTROLES / PLANTILLAS", "BOTONES / ACCIONES STICK",
            "MOVER / EDITAR", "HOLD / L2-R2 / MACROS"
        };
        static const char *const titlesEn[4] = {
            "CONTROLS / LAYOUTS", "BUTTONS / STICK ACTIONS",
            "MOVE / EDIT", "HOLD / L2-R2 / MACROS"
        };
        static const char *const bodyEs[4] = {
            "RECUPERAR restaura controles ocultos. PLANTILLAS guarda, carga y renombra distribuciones.",
            "FISICOS reasigna botones. STICK activa el boton elegido al superar el umbral.",
            "EDITAR abre opciones. MOVER arrastra controles sin abrirlos. Se guarda automaticamente.",
            "HOLD mantiene pulsado. L2/R2 son analogicos o digitales. M1-M4 ejecutan macros."
        };
        static const char *const bodyEn[4] = {
            "RESTORE brings back hidden controls. TEMPLATES saves, loads and renames layouts.",
            "PHYSICAL remaps buttons. STICK activates the selected button past its threshold.",
            "EDIT opens options. MOVE drags controls without opening them. Changes save automatically.",
            "HOLD keeps a button pressed. L2/R2 are analog or digital. M1-M4 run macros."
        };
        for (unsigned int i = 0; i < 4; ++i) {
            const int y = 44 + (int)i * 46;
            ui_draw_panel(&topConsole, 8, y, 384, 42, UI_PANEL, UI_BORDER);
            const char *title = currentLanguage == LANG_ES ? titlesEs[i] : titlesEn[i];
            const char *body = currentLanguage == LANG_ES ? bodyEs[i] : bodyEn[i];
            ui_draw_text_scaled(&topConsole, 18, y + 4, 364, title, UI_ACCENT, 2u);
            ui_draw_text_wrapped(&topConsole, 18, y + 21, 364, body,
                                 UI_TEXT_COLOR, 1u, 9u, 2u);
        }
        topHudView = 2;
        topUiNeedsRedraw = false;
    }
}
static void draw_gamepad_help(void) {
    if (newHudEnabled) {
        draw_gamepad_help_hud();
        return;
    }
    if (topUiNeedsRedraw) {
        ui_draw_top_base();
        memset(topUiCache, 0, sizeof(topUiCache));
        memset(topUiCacheStyle, 0, sizeof(topUiCacheStyle));
        topUiNeedsRedraw = false;
        lastBatteryDrawnPercent = -2;
    }

    consoleSelect(&topConsole);
    drawingBottomUi = false;
    drawingUiRow = 1;
    ui_set_text_style(UI_ACCENT, UI_PANEL_ALT);
    print_ui_line(48, "%s", UI_TEXT("EDITOR DE MANDO TACTIL", "TOUCH GAMEPAD EDITOR"));
    print_ui_line(48, "");

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("CONTROLES ELIMINADOS Y PLANTILLAS", "REMOVED CONTROLS AND TEMPLATES"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    print_ui_wrapped(48, UI_TEXT(
        "RECUPERAR muestra controles ocultos. PLANTILLAS guarda o carga distribuciones.",
        "RESTORE shows hidden controls. TEMPLATES saves or loads layouts."));
    print_ui_line(48, "");

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("BOTONES FISICOS Y ACCIONES DE STICK", "PHYSICAL BUTTONS AND STICK ACTIONS"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    print_ui_wrapped(48, UI_TEXT(
        "FISICOS reasigna botones. STICK activa el boton elegido al superar el rango; HOLD lo mantiene y TOQUE envia un pulso breve.",
        "PHYSICAL remaps buttons. STICK activates the chosen button past its range; HOLD keeps it pressed and PULSE sends a brief press."));
    print_ui_line(48, "");

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("MOVER Y EDITAR", "MOVE AND EDIT"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    print_ui_wrapped(48, UI_TEXT(
        "EDITAR abre opciones. MOVER arrastra controles sin abrirlas.",
        "EDIT opens options. MOVE drags controls without opening them."));
    print_ui_line(48, "");

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("HOLD, L2/R2 Y MACROS", "HOLD, L2/R2 AND MACROS"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    print_ui_wrapped(48, UI_TEXT(
        "HOLD alterna pulsado/liberado. L2/R2 analogico: toca arriba para mas presion y abajo para menos. Digital: solo pulsado/liberado. M1-M4 ejecutan macros.",
        "HOLD toggles pressed/released. Analog L2/R2: touch higher for more pressure, lower for less. Digital: pressed/released only. M1-M4 run macros."));
    print_ui_line(48, "");

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("TOUCHPAD", "TOUCHPAD"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    print_ui_wrapped(48, UI_TEXT(
        "Un toque rapido hace clic izquierdo; doble toque hace doble clic. Arrastrar mueve el puntero sin clic al superar 5 px o con un barrido rapido. Para arrastrar un elemento: toca, suelta y vuelve a tocar mientras mueves; el clic queda presionado hasta levantar el dedo. Clic derecho en la franja inferior. Sensibilidad en el receptor (25-400%).",
        "A quick tap clicks; a double tap double-clicks. Dragging moves the pointer without clicking after 5 px or a fast sweep. To drag an item: tap, release, then tap again while moving; the click stays held until you lift your finger. Right-click is in the lower strip. Sensitivity is set on the receiver (25-400%)."));
}

static void draw_status(const char *targetIp, int targetPort,
                        uint32_t buttons, int16_t circleX, int16_t circleY,
                        bool touchActive, uint16_t touchX, uint16_t touchY,
                        int lastError, const char *connectionStatus,
                        const char *statusMessage) {
    if (newHudEnabled) {
        draw_status_hud(targetIp, targetPort, buttons, circleX, circleY,
                        touchActive, touchX, touchY, lastError,
                        connectionStatus, statusMessage);
        return;
    }
    const bool redrawTopBase = topUiNeedsRedraw;
    if (topUiNeedsRedraw) {
        ui_draw_top_base();
        memset(topUiCache, 0, sizeof(topUiCache));
        memset(topUiCacheStyle, 0, sizeof(topUiCacheStyle));
        topUiNeedsRedraw = false;
        lastBatteryDrawnPercent = -2;
    }

    unsigned int previousTopRows = 0;
    for (unsigned int row = 0; row < UI_CACHE_ROWS; ++row) {
        if (topUiCache[row][0] != '\0') previousTopRows = row + 1u;
    }

    consoleSelect(&topConsole);
    drawingBottomUi = false;
    drawingUiRow = 1;

    ui_set_text_style(UI_ACCENT, UI_PANEL_ALT);
    print_ui_line(48, "WAWIctrl for 3DS");
    ui_set_text_style(UI_MUTED, UI_PANEL_ALT);
    print_ui_line(48, "");
    draw_battery_indicator(redrawTopBase);

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("CONEXION", "CONNECTION"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL);
    print_ui_line(48, "%s: %s:%d", UI_TEXT("DESTINO", "TARGET"), targetIp, targetPort);
    print_ui_line(48, "%s: %s",
                  UI_TEXT("ENVIO UDP", "UDP SEND"),
                  lastError ? UI_TEXT("ERROR", "ERROR") : UI_TEXT("ACTIVO", "ACTIVE"));
    ui_set_text_style(UI_MUTED, UI_BACKGROUND);
    print_ui_line(48, "");

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("TRAFICO", "TRAFFIC"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    print_ui_line(48, "%s: %s [%d]",
                  UI_TEXT("ULTIMO ERROR", "LAST ERROR"),
                  lastError ? strerror(lastError) : UI_TEXT("NINGUNO", "NONE"), lastError);
    print_ui_line(48, "%s: %lu",
                  UI_TEXT("REAPERTURAS SOCKET", "SOCKET REOPENS"), socketRecoveryCount);
    print_ui_line(48, "%s: %s [%d]",
                  UI_TEXT("ERROR RECUPERACION", "RECOVERY ERROR"),
                  lastSocketRecoveryError ? strerror(lastSocketRecoveryError)
                                          : UI_TEXT("NINGUNO", "NONE"),
                  lastSocketRecoveryError);
    print_ui_line(48, "LOG: /3ds/WAWIctrl/network.log");

    ui_set_text_style(UI_MUTED, UI_BACKGROUND);
    print_ui_line(48, "");
    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("ENTRADAS FISICAS", "PHYSICAL INPUTS"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL);
    print_ui_line(48, "A:%c B:%c X:%c Y:%c     L:%c R:%c",
           (buttons & BTN_A) ? 'X' : '-', (buttons & BTN_B) ? 'X' : '-',
           (buttons & BTN_X) ? 'X' : '-', (buttons & BTN_Y) ? 'X' : '-',
           (buttons & BTN_L) ? 'X' : '-', (buttons & BTN_R) ? 'X' : '-');
    print_ui_line(48, "START:%c SELECT:%c    UP:%c DOWN:%c LEFT:%c RIGHT:%c",
           (buttons & BTN_START) ? 'X' : '-', (buttons & BTN_SELECT) ? 'X' : '-',
           (buttons & BTN_UP) ? 'X' : '-', (buttons & BTN_DOWN) ? 'X' : '-',
           (buttons & BTN_LEFT) ? 'X' : '-', (buttons & BTN_RIGHT) ? 'X' : '-');
    print_ui_line(48, "CIRCLE PAD  X:%4d  Y:%4d", circleX, circleY);
    print_ui_line(48, "%s  X:%03u  Y:%03u",
                  touchActive ? UI_TEXT("TOQUE ACTIVO", "TOUCH ACTIVE")
                              : UI_TEXT("SIN TOQUE", "NOT TOUCHING"),
                  (unsigned int)touchX, (unsigned int)touchY);

    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("SENSORES DE MOVIMIENTO / 3DMS", "MOTION SENSORS / 3DMS"));
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    if (motionHaveAccelSample) {
        print_ui_line(48, "ACC X:%5d Y:%5d Z:%5d",
                      motionLatestAccel.x, motionLatestAccel.y, motionLatestAccel.z);
    } else {
        print_ui_line(48, "ACC: %s", UI_TEXT("SIN MUESTRAS", "NO SAMPLES"));
    }
    if (motionHaveGyroSample) {
        print_ui_line(48, "GYR X:%5d Y:%5d Z:%5d",
                      motionLatestGyro.x, motionLatestGyro.y, motionLatestGyro.z);
    } else {
        print_ui_line(48, "GYR: %s", UI_TEXT("SIN MUESTRAS", "NO SAMPLES"));
    }
    print_ui_line(48, "HZ A:%3.0f G:%3.0f CAL:%c/%c",
                  wawi_motion_capture_accel_hz(&motionCapture),
                  wawi_motion_capture_gyro_hz(&motionCapture),
                  wawi_motion_capture_accel_calibrated(&motionCapture) ? 'Y' : 'N',
                  wawi_motion_capture_gyro_calibrated(&motionCapture) ? 'Y' : 'N');
    print_ui_line(48, "READ:%lu TX:%lu PKT:%lu ERR:%lu",
                  (unsigned long)motionSamplesRead,
                  (unsigned long)motionSamplesTransmitted,
                  (unsigned long)motionDatagramsTransmitted,
                  (unsigned long)motionSendErrors);

    ui_set_text_style(UI_MUTED, UI_BACKGROUND);
    print_ui_line(48, "");
    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
    print_ui_line(48, "%s", UI_TEXT("ESTADO", "STATUS"));
    ui_set_text_style(receiverConnected && !lastError ? UI_GOOD : UI_WARNING, UI_PANEL);
    print_ui_line(48, "%s", connectionStatus ? connectionStatus : UI_TEXT("Iniciando...", "Starting..."));
    if (statusMessage && statusMessage[0]) {
        /* Un solo renglon evita que el mensaje invada el area inferior. */
        ui_set_text_style(UI_WARNING, UI_PANEL);
        print_ui_line(48, "%.*s", 48, statusMessage);
    }

    /* Clear leftover cells with the same fill as the status panel. */
    ui_set_text_style(UI_MUTED, UI_PANEL);
    while (drawingUiRow <= previousTopRows) {
        print_ui_line(48, "");
    }
}

static void draw_touch_button_pair(const char *leftLabel, const char *rightLabel) {
    int y = ((int)drawingUiRow - 1) * UI_CELL_SIZE + 2;
    ui_draw_button(&bottomConsole, 8, y, 148, 28, leftLabel, UI_PANEL_ALT, false);
    ui_draw_button(&bottomConsole, 164, y, 148, 28, rightLabel, UI_PANEL_ALT, false);
    drawingUiRow += 4;
}

static void draw_touch_button_full(const char *label) {
    int y = ((int)drawingUiRow - 1) * UI_CELL_SIZE + 2;
    ui_draw_button(&bottomConsole, 8, y, 304, 28, label, UI_PANEL_ALT, false);
    drawingUiRow += 4;
}

static bool touch_in_column(uint16_t touchX, bool rightButton) {
    unsigned int left = rightButton ? 164u : 8u;
    unsigned int right = rightButton ? 312u : 156u;
    return touchX >= left && touchX < right;
}

static bool touch_in_rows(uint16_t touchY, unsigned int firstRow, unsigned int rowCount) {
    unsigned int top = (firstRow - 1) * UI_CELL_SIZE;
    unsigned int bottom = (firstRow + rowCount - 1) * UI_CELL_SIZE;
    return touchY >= top && touchY < bottom;
}

static bool touch_on_pair_button(const touchPosition *touch, unsigned int firstRow, bool rightButton) {
    return touch_in_column(touch->px, rightButton) && touch_in_rows(touch->py, firstRow, 4);
}

static bool touch_on_full_width_row(const touchPosition *touch,
                                    unsigned int firstRow,
                                    unsigned int rowCount) {
    const unsigned int left = TOUCH_LEFT_COL * UI_CELL_SIZE;
    const unsigned int right = 39 * UI_CELL_SIZE;
    return touch->px >= left && touch->px < right &&
           touch_in_rows(touch->py, firstRow, rowCount);
}

static bool touch_on_game_config(const touchPosition *touch) {
    return touch && touch->px >= 288 && touch->px < 320 && touch->py < 24;
}

static bool touch_on_screen_power(const touchPosition *touch) {
    return touch && touch->px < 32 && touch->py < 24;
}

static void draw_back_arrow_icon(void) {
    ui_draw_panel(&bottomConsole, 290, 0, 28, 24, UI_PANEL_ALT, UI_ACCENT);
    /* Flecha centrada verticalmente con el alto comun de las pestanas. */
    ui_fill_rect(&bottomConsole, 301, 7, 2, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 299, 9, 2, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 297, 11, 2, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 299, 13, 2, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 301, 15, 2, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 299, 11, 12, 2, UI_TEXT_COLOR);
}

static void draw_restore_icon(void) {
    ui_draw_panel(&bottomConsole, 36, 0, 28, 24, UI_PANEL_ALT, UI_BORDER);
    /* Bandeja con flecha ascendente: recuperar un control fuera de vista. */
    ui_fill_rect(&bottomConsole, 41, 14, 18, 2, UI_ACCENT);
    ui_fill_rect(&bottomConsole, 41, 11, 2, 5, UI_ACCENT);
    ui_fill_rect(&bottomConsole, 57, 11, 2, 5, UI_ACCENT);
    ui_fill_rect(&bottomConsole, 49, 7, 2, 7, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 46, 10, 3, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 51, 10, 3, 2, UI_TEXT_COLOR);
}

static void draw_templates_icon(void) {
    ui_draw_panel(&bottomConsole, 68, 0, 28, 24, UI_PANEL_ALT, UI_BORDER);
    ui_draw_panel(&bottomConsole, 74, 5, 14, 4, UI_PANEL, UI_ACCENT);
    ui_draw_panel(&bottomConsole, 74, 11, 14, 4, UI_PANEL, UI_TEXT_COLOR);
    ui_draw_panel(&bottomConsole, 74, 17, 14, 2, UI_PANEL, UI_MUTED);
}

static void draw_physical_remap_icon(void) {
    ui_draw_panel(&bottomConsole, 100, 0, 28, 24, UI_PANEL_ALT, UI_BORDER);
    ui_draw_panel(&bottomConsole, 104, 6, 8, 8, UI_PANEL, UI_ACCENT);
    ui_draw_panel(&bottomConsole, 116, 10, 8, 8, UI_PANEL, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 112, 9, 5, 2, UI_GOOD);
    ui_fill_rect(&bottomConsole, 115, 7, 2, 2, UI_GOOD);
    ui_fill_rect(&bottomConsole, 115, 11, 2, 2, UI_GOOD);
}

static void draw_stick_actions_icon(void) {
    ui_draw_panel(&bottomConsole, 132, 0, 28, 24, UI_PANEL_ALT, UI_BORDER);
    ui_draw_circle(&bottomConsole, 146, 12, 6, UI_ACCENT, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 145, 5, 2, 10, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 142, 11, 8, 2, UI_ACCENT);
}

static void draw_editor_mode_icon(void) {
    ui_draw_panel(&bottomConsole, 164, 0, 28, 24, UI_PANEL_ALT,
                  layoutTapOpensEditor ? UI_ACCENT : UI_BORDER);
    if (layoutTapOpensEditor) {
        ui_fill_rect(&bottomConsole, 173, 6, 3, 12, UI_TEXT_COLOR);
        ui_fill_rect(&bottomConsole, 176, 5, 3, 12, UI_ACCENT);
        ui_fill_rect(&bottomConsole, 179, 4, 3, 12, UI_ACCENT);
        ui_fill_rect(&bottomConsole, 172, 18, 10, 2, UI_TEXT_COLOR);
    } else {
        ui_fill_rect(&bottomConsole, 177, 5, 2, 14, UI_TEXT_COLOR);
        ui_fill_rect(&bottomConsole, 171, 11, 14, 2, UI_TEXT_COLOR);
        ui_fill_rect(&bottomConsole, 175, 5, 6, 2, UI_ACCENT);
        ui_fill_rect(&bottomConsole, 175, 17, 6, 2, UI_ACCENT);
        ui_fill_rect(&bottomConsole, 171, 9, 2, 6, UI_ACCENT);
        ui_fill_rect(&bottomConsole, 183, 9, 2, 6, UI_ACCENT);
    }
}

static void draw_screen_power_icon(void);

static void draw_config_tabs(void) {
    draw_screen_power_icon();
    ui_draw_button(&bottomConsole, 36, 0, 80, 24,
                   UI_TEXT("RED", "NETWORK"), configTab == 0 ? UI_ACCENT : UI_PANEL_ALT,
                   configTab == 0);
    ui_draw_button(&bottomConsole, 120, 0, 80, 24,
                   UI_TEXT("ATAJOS", "SHORTCUTS"), configTab == 1 ? UI_ACCENT : UI_PANEL_ALT,
                   configTab == 1);
    ui_draw_button(&bottomConsole, 204, 0, 80, 24,
                   UI_TEXT("AJUSTES", "SETTINGS"), configTab == 2 ? UI_ACCENT : UI_PANEL_ALT,
                   configTab == 2);
    draw_back_arrow_icon();
}

static int config_tab_from_touch(const touchPosition *touch) {
    if (!touch || touch->py >= 24 || touch->px >= 320) return -1;
    if (touch->px >= 288) return touch->py < 24 ? -2 : -1;
    if (touch->px >= 36 && touch->px < 116) return 0;
    if (touch->px >= 120 && touch->px < 200) return 1;
    if (touch->px >= 204 && touch->px < 284) return 2;
    return -1;
}

static void draw_tutorial_page(void) {
    static const char *titlesEs[] = {
        "1/4 - RED Y CONEXION",
        "2/4 - MODO MANDO",
        "3/4 - EDITAR MANDO",
        "4/4 - AJUSTES Y ATAJOS"
    };
    static const char *titlesEn[] = {
        "1/4 - NETWORK",
        "2/4 - GAMEPAD MODE",
        "3/4 - EDIT GAMEPAD",
        "4/4 - SETTINGS"
    };
    static const char *bodyEs[] = {
        "Conecta la 3DS y el receptor a la misma Wi-Fi o hotspot. En Red, busca receptores o escribe la IP y el puerto UDP (4950 por defecto).",
        "El Circle Pad y los botones fisicos se envian al receptor. El mando tactil agrega stick derecho, L2/R2, L3/R3, L/R, HOME y macros. L2/R2 admiten modo analogico o digital.",
        "En Ajustes > Editar mando, EDITAR abre las opciones y MOVER arrastra el control. Puedes cambiar su tamano, ocultarlo y configurar HOLD. Recupera controles eliminados. Los cambios se guardan solos.",
        "Red configura IP y puerto. Atajos cambia las combinaciones para editar IP o apagar pantallas. Ajustes cambia idioma, brillo y paleta, restaura preferencias y abre el tutorial."
    };
    static const char *bodyEn[] = {
        "Connect the 3DS and receiver to the same Wi-Fi or hotspot. In Network, find receivers or enter the receiver IP and UDP port (4950 by default).",
        "The Circle Pad and physical buttons go to the receiver. The touchscreen adds right stick, L2/R2, L3/R3, L/R, HOME and macros. L2/R2 support analog or digital mode.",
        "In Settings > Edit Gamepad, EDIT opens a control's options and MOVE drags it. Resize, hide or set HOLD. Restore removed controls. Changes are saved automatically.",
        "Network sets the IP and port. Shortcuts changes combos for editing IP or turning screens off. Settings changes language, brightness and theme, restores preferences and opens this tutorial."
    };

    ui_draw_bottom_base();
    if (newHudEnabled)
        ui_draw_panel(&bottomConsole, 4, 32, 312, 200, UI_PANEL, UI_BORDER);
    memset(bottomUiCache, 0, sizeof(bottomUiCache));
    memset(bottomUiCacheStyle, 0, sizeof(bottomUiCacheStyle));
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();

    const char *title = currentLanguage == LANG_ES
        ? titlesEs[tutorialPage] : titlesEn[tutorialPage];
    const char *body = currentLanguage == LANG_ES
        ? bodyEs[tutorialPage] : bodyEn[tutorialPage];
    if (newHudEnabled) {
        ui_draw_text_scaled(&bottomConsole, 18, 45, 284, title,
                            UI_ACCENT, 2u);
        ui_draw_text_wrapped(&bottomConsole, 18, 72, 284, body,
                             UI_TEXT_COLOR, 2u, 15u, 8u);
    } else {
        drawingUiRow = 4;
        ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
        print_ui_line(40, "%s", title);
        ui_set_text_style(UI_MUTED, UI_BACKGROUND);
        print_ui_wrapped(40, body);
    }

    drawingUiRow = TOUCH_ROW_TUTORIAL;
    ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
    draw_touch_button_pair(
        UI_TEXT("CERRAR", "CLOSE"),
        tutorialPage == 3 ? UI_TEXT("FINALIZAR", "FINISH")
                          : UI_TEXT("SIGUIENTE", "NEXT"));
}
static void draw_input_sources_menu(void);

static void draw_bottom_controls(const char *statusMessage) {
    ui_draw_bottom_base();
    if (newHudEnabled) {
        ui_draw_panel(&bottomConsole, 4, 0, 312, 34, UI_PANEL, UI_BORDER);
        ui_draw_panel(&bottomConsole, 8, 40, 304, 192, UI_PANEL, UI_BORDER);
    }
    memset(bottomUiCache, 0, sizeof(bottomUiCache));
    memset(bottomUiCacheStyle, 0, sizeof(bottomUiCacheStyle));
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    drawingUiRow = 4;

    if (tutorialMode) {
        draw_tutorial_page();
        return;
    }

    if (inputSourcesMenuMode) {
        draw_input_sources_menu();
        return;
    }

    if (comboCaptureMode != CAPTURE_NONE) {
        draw_screen_power_icon();
        draw_back_arrow_icon();
        ui_set_text_style(UI_ACCENT, UI_BACKGROUND);
        print_ui_line(40, "%s", UI_TEXT("CONFIGURAR ATAJO", "CONFIGURE SHORTCUT"));
        ui_set_text_style(UI_MUTED, UI_BACKGROUND);
        print_ui_wrapped(40, UI_TEXT("Manten pulsados los botones que formaran el atajo.",
                                      "Hold the buttons that will form the shortcut."));
        drawingUiRow = 9;
        ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
        draw_touch_button_pair(UI_TEXT("GUARDAR", "SAVE"),
                               UI_TEXT("CANCELAR", "CANCEL"));

        return;
    }

    draw_config_tabs();
    ui_set_text_style(UI_ACCENT, UI_BACKGROUND);

    if (configTab == 0) {
        if (receiverDiscoveryMenuMode && discoveredReceiverCount > 1) {
            print_ui_line(40, "%s", UI_TEXT("RECEPTORES ENCONTRADOS", "FOUND RECEIVERS"));
            ui_set_text_style(UI_MUTED, UI_BACKGROUND);
            print_ui_wrapped(40, UI_TEXT("Toca un receptor para conectarte. Usa la flecha para volver.",
                                          "Tap a receiver to connect. Use the arrow to return."));
            drawingUiRow = 8;
            ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
            for (unsigned int i = 0; i < discoveredReceiverCount; ++i) {
                char label[40];
                snprintf(label, sizeof(label), "%s:%d", discoveredReceivers[i].ip, discoveredReceivers[i].port);
                draw_touch_button_full(label);
            }
        } else {
            print_ui_line(40, "%s", UI_TEXT("RED Y CONEXION", "NETWORK AND CONNECTION"));
            ui_set_text_style(UI_MUTED, UI_BACKGROUND);
            print_ui_wrapped(40, UI_TEXT("Configura el destino del receptor y la red local.",
                                          "Configure the receiver endpoint and local network."));
            drawingUiRow = 8;
            ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
            draw_touch_button_pair(UI_TEXT("CAMBIAR IP", "CHANGE IP"),
                                   UI_TEXT("CAMBIAR PUERTO", "CHANGE PORT"));

            char history0[32], history1[32], history2[32], history3[32], history4[32];
            format_recent_endpoint_label(0, history0);
            format_recent_endpoint_label(1, history1);
            format_recent_endpoint_label(2, history2);
            format_recent_endpoint_label(3, history3);
            format_recent_endpoint_label(4, history4);
            drawingUiRow = 12;
            draw_touch_button_pair(history0, history1);
            drawingUiRow = 16;
            draw_touch_button_pair(history2, history3);
            drawingUiRow = 20;
            draw_touch_button_full(history4);
            drawingUiRow = 24;
            draw_touch_button_full(UI_TEXT("BUSCAR RECEPTORES", "FIND RECEIVERS"));
        }
    } else if (configTab == 1) {
        const char *shortcutsTitle = UI_TEXT("ATAJOS FISICOS", "PHYSICAL SHORTCUTS");
        print_ui_line(40, "%s", shortcutsTitle);
        ui_set_text_style(UI_MUTED, UI_BACKGROUND);
        print_ui_wrapped(40, UI_TEXT("Captura la combinacion que mantengas pulsada.",
                                      "Capture the button combination you hold."));
        print_ui_wrapped(40, UI_TEXT("Los atajos no se envian al juego.",
                                      "Shortcuts are not sent to the game."));
        drawingUiRow = 8;
        ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
        draw_touch_button_pair(UI_TEXT("ATAJO PARA IP", "IP SHORTCUT"),
                               UI_TEXT("ATAJO PANTALLA", "SCREEN SHORTCUT"));
    } else if (resetConfirmPending) {
        print_ui_line(40, "%s", UI_TEXT("RESTABLECER CONFIGURACION?",
                                        "RESET CONFIGURATION?"));
        ui_set_text_style(UI_MUTED, UI_BACKGROUND);
        print_ui_wrapped(40, UI_TEXT(
            "Se restauran idioma, paleta, brillo, puerto, atajos y diseno del mando. La IP se conserva.",
            "Restores language, palette, brightness, port, shortcuts and gamepad layout. The receiver IP is kept."));
        if (statusMessage && statusMessage[0]) {
            ui_set_text_style(UI_WARNING, UI_BACKGROUND);
            print_ui_wrapped(40, statusMessage);
        }
        drawingUiRow = TOUCH_ROW_CONFIRM;
        ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
        draw_touch_button_pair(UI_TEXT("SI, RESTABLECER", "YES, RESET"),
                               UI_TEXT("NO, CANCELAR", "NO, CANCEL"));
    } else {
        char themeLabel[32];
        snprintf(themeLabel, sizeof(themeLabel), UI_TEXT("COLOR: %s", "COLOR: %s"),
                 current_theme_name());
        print_ui_line(40, "%s", UI_TEXT("AJUSTES", "SETTINGS"));
        ui_set_text_style(UI_MUTED, UI_BACKGROUND);
        print_ui_wrapped(40, UI_TEXT("Idioma, brillo, diseno del mando y paleta.",
                                      "Language, brightness, gamepad layout and palette."));
        if (statusMessage && statusMessage[0]) {
            ui_set_text_style(UI_WARNING, UI_BACKGROUND);
            print_ui_wrapped(40, statusMessage);
        }
        drawingUiRow = 8;
        ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
        draw_touch_button_pair(currentLanguage == LANG_ES ? "IDIOMA: ESPANOL" : "LANG: ENGLISH",
                               UI_TEXT("EDITAR MANDO", "EDIT GAMEPAD"));
        drawingUiRow = 12;
        ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
        print_ui_line(40, UI_TEXT("BRILLO DE PANTALLA: %d/5", "SCREEN BRIGHTNESS: %d/5"),
                      brightnessLevel);
        drawingUiRow = TOUCH_ROW_BRIGHTNESS;
        draw_touch_button_pair(UI_TEXT("BRILLO -", "BRIGHTNESS -"),
                               UI_TEXT("BRILLO +", "BRIGHTNESS +"));
        drawingUiRow = TOUCH_ROW_THEME;
        draw_touch_button_pair(themeLabel,
                               UI_TEXT("RESTABLECER", "RESET"));
        drawingUiRow = TOUCH_ROW_UI_SOUNDS;
        ui_set_text_style(UI_TEXT_COLOR, UI_PANEL_ALT);
        draw_touch_button_pair(
            newHudEnabled ? UI_TEXT("INTERFAZ: NUEVA", "INTERFACE: NEW")
                          : UI_TEXT("INTERFAZ: CLASICA", "INTERFACE: CLASSIC"),
            UI_TEXT(soundEnabled ? "SONIDOS: ON" : "SONIDOS: OFF",
                    soundEnabled ? "SOUNDS: ON" : "SOUNDS: OFF"));
        drawingUiRow = TOUCH_ROW_TUTORIAL;
        draw_touch_button_pair(UI_TEXT("TUTORIAL", "TUTORIAL"),
                               UI_TEXT("FUENTES ENTRADA", "INPUT SOURCES"));
    }

}
static void draw_input_sources_menu(void) {
    ui_draw_bottom_base();
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();
    draw_back_arrow_icon();
    const char *title = UI_TEXT("FUENTES DE ENTRADA", "INPUT SOURCES");
    const char *subtitle = UI_TEXT("Selecciona las entradas a transmitir.", "Choose inputs to transmit.");
    const int titleCharWidth = newHudEnabled ? 6 : 8;
    const int titleWidth = (int)strlen(title) * titleCharWidth;
    const int subtitleWidth = (int)strlen(subtitle) * titleCharWidth;
    ui_print_label(&bottomConsole, (320 - titleWidth) / 2, 4,
                   titleWidth, title, UI_ACCENT, UI_BACKGROUND);
    ui_print_label(&bottomConsole, (320 - subtitleWidth) / 2, 28,
                   subtitleWidth, subtitle, UI_MUTED, UI_BACKGROUND);

    if (newHudEnabled)
        ui_draw_panel(&bottomConsole, 4, 34, 312, 198, UI_PANEL, UI_BORDER);

    if (new3dsOverrideConfirmPending) {
        ui_set_text_style(UI_TEXT_COLOR, UI_BACKGROUND);
        drawingUiRow = 8;
        print_ui_wrapped(40, UI_TEXT(
            "Esta fuente de entrada no esta disponible en esta version de 3DS. Aun asi quieres activarlo?",
            "This input source is not available in this 3DS version. Do you still want to enable it?"));
        ui_draw_button(&bottomConsole, 8, 158, 148, 34,
                       UI_TEXT("CANCELAR", "CANCEL"), UI_PANEL_ALT, false);
        ui_draw_button(&bottomConsole, 164, 158, 148, 34,
                       UI_TEXT("ACTIVAR", "ENABLE"), UI_ACCENT, false);
        return;
    }

    const char *labels[] = {
        UI_TEXT("BOTONES FISICOS", "PHYSICAL BUTTONS"),
        UI_TEXT("MANDO TACTIL", "TOUCH CONTROLS"),
        UI_TEXT("NEW 3DS: C-STICK + ZL/ZR", "NEW 3DS: C-STICK + ZL/ZR"),
        UI_TEXT("SENSORES DE MOVIMIENTO", "MOTION SENSORS")
    };
    const bool available = new3ds_input_sources_available();
    const bool enabled[] = { physicalControlsEnabled, touchscreenControlsEnabled,
        available && new3dsControlsEnabled, motionSensorsEnabled };
    for (unsigned int i = 0; i < 4; ++i) {
        char row[64];
        if (i == 2 && !available)
            snprintf(row, sizeof(row), "%s", UI_TEXT("NEW 3DS: NO DISPONIBLE", "NEW 3DS: UNAVAILABLE"));
        else snprintf(row, sizeof(row), "%s: %s", labels[i], enabled[i] ? "ON" : "OFF");
        ui_draw_button(&bottomConsole, 8, 58 + (int)i * 46, 304, 30, row,
                       enabled[i] ? UI_PANEL_ALT : UI_PANEL, false);
    }
}

static void draw_stick_actions_menu(void) {
    ui_draw_bottom_base();
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();
    draw_back_arrow_icon();

    const char *title = UI_TEXT("ACCIONES DE JOYSTICK", "STICK ACTIONS");
    if (stickActionButtonMenuMode) {
        ui_print_label(&bottomConsole, 40, 4, 240,
                       UI_TEXT("ELIGE EL BOTON", "CHOOSE A BUTTON"),
                       UI_ACCENT, UI_BACKGROUND);
        for (unsigned int target = 0; target <= STICK_ACTION_NONE; ++target) {
            unsigned int row = target / 3u;
            unsigned int column = target % 3u;
            int x = 4 + (int)column * 106;
            int y = 30 + (int)row * 25;
            const char *label = target == STICK_ACTION_NONE
                ? UI_TEXT("NINGUNO", "NONE")
                : stick_action_target_label((uint8_t)target);
            ui_draw_button(&bottomConsole, x, y, 102, 22, label,
                           target == stickActions[selectedStickAction].target
                               ? UI_ACCENT : UI_PANEL_ALT,
                           target == stickActions[selectedStickAction].target);
        }
        return;
    }

    ui_print_label(&bottomConsole, (320 - (int)strlen(title) * 8) / 2, 28,
                   (int)strlen(title) * 8, title, UI_ACCENT, UI_BACKGROUND);
    if (!stickActionStickSelected) {
        ui_print_label(&bottomConsole, 8, 46, 304,
                       UI_TEXT("Elige un joystick.", "Choose a joystick."),
                       UI_MUTED, UI_BACKGROUND);
        ui_draw_button(&bottomConsole, 8, 78, 148, 44, "",
                       selectedStickAction == 0 ? UI_ACCENT : UI_PANEL_ALT,
                       selectedStickAction == 0);
        ui_draw_button(&bottomConsole, 164, 78, 148, 44, "",
                       selectedStickAction == 1 ? UI_ACCENT : UI_PANEL_ALT,
                       selectedStickAction == 1);
        const char *leftLine1 = UI_TEXT("JOYSTICK", "LEFT");
        const char *leftLine2 = UI_TEXT("IZQUIERDO", "JOYSTICK");
        const char *rightLine1 = UI_TEXT("JOYSTICK", "RIGHT");
        const char *rightLine2 = UI_TEXT("DERECHO", "JOYSTICK");
        ui_print_label(&bottomConsole,
                       8 + (148 - (int)strlen(leftLine1) * 8) / 2, 86,
                       (int)strlen(leftLine1) * 8, leftLine1,
                       UI_TEXT_COLOR, selectedStickAction == 0 ? UI_ACCENT : UI_PANEL_ALT);
        ui_print_label(&bottomConsole,
                       8 + (148 - (int)strlen(leftLine2) * 8) / 2, 102,
                       (int)strlen(leftLine2) * 8, leftLine2,
                       UI_TEXT_COLOR, selectedStickAction == 0 ? UI_ACCENT : UI_PANEL_ALT);
        ui_print_label(&bottomConsole,
                       164 + (148 - (int)strlen(rightLine1) * 8) / 2, 86,
                       (int)strlen(rightLine1) * 8, rightLine1,
                       UI_TEXT_COLOR, selectedStickAction == 1 ? UI_ACCENT : UI_PANEL_ALT);
        ui_print_label(&bottomConsole,
                       164 + (148 - (int)strlen(rightLine2) * 8) / 2, 102,
                       (int)strlen(rightLine2) * 8, rightLine2,
                       UI_TEXT_COLOR, selectedStickAction == 1 ? UI_ACCENT : UI_PANEL_ALT);
        return;
    }

    const StickActionConfig *action = &stickActions[selectedStickAction];
    ui_print_label(&bottomConsole, 8, 44, 304,
                   selectedStickAction == 0
                       ? UI_TEXT("JOYSTICK IZQUIERDO", "LEFT STICK")
                       : UI_TEXT("JOYSTICK DERECHO", "RIGHT STICK"),
                   UI_TEXT_COLOR, UI_BACKGROUND);
    char buttonLabel[48];
    const char *targetLabel = action->target == STICK_ACTION_NONE
        ? UI_TEXT("NINGUNO", "NONE")
        : stick_action_target_label(action->target);
    snprintf(buttonLabel, sizeof(buttonLabel), "%s: %s",
             UI_TEXT("BOTON", "BUTTON"), targetLabel);
    ui_draw_button(&bottomConsole, 8, 60, 304, 30, buttonLabel,
                   UI_PANEL_ALT, false);

    char thresholdLabel[48];
    snprintf(thresholdLabel, sizeof(thresholdLabel),
             UI_TEXT("RANGO DE ACTIVACION: %u%%", "ACTIVATION RANGE: %u%%"),
             (unsigned int)action->thresholdPercent);
    ui_print_label(&bottomConsole, 8, 100, 304, thresholdLabel,
                   UI_TEXT_COLOR, UI_BACKGROUND);
    ui_draw_button(&bottomConsole, 8, 118, 148, 28,
                   UI_TEXT("RANGO -", "RANGE -"), UI_PANEL_ALT, false);
    ui_draw_button(&bottomConsole, 164, 118, 148, 28,
                   UI_TEXT("RANGO +", "RANGE +"), UI_PANEL_ALT, false);
    ui_draw_button(&bottomConsole, 8, 160, 148, 28,
                   UI_TEXT("MANTENER (HOLD)", "HOLD"),
                   action->mode == STICK_ACTION_HOLD ? UI_ACCENT : UI_PANEL_ALT,
                   action->mode == STICK_ACTION_HOLD);
    ui_draw_button(&bottomConsole, 164, 160, 148, 28,
                   UI_TEXT("UN SOLO TOQUE", "ONE-SHOT PULSE"),
                   action->mode == STICK_ACTION_PULSE ? UI_ACCENT : UI_PANEL_ALT,
                   action->mode == STICK_ACTION_PULSE);
}

static void handle_stick_actions_touch(
    const touchPosition *touch,
    bool *modeChanged,
    bool *forceUiRefresh
) {
    if (!touch || !modeChanged || !forceUiRefresh) return;
    if (touch->px >= 290 && touch->px < 320 && touch->py < 24) {
        if (stickActionButtonMenuMode) {
            stickActionButtonMenuMode = false;
        } else if (stickActionStickSelected) {
            stickActionStickSelected = false;
        } else {
            stickActionsMenuMode = false;
        }
        *modeChanged = true;
        *forceUiRefresh = true;
        return;
    }

    if (stickActionButtonMenuMode) {
        if (touch->py >= 30 && touch->py < 230 && touch->px < 320) {
            unsigned int row = (touch->py - 30u) / 25u;
            unsigned int column = touch->px / 106u;
            unsigned int target = row * 3u + column;
            if (column < 3u && target <= STICK_ACTION_NONE) {
                StickActionConfig *action = &stickActions[selectedStickAction];
                action->target = (uint8_t)target;
                stick_action_reset_runtime(&stickActionRuntime[selectedStickAction]);
                (void)save_stick_actions();
                stickActionButtonMenuMode = false;
                *modeChanged = true;
                *forceUiRefresh = true;
            }
        }
        return;
    }

    if (!stickActionStickSelected) {
        if (touch->px >= 8 && touch->px < 312 &&
            touch->py >= 78 && touch->py < 118) {
            selectedStickAction = touch->px < 160 ? 0u : 1u;
            stickActionStickSelected = true;
            *modeChanged = true;
            *forceUiRefresh = true;
        }
        return;
    }

    if (touch->py >= 60 && touch->py < 90 && touch->px >= 8 && touch->px < 312) {
        stickActionButtonMenuMode = true;
        *modeChanged = true;
        *forceUiRefresh = true;
    } else if (touch->py >= 118 && touch->py < 146) {
        StickActionConfig *action = &stickActions[selectedStickAction];
        if (touch->px < 160) {
            action->thresholdPercent = (uint8_t)(action->thresholdPercent > 5u
                ? action->thresholdPercent - 5u : 5u);
        } else if (touch->px < 312) {
            action->thresholdPercent = (uint8_t)(action->thresholdPercent < 100u
                ? action->thresholdPercent + 5u : 100u);
        } else {
            return;
        }
        stick_action_reset_runtime(&stickActionRuntime[selectedStickAction]);
        (void)save_stick_actions();
        *forceUiRefresh = true;
    } else if (touch->py >= 160 && touch->py < 188) {
        if (touch->px < 160) {
            stickActions[selectedStickAction].mode = STICK_ACTION_HOLD;
        } else if (touch->px < 312) {
            stickActions[selectedStickAction].mode = STICK_ACTION_PULSE;
        } else {
            return;
        }
        stick_action_reset_runtime(&stickActionRuntime[selectedStickAction]);
        (void)save_stick_actions();
        *forceUiRefresh = true;
    }
}

static const char *touch_control_label(const TouchLayoutControl *control) {
    if (!control) return "?";

    switch (control->id) {
        case TOUCH_CONTROL_RIGHT_STICK: return "R-STICK";
        case TOUCH_CONTROL_L2: return control->mode == TOUCH_TRIGGER_DIGITAL ? "L2-D" : "L2-A";
        case TOUCH_CONTROL_R2: return control->mode == TOUCH_TRIGGER_DIGITAL ? "R2-D" : "R2-A";
        case TOUCH_CONTROL_L3: return "L3";
        case TOUCH_CONTROL_R3: return "R3";
        case TOUCH_CONTROL_L: return "L";
        case TOUCH_CONTROL_R: return "R";
        case TOUCH_CONTROL_MACRO1: return "M1";
        case TOUCH_CONTROL_MACRO2: return "M2";
        case TOUCH_CONTROL_MACRO3: return "M3";
        case TOUCH_CONTROL_MACRO4: return "M4";
        case TOUCH_CONTROL_HOME: return "HOME";
        case TOUCH_CONTROL_TOUCHPAD: return "MOUSE";
        case TOUCH_CONTROL_INPUT_SOURCES: return "INPUTS";
        default: return "?";
    }
}

static UiColor touch_control_color(const TouchLayoutControl *control) {
    if (!control) return UI_PANEL_ALT;
    switch (control->id) {
        case TOUCH_CONTROL_RIGHT_STICK:
            return ui_blend_color(UI_PANEL, UI_ACCENT, 42);
        case TOUCH_CONTROL_L2:
        case TOUCH_CONTROL_R2:
            return ui_blend_color(UI_PANEL, UI_GOOD, 32);
        case TOUCH_CONTROL_L3:
        case TOUCH_CONTROL_R3:
            return ui_blend_color(UI_PANEL, UI_ACCENT, 22);
        case TOUCH_CONTROL_L:
        case TOUCH_CONTROL_R:
            return ui_blend_color(UI_PANEL, UI_ACCENT, 34);
        default:
            return ui_blend_color(UI_PANEL, UI_ACCENT, 28);
    }
}

static UiColor touch_control_pressed_color(UiColor base, uint8_t intensity) {
    const unsigned int darkening = ((unsigned int)intensity * 48u + 127u) / 255u;
    return ui_blend_color(base, UI_BACKGROUND, darkening);
}

static uint8_t touch_control_feedback_level(const TouchLayoutControl *control,
                                            const ControllerFrameState *state) {
    if (!control || !state) return 0;
    switch (control->id) {
        case TOUCH_CONTROL_L2:
            return (state->flags & (1u << 1)) && (state->flags & (1u << 3))
                ? 255u : state->leftTrigger;
        case TOUCH_CONTROL_R2:
            return (state->flags & (1u << 2)) && (state->flags & (1u << 4))
                ? 255u : state->rightTrigger;
        case TOUCH_CONTROL_L3:
            return (state->buttons & (1u << 12)) ? 255u : 0u;
        case TOUCH_CONTROL_R3:
            return (state->buttons & (1u << 13)) ? 255u : 0u;
        case TOUCH_CONTROL_L:
            return (state->buttons & (1u << 4)) ? 255u : 0u;
        case TOUCH_CONTROL_R:
            return (state->buttons & (1u << 5)) ? 255u : 0u;
        case TOUCH_CONTROL_MACRO1:
        case TOUCH_CONTROL_MACRO2:
        case TOUCH_CONTROL_MACRO3:
        case TOUCH_CONTROL_MACRO4: {
            const unsigned int bit = 14u + (unsigned int)(control->id - TOUCH_CONTROL_MACRO1);
            return (state->buttons & (1u << bit)) ? 255u : 0u;
        }
        case TOUCH_CONTROL_HOME:
            return (state->buttons & (1u << 18)) ? 255u : 0u;
        default:
            return 0;
    }
}

static uint8_t touch_control_feedback_key(const TouchLayoutControl *control,
                                          const ControllerFrameState *state) {
    if (!control || !state) return 0;
    if (control->id == TOUCH_CONTROL_TOUCHPAD) {
        const bool left = (state->touchpadFlags & ((1u << 1) | (1u << 3))) != 0;
        const bool right = (state->touchpadFlags & ((1u << 2) | (1u << 4))) != 0;
        return (uint8_t)((left ? 1u : 0u) | (right ? 2u : 0u));
    }
    return touch_control_feedback_level(control, state);
}

static bool editor_control_contains(const TouchLayoutControl *control,
                                    const touchPosition *touch) {
    if (!control || !touch || !control->visible) return false;
    float left = (float)control->x * UI_CELL_SIZE;
    float top = (float)control->y * UI_CELL_SIZE;
    float width = (float)control->w * UI_CELL_SIZE;
    float height = (float)control->h * UI_CELL_SIZE;
    if (control->id == TOUCH_CONTROL_RIGHT_STICK) {
        float radius = fminf(width, height) * 0.5f;
        float dx = (float)touch->px - (left + width * 0.5f);
        float dy = (float)touch->py - (top + height * 0.5f);
        return dx * dx + dy * dy <= radius * radius;
    }
    return touch->px >= left && touch->px < left + width &&
           touch->py >= top && touch->py < top + height;
}

static int editor_pick_control(const touchPosition *touch) {
    if (!touch) return -1;
    for (int i = TOUCH_LAYOUT_CONTROL_COUNT - 1; i >= 0; --i) {
        if (editor_control_contains(&touchLayout.controls[i], touch)) return i;
    }
    return -1;
}

static void draw_layout_control(const TouchLayoutControl *control, bool selected,
                                const ControllerFrameState *state) {
    if (!control || !control->visible || control->w < 2 || control->h < 2) return;

    int x = (int)control->x * UI_CELL_SIZE;
    int y = (int)control->y * UI_CELL_SIZE;
    int width = (int)control->w * UI_CELL_SIZE;
    int height = (int)control->h * UI_CELL_SIZE;
    UiColor fill = touch_control_color(control);
    if (control->hold && control->id != TOUCH_CONTROL_RIGHT_STICK &&
        control->id != TOUCH_CONTROL_TOUCHPAD &&
        control->id != TOUCH_CONTROL_INPUT_SOURCES) {
        UiColor complement = { (uint8_t)(255u - UI_ACCENT.r),
                               (uint8_t)(255u - UI_ACCENT.g),
                               (uint8_t)(255u - UI_ACCENT.b) };
        fill = ui_blend_color(UI_PANEL, complement, 65);
    }
    if (control->id != TOUCH_CONTROL_RIGHT_STICK &&
        control->id != TOUCH_CONTROL_TOUCHPAD && state) {
        fill = touch_control_pressed_color(fill, touch_control_feedback_level(control, state));
    }
    UiColor border = selected ? UI_ACCENT : UI_BORDER;

    if (control->id == TOUCH_CONTROL_RIGHT_STICK) {
        int radius = (width < height ? width : height) / 2 - 2;
        int centerX = x + width / 2;
        int centerY = y + height / 2;
        int knobRadius = radius / 3;
        if (knobRadius < 6) knobRadius = 6;
        int knobX = centerX;
        int knobY = centerY;
        if (controllerMode && renderedRightStickActive) {
            int travel = radius - knobRadius - 4;
            if (travel < 1) travel = 1;
            knobX += ((int)renderedRightStickX * travel) / 156;
            knobY -= ((int)renderedRightStickY * travel) / 156;
        }

        ui_draw_circle(&bottomConsole, centerX, centerY, radius, UI_PANEL_ALT, border);
        ui_draw_circle(&bottomConsole, centerX, centerY, radius - 4,
                       UI_PANEL, ui_blend_color(UI_MUTED, UI_PANEL, 35));
        ui_fill_rect(&bottomConsole, centerX - 1, centerY - radius + 7,
                     2, radius * 2 - 14, ui_blend_color(UI_MUTED, UI_PANEL, 55));
        ui_fill_rect(&bottomConsole, centerX - radius + 7, centerY - 1,
                     radius * 2 - 14, 2, ui_blend_color(UI_MUTED, UI_PANEL, 55));
        /* La perilla sigue el dedo; RS permanece centrado en el joystick. */
        ui_draw_circle(&bottomConsole, knobX, knobY, knobRadius,
                       UI_ACCENT, UI_TEXT_COLOR);
        ui_print_label(&bottomConsole, centerX - 8, centerY - 4, 16,
                       "RS", UI_TEXT_COLOR, UI_ACCENT);
        ui_fill_rect(&bottomConsole, centerX - 1, centerY - radius + 4, 2, 2, UI_TEXT_COLOR);
        ui_fill_rect(&bottomConsole, centerX - 1, centerY + radius - 6, 2, 2, UI_TEXT_COLOR);
        ui_fill_rect(&bottomConsole, centerX - radius + 4, centerY - 1, 2, 2, UI_TEXT_COLOR);
        ui_fill_rect(&bottomConsole, centerX + radius - 6, centerY - 1, 2, 2, UI_TEXT_COLOR);
    } else if (control->id == TOUCH_CONTROL_INPUT_SOURCES) {
        ui_draw_button(&bottomConsole, x + 1, y + 1, width - 2, height - 2,
                       "", fill, selected);
        const int cx = x + width / 2;
        const int cy = y + height / 2;
        const UiColor glyph = UI_TEXT_COLOR;
        /* Three incoming sources converging on one output node. */
        ui_fill_rect(&bottomConsole, cx - 1, cy - 1, 2, 2, glyph);
        ui_fill_rect(&bottomConsole, x + 12, cy - 1, width - 24, 2, glyph);
        ui_fill_rect(&bottomConsole, x + 12, y + 8, 2, cy - (y + 8), glyph);
        ui_fill_rect(&bottomConsole, x + width - 14, y + 8, 2, cy - (y + 8), glyph);
        ui_fill_rect(&bottomConsole, cx - 1, cy + 1, 2, 5, glyph);
        ui_draw_circle(&bottomConsole, x + 13, y + 8, 3, UI_ACCENT, glyph);
        ui_draw_circle(&bottomConsole, x + width - 13, y + 8, 3, UI_ACCENT, glyph);
        ui_draw_circle(&bottomConsole, cx, cy + 7, 3, UI_ACCENT, glyph);
    } else if (control->id == TOUCH_CONTROL_TOUCHPAD) {
        int stripHeight = height / 5;
        if (stripHeight < 12) stripHeight = 12;
        if (stripHeight > height / 2) stripHeight = height / 2;
        UiColor mainArea = (control->mode & 1u) ? UI_PANEL_ALT : UI_PANEL;
        if (state && (state->touchpadFlags & ((1u << 1) | (1u << 3))))
            mainArea = touch_control_pressed_color(mainArea, 255u);
        const UiColor mainText = (control->mode & 1u) ? UI_TEXT_COLOR : UI_MUTED;
        ui_draw_panel(&bottomConsole, x + 1, y + 1, width - 2, height - stripHeight, mainArea, border);
        const char *mainLabel = UI_TEXT("RATON", "MOUSE");
        const int mainLabelWidth = (int)strlen(mainLabel) * 8;
        const int mainLabelX = x + 3 + ((width - 6) - mainLabelWidth) / 2;
        ui_print_label(&bottomConsole, mainLabelX, y + (height - stripHeight) / 2 - 4,
                       width - 6 - (mainLabelX - (x + 3)), mainLabel, mainText, mainArea);
        UiColor strip = (control->mode & 2u) ? UI_ACCENT : UI_PANEL;
        if (state && (state->touchpadFlags & ((1u << 2) | (1u << 4))))
            strip = touch_control_pressed_color(strip, 255u);
        const UiColor stripText = (control->mode & 2u) ? UI_TEXT_COLOR : UI_MUTED;
        ui_draw_panel(&bottomConsole, x + 1, y + height - stripHeight, width - 2, stripHeight - 1, strip, border);
        const char *stripLabel = UI_TEXT("DER.", "RIGHT");
        const int stripLabelWidth = (int)strlen(stripLabel) * 8;
        const int stripLabelX = x + 3 + ((width - 6) - stripLabelWidth) / 2;
        ui_print_label(&bottomConsole, stripLabelX,
                       y + height - stripHeight + (stripHeight - 8) / 2,
                       width - 6 - (stripLabelX - (x + 3)), stripLabel, stripText, strip);
    } else {
        ui_draw_button(&bottomConsole, x + 1, y + 1, width - 2, height - 2,
                       touch_control_label(control), fill, selected);
    }
}

static void draw_right_stick_region(void) {
    const TouchLayoutControl *control = &touchLayout.controls[TOUCH_CONTROL_RIGHT_STICK];
    if (!control->visible || control->w < 2 || control->h < 2) return;

    int x = (int)control->x * UI_CELL_SIZE;
    int y = (int)control->y * UI_CELL_SIZE;
    int width = (int)control->w * UI_CELL_SIZE;
    int height = (int)control->h * UI_CELL_SIZE;
    ui_fill_rect(&bottomConsole, x, y, width, height, UI_BACKGROUND);
    draw_layout_control(control, false, NULL);
}

static void draw_screen_power_icon(void) {
    bool anyScreenOff = topScreenOff || bottomScreenOff;
    ui_draw_panel(&bottomConsole, 4, 0, 28, 24, UI_PANEL_ALT,
                  anyScreenOff ? UI_WARNING : UI_ACCENT);
    ui_draw_panel(&bottomConsole, 10, 6, 16, 8, UI_PANEL,
                  anyScreenOff ? UI_WARNING : UI_ACCENT);
    ui_fill_rect(&bottomConsole, 16, 14, 4, 2, UI_TEXT_COLOR);
    ui_fill_rect(&bottomConsole, 13, 16, 10, 1, UI_TEXT_COLOR);
    if (anyScreenOff) {
        ui_fill_rect(&bottomConsole, 12, 7, 2, 2, UI_WARNING);
        ui_fill_rect(&bottomConsole, 14, 9, 2, 2, UI_WARNING);
        ui_fill_rect(&bottomConsole, 16, 11, 2, 2, UI_WARNING);
        ui_fill_rect(&bottomConsole, 18, 13, 2, 2, UI_WARNING);
    }
}

#define LAYOUT_EDITOR_FIRST_ROW 3
#define LAYOUT_EDITOR_ITEM_HEIGHT 4
#define LAYOUT_EDITOR_ITEM_WIDTH 18
#define LAYOUT_EDITOR_LEFT_COLUMN 1
#define LAYOUT_EDITOR_RIGHT_COLUMN 21
#define LAYOUT_EDITOR_W_ROW 8
#define LAYOUT_EDITOR_H_ROW 12
#define LAYOUT_EDITOR_ACTION_ROW 16
#define LAYOUT_EDITOR_HOLD_ROW 20
#define MACRO_EDITOR_FIRST_ROW 6

static const uint32_t macroButtonBits[12] = {
    1u << 0, 1u << 1, 1u << 2, 1u << 3,
    1u << 4, 1u << 5, 1u << 6, 1u << 7,
    1u << 8, 1u << 9, 1u << 10, 1u << 11
};
static const char *macroButtonNames[12] = {
    "A", "B", "X", "Y", "L", "R",
    "START", "SELECT", "UP", "DOWN", "LEFT", "RIGHT"
};

static void draw_editor_item(int x, int y, const char *label) {
    int pixelX = x * UI_CELL_SIZE;
    int pixelY = y * UI_CELL_SIZE;
    ui_draw_button(&bottomConsole, pixelX + 1, pixelY + 1,
                   LAYOUT_EDITOR_ITEM_WIDTH * UI_CELL_SIZE - 2,
                   LAYOUT_EDITOR_ITEM_HEIGHT * UI_CELL_SIZE - 2,
                   label, UI_PANEL_ALT, false);
}

static void draw_macro_item(int x, int y, uint32_t mask, unsigned int keyIndex) {
    char label[32];
    snprintf(label, sizeof(label), "[%c] %s",
             (mask & macroButtonBits[keyIndex]) ? 'X' : ' ',
             macroButtonNames[keyIndex]);
    draw_editor_item(x, y, label);
}

static bool editor_back_touched(const touchPosition *touch) {
    return touch && touch->px >= 288 && touch->px < 320 &&
           touch->py < 24;
}

static bool editor_recover_touched(const touchPosition *touch) {
    return touch && touch->px >= 36 && touch->px < 64 && touch->py < 24;
}

static void draw_dimension_control_row(unsigned int firstRow,
                                       const char *label,
                                       unsigned int value) {
    int y = ((int)firstRow - 1) * UI_CELL_SIZE + 2;
    char valueLabel[32];
    snprintf(valueLabel, sizeof(valueLabel), "%s %02u", label, value);
    ui_draw_button(&bottomConsole, 8, y, 56, 28, "-", UI_PANEL_ALT, false);
    ui_draw_button(&bottomConsole, 72, y, 176, 28,
                   valueLabel, UI_PANEL, false);
    ui_draw_button(&bottomConsole, 256, y, 56, 28, "+", UI_PANEL_ALT, false);
}

static int editor_dimension_delta(const touchPosition *touch,
                                  unsigned int firstRow) {
    if (!touch || !touch_in_rows(touch->py, firstRow, 4)) return 0;
    if (touch->px >= 8 && touch->px < 64) return -1;
    if (touch->px >= 256 && touch->px < 312) return 1;
    return 0;
}

static int editor_hidden_pick(const touchPosition *touch) {
    if (!touch || touch->py < 36 || touch->px >= 312 || touch->px < 8) return -1;
    unsigned int row = (touch->py - 36u) / 32u;
    if (row >= 6) return -1;
    unsigned int column = touch->px < 160 ? 0u : 1u;
    unsigned int target = row * 2u + column;
    unsigned int hiddenIndex = 0;
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        if (touchLayout.controls[i].visible) continue;
        if (hiddenIndex++ == target) {
            int x = column == 0 ? 8 : 164;
            int y = 36 + (int)row * 32;
            if ((int)touch->px >= x && (int)touch->px < x + 148 &&
                (int)touch->py >= y && (int)touch->py < y + 28) {
                return (int)i;
            }
            return -1;
        }
    }
    return -1;
}



static bool editor_macro_pick(const touchPosition *touch, unsigned int *keyIndex) {
    if (!touch || !keyIndex) return false;
    unsigned int gridX = touch->px / UI_CELL_SIZE;
    unsigned int gridY = touch->py / UI_CELL_SIZE;
    if (gridY < MACRO_EDITOR_FIRST_ROW) return false;
    unsigned int row = (gridY - MACRO_EDITOR_FIRST_ROW) / LAYOUT_EDITOR_ITEM_HEIGHT;
    if (row >= 6) return false;
    if (gridX >= LAYOUT_EDITOR_LEFT_COLUMN &&
        gridX < LAYOUT_EDITOR_LEFT_COLUMN + LAYOUT_EDITOR_ITEM_WIDTH) {
        *keyIndex = row;
        return true;
    }
    if (gridX >= LAYOUT_EDITOR_RIGHT_COLUMN &&
        gridX < LAYOUT_EDITOR_RIGHT_COLUMN + LAYOUT_EDITOR_ITEM_WIDTH) {
        *keyIndex = row + 6;
        return *keyIndex < 12;
    }
    return false;
}

static bool editor_rectangles_overlap(const TouchLayoutControl *a,
                                      const TouchLayoutControl *b) {
    return (unsigned int)a->x < (unsigned int)b->x + b->w &&
           (unsigned int)b->x < (unsigned int)a->x + a->w &&
           (unsigned int)a->y < (unsigned int)b->y + b->h &&
           (unsigned int)b->y < (unsigned int)a->y + a->h;
}

static bool editor_candidate_fits(unsigned int index,
                                  const TouchLayoutControl *candidate) {
    if (!candidate->visible) return true;
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        const TouchLayoutControl *other = &touchLayout.controls[i];
        if (i == index || !other->visible) continue;
        if (editor_rectangles_overlap(candidate, other)) return false;
    }
    return true;
}

static void editor_save_layout(void) {
    if (touch_layout_save(&touchLayout, TOUCH_LAYOUT_FILE)) {
        layoutEditorStatus[0] = '\0';
    } else {
        snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                 UI_TEXT("Error al guardar en SD.", "Could not save to SD card."));
    }
}



static void editor_resize_selected(int dw, int dh) {
    if (selectedLayoutControl >= TOUCH_LAYOUT_CONTROL_COUNT) return;
    TouchLayoutControl candidate = touchLayout.controls[selectedLayoutControl];
    bool isStick = candidate.id == TOUCH_CONTROL_RIGHT_STICK;
    int stickDelta = dw != 0 ? dw : dh * 2; /* Radio +/- equivale a un paso radial completo. */
    int nextW = (int)candidate.w + (isStick ? stickDelta : dw);
    int nextH = isStick ? nextW : (int)candidate.h + dh;
    if (nextW < (isStick ? 6 : 2) || nextH < (isStick ? 6 : 2) ||
        (int)candidate.x + nextW > TOUCH_LAYOUT_COLUMNS ||
        (int)candidate.y + nextH > TOUCH_LAYOUT_ROWS) {
        snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                 UI_TEXT("Tamano fuera de limites.", "Size outside screen bounds."));
        return;
    }
    candidate.w = (uint8_t)nextW;
    candidate.h = (uint8_t)nextH;
    if (!editor_candidate_fits(selectedLayoutControl, &candidate)) {
        snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                 UI_TEXT("Evita superponer controles.", "Controls cannot overlap."));
        return;
    }
    touchLayout.controls[selectedLayoutControl] = candidate;
    editor_save_layout();
}

static void editor_toggle_visibility(void) {
    TouchLayoutControl candidate = touchLayout.controls[selectedLayoutControl];
    candidate.visible = candidate.visible ? 0 : 1;
    if (!editor_candidate_fits(selectedLayoutControl, &candidate)) {
        snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                 UI_TEXT("Sin espacio libre.", "No free space."));
        return;
    }
    touchLayout.controls[selectedLayoutControl] = candidate;
    editor_save_layout();
}

static bool editor_restore_hidden(unsigned int index) {
    if (index >= TOUCH_LAYOUT_CONTROL_COUNT) return false;
    TouchLayoutControl candidate = touchLayout.controls[index];
    if (candidate.visible) return false;
    candidate.visible = 1;

    /* La fila superior queda reservada para los iconos de navegacion. */
    if (candidate.y < 2 || !editor_candidate_fits(index, &candidate)) {
        bool placed = false;
        for (unsigned int y = 2; y + candidate.h <= TOUCH_LAYOUT_ROWS && !placed; ++y) {
            for (unsigned int x = 0; x + candidate.w <= TOUCH_LAYOUT_COLUMNS; ++x) {
                candidate.x = (uint8_t)x;
                candidate.y = (uint8_t)y;
                if (editor_candidate_fits(index, &candidate)) {
                    placed = true;
                    break;
                }
            }
        }
        if (!placed) {
            snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                     UI_TEXT("Sin espacio para recuperarlo.", "Not enough room to restore."));
            return false;
        }
    }

    touchLayout.controls[index] = candidate;
    editor_save_layout();
    if (!layoutEditorStatus[0]) {
        snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                 UI_TEXT("Control recuperado.", "Control restored."));
    }
    return true;
}

static void editor_toggle_trigger_mode(void) {
    TouchLayoutControl *control = &touchLayout.controls[selectedLayoutControl];
    if (control->id != TOUCH_CONTROL_L2 && control->id != TOUCH_CONTROL_R2) return;
    control->mode = control->mode == TOUCH_TRIGGER_ANALOG
        ? TOUCH_TRIGGER_DIGITAL : TOUCH_TRIGGER_ANALOG;
    editor_save_layout();
}

static const char *physical_button_label(unsigned int source) {
    switch (source) {
        case 8: return UI_TEXT("ARRIBA", "UP");
        case 9: return UI_TEXT("ABAJO", "DOWN");
        case 10: return UI_TEXT("IZQUIERDA", "LEFT");
        case 11: return UI_TEXT("DERECHA", "RIGHT");
        default:
            return source < PHYSICAL_REMAP_COUNT
                ? physicalButtonNames[source] : "?";
    }
}

static void draw_physical_remap_menu(void) {
    ui_draw_bottom_base();
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();
    draw_back_arrow_icon();

    if (!remapChoosingTarget) {
        ui_print_label(&bottomConsole, 56, 4, 208,
                       UI_TEXT("REMAPEO FISICO", "PHYSICAL REMAPPING"),
                       UI_ACCENT, UI_BACKGROUND);
        const unsigned int visibleCount =
            (new3ds_input_sources_available() && new3dsControlsEnabled)
                ? PHYSICAL_REMAP_COUNT : 12u;
        for (unsigned int source = 0; source < visibleCount; ++source) {
            unsigned int row = source / 2u;
            unsigned int column = source % 2u;
            int x = column == 0 ? 8 : 164;
            int y = 34 + (int)row * 28;
            char label[48];
            snprintf(label, sizeof(label), "%s -> %s",
                     physical_button_label(source),
                     remapTargetNames[physicalRemap[source]]);
            const bool selected = source == remapSelectedPhysical;
            ui_draw_button(&bottomConsole, x, y, 148, 26, label,
                           selected ? UI_ACCENT : UI_PANEL_ALT, selected);
        }
        return;
    }

    char heading[48];
    snprintf(heading, sizeof(heading), "%s -> %s",
             physical_button_label(remapSelectedPhysical),
             remapTargetNames[physicalRemap[remapSelectedPhysical]]);
    ui_print_label(&bottomConsole, 40, 4, 240, heading, UI_ACCENT, UI_BACKGROUND);

    for (unsigned int target = 0; target < REMAP_TARGET_COUNT; ++target) {
        unsigned int row = target / 3u;
        unsigned int column = target % 3u;
        int x = 4 + (int)column * 106;
        int y = 30 + (int)row * 27;
        char label[28];
        snprintf(label, sizeof(label), "%s%s",
                 target == physicalRemap[remapSelectedPhysical] ? "> " : "",
                 remapTargetNames[target]);
        ui_draw_button(&bottomConsole, x, y, 102, 24, label,
                       target == physicalRemap[remapSelectedPhysical]
                           ? UI_ACCENT : UI_PANEL_ALT,
                       target == physicalRemap[remapSelectedPhysical]);
    }
}

static void handle_physical_remap_touch(
    const touchPosition *touch,
    bool *modeChanged,
    bool *forceUiRefresh
) {
    if (!touch || !modeChanged || !forceUiRefresh) return;
    if (touch->px >= 290 && touch->px < 320 && touch->py < 24) {
        if (remapChoosingTarget) remapChoosingTarget = false;
        else physicalRemapMenuMode = false;
        *modeChanged = true;
        *forceUiRefresh = true;
        return;
    }

    if (!remapChoosingTarget) {
        if (touch->py >= 34 && touch->py < 230) {
            unsigned int row = (touch->py - 34u) / 28u;
            unsigned int column = touch->px < 160 ? 0u : 1u;
            const unsigned int buttonLeft = column == 0u ? 8u : 164u;
            const unsigned int buttonTop = 34u + row * 28u;
            const unsigned int visibleCount =
                (new3ds_input_sources_available() && new3dsControlsEnabled)
                    ? PHYSICAL_REMAP_COUNT : 12u;
            const unsigned int source = row * 2u + column;
            if (touch->px >= buttonLeft && touch->px < buttonLeft + 148u &&
                touch->py >= buttonTop && touch->py < buttonTop + 26u &&
                source < visibleCount) {
                remapSelectedPhysical = source;
                remapChoosingTarget = true;
                *modeChanged = true;
                *forceUiRefresh = true;
            }
        }
        return;
    }

    if (touch->py >= 30 && touch->py < 219 &&
        touch->px >= 4 && touch->px < 318) {
        const unsigned int row = (touch->py - 30u) / 27u;
        const unsigned int column = touch->px / 106u;
        if (column < 3u) {
            const unsigned int target = row * 3u + column;
            const unsigned int buttonLeft = 4u + column * 106u;
            const unsigned int buttonTop = 30u + row * 27u;
            if (target < REMAP_TARGET_COUNT &&
                touch->px >= buttonLeft && touch->px < buttonLeft + 102u &&
                touch->py >= buttonTop && touch->py < buttonTop + 24u) {
                physicalRemap[remapSelectedPhysical] = (uint8_t)target;
                (void)save_physical_remap();
                remapChoosingTarget = false;
                *modeChanged = true;
                *forceUiRefresh = true;
            }
        }
    }
}

static void draw_layout_template_menu(void) {
    ui_draw_bottom_base();
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();
    draw_back_arrow_icon();
    ui_print_label(&bottomConsole, 72, 4, 176,
                   UI_TEXT("PLANTILLAS DE MANDO", "GAMEPAD TEMPLATES"),
                   UI_ACCENT, UI_BACKGROUND);

    for (unsigned int slot = 0; slot < TOUCH_LAYOUT_TEMPLATE_COUNT; ++slot) {
        unsigned int column = slot % 2u;
        unsigned int row = slot / 2u;
        int x = column == 0 ? 8 : 164;
        int y = 38 + (int)row * 54;
        char label[56];
        if (touchLayout.templateOccupied[slot]) {
            snprintf(label, sizeof(label), "%c%u: %.22s",
                     slot == selectedTemplateSlot ? '>' : ' ',
                     slot + 1u, touchLayout.templateNames[slot]);
        } else {
            snprintf(label, sizeof(label), "%c%u: %s",
                     slot == selectedTemplateSlot ? '>' : ' ',
                     slot + 1u, UI_TEXT("VACIA", "EMPTY"));
        }
        ui_draw_button(&bottomConsole, x, y, 148, 44, label,
                       slot == selectedTemplateSlot ? UI_ACCENT : UI_PANEL_ALT, false);
    }

    ui_draw_button(&bottomConsole, 8, 154, 148, 34,
                   UI_TEXT("GUARDAR", "SAVE"), UI_PANEL_ALT, false);
    ui_draw_button(&bottomConsole, 164, 154, 148, 34,
                   UI_TEXT("CARGAR", "LOAD"),
                   touchLayout.templateOccupied[selectedTemplateSlot]
                       ? UI_PANEL_ALT : UI_PANEL, false);
}

static bool prompt_template_name(char *name, size_t nameSize) {
    SwkbdState keyboard;
    swkbdInit(&keyboard, SWKBD_TYPE_NORMAL, 2, TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH - 1);
    swkbdSetFeatures(&keyboard, SWKBD_DARKEN_TOP_SCREEN | SWKBD_FIXED_WIDTH);
    swkbdSetValidation(&keyboard, SWKBD_NOTEMPTY, 0, 0);
    swkbdSetHintText(&keyboard, UI_TEXT("Nombre de plantilla", "Template name"));
    swkbdSetInitialText(&keyboard, name);
    SwkbdButton button = swkbdInputText(&keyboard, name, nameSize);
    invalidate_ui_cache();
    return button == SWKBD_BUTTON_RIGHT && name[0] != '\0';
}

static void handle_template_menu_touch(
    const touchPosition *touch,
    bool *modeChanged,
    bool *forceUiRefresh
) {
    if (!touch || !modeChanged || !forceUiRefresh) return;
    if (editor_back_touched(touch)) {
        layoutTemplateMenuMode = false;
        *modeChanged = true;
        *forceUiRefresh = true;
        return;
    }

    if (touch->py >= 38 && touch->py < 136) {
        unsigned int row = (touch->py - 38u) / 54u;
        unsigned int column = touch->px < 160 ? 0u : 1u;
        selectedTemplateSlot = row * 2u + column;
        if (selectedTemplateSlot < TOUCH_LAYOUT_TEMPLATE_COUNT) {
            *forceUiRefresh = true;
        }
        return;
    }

    if (touch->py >= 154 && touch->py < 188) {
        if (touch->px < 160) {
            char name[TOUCH_LAYOUT_TEMPLATE_NAME_LENGTH] = "";
            if (touchLayout.templateOccupied[selectedTemplateSlot]) {
                snprintf(name, sizeof(name), "%s",
                         touchLayout.templateNames[selectedTemplateSlot]);
            } else {
                snprintf(name, sizeof(name), "%s",
                         UI_TEXT("Mi plantilla", "My template"));
            }
            if (prompt_template_name(name, sizeof(name)) &&
                touch_layout_save_template(&touchLayout, selectedTemplateSlot, name)) {
                editor_save_layout();
                snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                         UI_TEXT("Plantilla guardada.", "Template saved."));
            }
        } else if (touchLayout.templateOccupied[selectedTemplateSlot]) {
            (void)touch_layout_select_template(&touchLayout, selectedTemplateSlot);
            layoutTemplateMenuMode = false;
            editor_save_layout();
            snprintf(layoutEditorStatus, sizeof(layoutEditorStatus), "%s",
                     UI_TEXT("Plantilla cargada.", "Template loaded."));
        }
        *forceUiRefresh = true;
        *modeChanged = true;
        return;
    }
}

static void draw_layout_editor_list(void) {
    ui_draw_bottom_base();
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();
    draw_restore_icon();
    draw_back_arrow_icon();
    draw_templates_icon();
    draw_physical_remap_icon();
    draw_stick_actions_icon();
    draw_editor_mode_icon();
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        draw_layout_control(&touchLayout.controls[i],
                            layoutEditorDragActive && i == selectedLayoutControl, NULL);
    }
}

static void draw_layout_hidden_list(void) {
    ui_draw_bottom_base();
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    draw_screen_power_icon();
    ui_print_label(&bottomConsole, 40, 4, 240,
                   UI_TEXT("CONTROLES ELIMINADOS", "REMOVED CONTROLS"),
                   UI_ACCENT, UI_BACKGROUND);
    draw_back_arrow_icon();

    unsigned int hiddenCount = 0;
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        const TouchLayoutControl *control = &touchLayout.controls[i];
        if (control->visible) continue;
        unsigned int row = hiddenCount / 2u;
        unsigned int column = hiddenCount % 2u;
        int x = column == 0 ? 8 : 164;
        int y = 36 + (int)row * 32;
        char label[32];
        snprintf(label, sizeof(label), UI_TEXT("AGREGAR %s", "ADD %s"),
                 touch_control_label(control));
        ui_draw_button(&bottomConsole, x, y, 148, 28,
                       label, UI_PANEL_ALT, false);
        hiddenCount++;
    }

    if (hiddenCount == 0) {
        ui_print_label(&bottomConsole, 12, 48, 296,
                       UI_TEXT("No hay botones eliminados.",
                               "No removed buttons."),
                       UI_MUTED, UI_BACKGROUND);
    }
    if (layoutEditorStatus[0]) {
        ui_print_label(&bottomConsole, 8, 228, 280,
                       layoutEditorStatus, UI_WARNING, UI_BACKGROUND);
    }
}

static bool editor_control_supports_hold(const TouchLayoutControl *control) {
    if (!control || control->id == TOUCH_CONTROL_RIGHT_STICK ||
        control->id == TOUCH_CONTROL_TOUCHPAD ||
        control->id == TOUCH_CONTROL_INPUT_SOURCES) return false;
    if ((control->id == TOUCH_CONTROL_L2 || control->id == TOUCH_CONTROL_R2) &&
        control->mode != TOUCH_TRIGGER_DIGITAL) return false;
    return true;
}

static void draw_layout_editor_detail(void) {
    if (selectedLayoutControl >= TOUCH_LAYOUT_CONTROL_COUNT) return;
    TouchLayoutControl *control = &touchLayout.controls[selectedLayoutControl];
    bool isStick = control->id == TOUCH_CONTROL_RIGHT_STICK;
    char visibilityLabel[32];
    snprintf(visibilityLabel, sizeof(visibilityLabel),
             control->visible ? UI_TEXT("ELIMINAR %s", "REMOVE %s")
                              : UI_TEXT("AGREGAR %s", "ADD %s"),
             touch_control_label(control));
    ui_draw_bottom_base();
    draw_screen_power_icon();
    draw_back_arrow_icon();

    ui_print_label(&bottomConsole, 8, 28, 200, touch_control_label(control),
                   UI_TEXT_COLOR, UI_BACKGROUND);
    ui_print_label(&bottomConsole, 8, 40, 280,
                   UI_TEXT("MOVER DESDE LA VISTA PREVIA.",
                           "MOVE IN THE PREVIEW."),
                   UI_MUTED, UI_BACKGROUND);
    if (layoutEditorStatus[0]) {
        ui_print_label(&bottomConsole, 8, 48, 280, layoutEditorStatus,
                       UI_WARNING, UI_BACKGROUND);
    }

    draw_dimension_control_row(LAYOUT_EDITOR_W_ROW,
                               isStick ? UI_TEXT("TAMANO", "SIZE")
                                       : UI_TEXT("ANCHO", "WIDTH"),
                               control->w);
    if (!isStick) {
        draw_dimension_control_row(LAYOUT_EDITOR_H_ROW,
                                   UI_TEXT("ALTO", "HEIGHT"), control->h);
    }

    if (control->id == TOUCH_CONTROL_TOUCHPAD) {
        char leftClickLabel[32], rightClickLabel[32];
        snprintf(leftClickLabel, sizeof(leftClickLabel), "%s: %s", UI_TEXT("CLICK IZQ.", "LEFT CLICK"), (control->mode & 1u) ? "ON" : "OFF");
        snprintf(rightClickLabel, sizeof(rightClickLabel), "%s: %s", UI_TEXT("CLICK DER.", "RIGHT CLICK"), (control->mode & 2u) ? "ON" : "OFF");
        drawingUiRow = LAYOUT_EDITOR_ACTION_ROW;
        draw_touch_button_pair(visibilityLabel, leftClickLabel);
        drawingUiRow = LAYOUT_EDITOR_HOLD_ROW;
        draw_touch_button_full(rightClickLabel);
    } else if (control->id == TOUCH_CONTROL_L2 || control->id == TOUCH_CONTROL_R2) {
        drawingUiRow = LAYOUT_EDITOR_ACTION_ROW;
        draw_touch_button_pair(visibilityLabel, control->mode == TOUCH_TRIGGER_ANALOG ? UI_TEXT("MODO DIGITAL", "DIGITAL MODE") : UI_TEXT("MODO ANALOGICO", "ANALOG MODE"));
    } else if (control->id >= TOUCH_CONTROL_MACRO1 && control->id <= TOUCH_CONTROL_MACRO4) {
        drawingUiRow = LAYOUT_EDITOR_ACTION_ROW;
        draw_touch_button_pair(
            visibilityLabel,
            UI_TEXT("ASIGNAR BOTONES", "MAP BUTTONS"));
    } else {
        drawingUiRow = LAYOUT_EDITOR_ACTION_ROW;
        draw_touch_button_full(visibilityLabel);
    }

    if (editor_control_supports_hold(control)) {
        char holdLabel[32];
        snprintf(holdLabel, sizeof(holdLabel), "%s: %s",
                 UI_TEXT("MANTENER", "HOLD"),
                 control->hold ? "ON" : "OFF");
        drawingUiRow = LAYOUT_EDITOR_HOLD_ROW;
        draw_touch_button_full(holdLabel);
    }
}

static void draw_layout_macro_editor(void) {
    if (selectedLayoutControl >= TOUCH_LAYOUT_CONTROL_COUNT) return;
    TouchLayoutControl *control = &touchLayout.controls[selectedLayoutControl];
    ui_draw_bottom_base();
    draw_screen_power_icon();
    draw_back_arrow_icon();
    ui_print_label(&bottomConsole, 8, 28, 240,
                   touch_control_label(control), UI_TEXT_COLOR, UI_BACKGROUND);
    ui_print_label(&bottomConsole, 8, 40, 280,
                   UI_TEXT("TOCA PARA ACTIVAR O DESACTIVAR.",
                           "TAP TO ENABLE OR DISABLE."),
                   UI_MUTED, UI_BACKGROUND);
    for (unsigned int row = 0; row < 6; ++row) {
        unsigned int y = MACRO_EDITOR_FIRST_ROW + row * LAYOUT_EDITOR_ITEM_HEIGHT;
        draw_macro_item(LAYOUT_EDITOR_LEFT_COLUMN, y, control->buttonMask, row);
        draw_macro_item(LAYOUT_EDITOR_RIGHT_COLUMN, y, control->buttonMask, row + 6);
    }
}

static void handle_layout_editor_touch(
    const touchPosition *touch,
    bool *modeChanged,
    bool *forceUiRefresh
) {
    if (!touch || !modeChanged || !forceUiRefresh) return;

    if (stickActionsMenuMode) {
        handle_stick_actions_touch(touch, modeChanged, forceUiRefresh);
        return;
    }

    if (physicalRemapMenuMode) {
        handle_physical_remap_touch(touch, modeChanged, forceUiRefresh);
        return;
    }

    if (layoutTemplateMenuMode) {
        handle_template_menu_touch(touch, modeChanged, forceUiRefresh);
        return;
    }

    if (!layoutEditorDetail) {
        if (editor_back_touched(touch)) {
            if (layoutHiddenListMode) {
                layoutHiddenListMode = false;
            } else {
                layoutEditorMode = false;
                layoutMacroEditMode = false;
                layoutEditorDragActive = false;
            }
            *modeChanged = true;
            *forceUiRefresh = true;
            return;
        }

        if (layoutHiddenListMode) {
            int hidden = editor_hidden_pick(touch);
            if (hidden >= 0) (void)editor_restore_hidden((unsigned int)hidden);
            *forceUiRefresh = true;
            return;
        }

        if (touch->py < 24 && touch->px >= 164 && touch->px < 192) {
            layoutTapOpensEditor = !layoutTapOpensEditor;
            save_editor_mode();
            *forceUiRefresh = true;
            return;
        }

        if (touch->py < 24 && touch->px >= 132 && touch->px < 160) {
            stickActionsMenuMode = true;
            stickActionStickSelected = false;
            stickActionButtonMenuMode = false;
            selectedStickAction = 0;
            *modeChanged = true;
            *forceUiRefresh = true;
            return;
        }

        if (touch->py < 24 && touch->px >= 100 && touch->px < 128) {
            physicalRemapMenuMode = true;
            remapChoosingTarget = false;
            *modeChanged = true;
            *forceUiRefresh = true;
            return;
        }

        if (touch->py < 24 && touch->px >= 68 && touch->px < 96) {
            layoutTemplateMenuMode = true;
            selectedTemplateSlot = touchLayout.activeTemplate;
            *modeChanged = true;
            *forceUiRefresh = true;
            return;
        }

        if (editor_recover_touched(touch)) {
            layoutHiddenListMode = true;
            layoutEditorStatus[0] = '\0';
            *modeChanged = true;
            *forceUiRefresh = true;
            return;
        }

        int selected = editor_pick_control(touch);
        if (selected >= 0) {
            selectedLayoutControl = (unsigned int)selected;
            layoutEditorStatus[0] = '\0';
            if (layoutTapOpensEditor) {
                /* EDIT mode: any tap opens the panel; controls cannot be dragged. */
                layoutEditorDragActive = false;
                layoutEditorDetail = true;
                layoutMacroEditMode = false;
                *modeChanged = true;
            } else {
                /* MOVE mode: a touch only starts a drag; it never opens the panel. */
                TouchLayoutControl *control = &touchLayout.controls[selectedLayoutControl];
                layoutEditorDragActive = true;
                layoutEditorDragMoved = false;
                layoutEditorGrabOffsetX = (int)touch->px - (int)control->x * UI_CELL_SIZE;
                layoutEditorGrabOffsetY = (int)touch->py - (int)control->y * UI_CELL_SIZE;
            }
            *forceUiRefresh = true;
        }
        return;
    }

    if (layoutMacroEditMode) {
        if (editor_back_touched(touch)) {
            layoutMacroEditMode = false;
            *modeChanged = true;
            *forceUiRefresh = true;
            return;
        }
        unsigned int keyIndex;
        if (editor_macro_pick(touch, &keyIndex)) {
            TouchLayoutControl *macro = &touchLayout.controls[selectedLayoutControl];
            macro->buttonMask ^= macroButtonBits[keyIndex];
            macro->buttonMask &= 0x0FFFu;
            editor_save_layout();
            *forceUiRefresh = true;
        }
        return;
    }

    if (editor_back_touched(touch)) {
        layoutEditorDetail = false;
        *modeChanged = true;
        *forceUiRefresh = true;
        return;
    }

    int widthDelta = editor_dimension_delta(touch, LAYOUT_EDITOR_W_ROW);
    if (widthDelta != 0) {
        editor_resize_selected(widthDelta, 0);
    } else if (touchLayout.controls[selectedLayoutControl].id != TOUCH_CONTROL_RIGHT_STICK) {
        int heightDelta = editor_dimension_delta(touch, LAYOUT_EDITOR_H_ROW);
        if (heightDelta != 0) {
            editor_resize_selected(0, heightDelta);
        }
    }

    TouchLayoutControl *control = &touchLayout.controls[selectedLayoutControl];
    if (editor_control_supports_hold(control) &&
        touch_on_full_width_row(touch, LAYOUT_EDITOR_HOLD_ROW, 4)) {
        control->hold = control->hold ? 0u : 1u;
        if (!control->hold) {
            touchLayout.holdMask &= (uint16_t)~(1u << selectedLayoutControl);
        }
        editor_save_layout();
        *forceUiRefresh = true;
        return;
    }

    if (control->id == TOUCH_CONTROL_TOUCHPAD) {
        if (touch_on_pair_button(touch, LAYOUT_EDITOR_ACTION_ROW, false)) {
            editor_toggle_visibility();
        } else if (touch_on_pair_button(touch, LAYOUT_EDITOR_ACTION_ROW, true)) {
            control->mode ^= 1u;
            editor_save_layout();
        } else if (touch_on_full_width_row(touch, LAYOUT_EDITOR_HOLD_ROW, 4)) {
            control->mode ^= 2u;
            editor_save_layout();
        }
    } else if (control->id == TOUCH_CONTROL_L2 || control->id == TOUCH_CONTROL_R2 ||
        (control->id >= TOUCH_CONTROL_MACRO1 && control->id <= TOUCH_CONTROL_MACRO4)) {
        if (touch_on_pair_button(touch, LAYOUT_EDITOR_ACTION_ROW, false)) {
            editor_toggle_visibility();
        } else if (touch_on_pair_button(touch, LAYOUT_EDITOR_ACTION_ROW, true)) {
            if (control->id == TOUCH_CONTROL_L2 || control->id == TOUCH_CONTROL_R2) {
                editor_toggle_trigger_mode();
            } else {
                layoutMacroEditMode = true;
                *modeChanged = true;
            }
        }
    } else if (touch_on_full_width_row(touch, LAYOUT_EDITOR_ACTION_ROW, 4)) {
        editor_toggle_visibility();
    }
    *forceUiRefresh = true;
}

static void editor_update_drag(const touchPosition *touch, bool *forceUiRefresh) {
    if (!layoutEditorDragActive || !touch || !forceUiRefresh ||
        selectedLayoutControl >= TOUCH_LAYOUT_CONTROL_COUNT) return;

    TouchLayoutControl candidate = touchLayout.controls[selectedLayoutControl];
    int x = ((int)touch->px - layoutEditorGrabOffsetX) / UI_CELL_SIZE;
    int y = ((int)touch->py - layoutEditorGrabOffsetY) / UI_CELL_SIZE;
    if (x < 0 || y < 2 || x + candidate.w > TOUCH_LAYOUT_COLUMNS ||
        y + candidate.h > TOUCH_LAYOUT_ROWS) return;

    candidate.x = (uint8_t)x;
    candidate.y = (uint8_t)y;
    if (candidate.x == touchLayout.controls[selectedLayoutControl].x &&
        candidate.y == touchLayout.controls[selectedLayoutControl].y) return;
    if (!editor_candidate_fits(selectedLayoutControl, &candidate)) return;

    touchLayout.controls[selectedLayoutControl] = candidate;
    layoutEditorDragMoved = true;
    *forceUiRefresh = true;
}

static void cache_touch_gamepad_feedback(const ControllerFrameState *state) {
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        touchControlFeedbackCache[i] =
            touch_control_feedback_key(&touchLayout.controls[i], state);
    }
    touchControlFeedbackCacheValid = true;
}

static bool touch_gamepad_feedback_changed(const ControllerFrameState *state) {
    if (!state || !touchControlFeedbackCacheValid) return false;
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        if (touchControlFeedbackCache[i] !=
            touch_control_feedback_key(&touchLayout.controls[i], state)) return true;
    }
    return false;
}

static bool draw_touch_gamepad_feedback(const ControllerFrameState *state) {
    if (!state || !touchControlFeedbackCacheValid) return false;
    bool changed = false;
    consoleSelect(&bottomConsole);
    drawingBottomUi = true;
    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        const uint8_t next = touch_control_feedback_key(&touchLayout.controls[i], state);
        if (next == touchControlFeedbackCache[i]) continue;
        draw_layout_control(&touchLayout.controls[i], false, state);
        touchControlFeedbackCache[i] = next;
        changed = true;
    }
    return changed;
}

static void draw_touch_gamepad(const ControllerFrameState *state) {
    ui_draw_bottom_base();
    draw_screen_power_icon();
    draw_back_arrow_icon();

    for (unsigned int i = 0; i < TOUCH_LAYOUT_CONTROL_COUNT; ++i) {
        draw_layout_control(&touchLayout.controls[i], false, state);
    }
    cache_touch_gamepad_feedback(state);
}

int main(int argc, char **argv) {
    (void)argc;
    (void)argv;

    gfxInitDefault();
    /*
     * HID must be explicitly initialized before hidScanInput(), New 3DS IRRST
     * controls, and the sensor shared-memory capture worker can be used.
     */
    Result hidResult = hidInit();
    if (R_FAILED(hidResult)) {
        consoleInit(GFX_TOP, NULL);
        printf("%s\n", UI_TEXT("No se pudo iniciar el servicio HID.", "Could not initialize the HID service."));
        gfxFlushBuffers();
        gfxSwapBuffers();
        gfxExit();
        return 1;
    }
    hidReady = true;
    /*
     * Evitamos la transicion interna JumpToHome de libctru, que en esta CIA
     * deja bloqueada la consola. HOME se convierte en una salida ordenada:
     * - 3DSX: chainload al lanzador (comportamiento original de homebrew).
     * - CIA: cierre normal de APT, que devuelve al HOME Menu sin chainload.
     */
    launchedFromHomebrew = envIsHomebrew();
    aptSetHomeAllowed(false);
    consoleInit(GFX_TOP, &topConsole);
    consoleInit(GFX_BOTTOM, &bottomConsole);
    consoleSelect(&topConsole);
    consoleClear();
    consoleSelect(&bottomConsole);
    consoleClear();
    consoleSelect(&topConsole);
    atexit(cleanup);

    Result lcdResult = gspLcdInit();
    if (R_SUCCEEDED(lcdResult)) {
        lcdReady = true;
    }
    if (R_SUCCEEDED(cfguInit())) cfguReady = true;
    if (R_SUCCEEDED(mcuHwcInit())) mcuReady = true;

    ensure_config_dir();
    log_network_event("Inicio de WAWIctrl", 0, "network.log startup/write check");
    load_saved_language();
    load_physical_remap();
    load_editor_mode();
    load_ui_preferences();
    ui_sound_init();
    load_tutorial_seen();
    tutorialMode = !tutorialSeen;
    tutorialPage = 0;
    load_saved_theme();
    load_saved_brightness();
    load_input_sources();
    load_stick_actions();
    bool isNew3DS = false;
    if (R_SUCCEEDED(APT_CheckNew3DS(&isNew3DS))) new3dsInputsAvailable = isNew3DS;
    update_battery_status(true);
    int targetPort = TARGET_PORT;
    load_saved_port(&targetPort);
    load_saved_combos();
    touch_layout_init_defaults(&touchLayout);
    if (!touch_layout_load(&touchLayout, TOUCH_LAYOUT_FILE)) {
        (void)touch_layout_save(&touchLayout, TOUCH_LAYOUT_FILE);
    }

    char targetIp[INET_ADDRSTRLEN] = TARGET_IP;
    char normalizedDefault[INET_ADDRSTRLEN];
    struct in_addr targetAddress;
    if (!parse_ipv4(TARGET_IP, normalizedDefault, &targetAddress)) {
        printf(UI_TEXT("ERROR: TARGET_IP no es una IPv4 valida.\n", "ERROR: TARGET_IP is not a valid IPv4 address.\n"));
        wait_for_b_exit();
        cleanup();
        gfxExit();
        if (returnToCaller) aptSetChainloaderToCaller();
        return 1;
    }
    snprintf(targetIp, sizeof(targetIp), "%s", normalizedDefault);
    load_saved_ip(targetIp, &targetAddress);
    load_recent_endpoints();

    printf("WAWIctrl for 3DS\n\n");
    printf("%s\n", UI_TEXT("Conectando con la red Wi-Fi guardada...", "Connecting to the saved Wi-Fi network..."));
    printf("%s\n", UI_TEXT("La 3DS debe estar conectada al mismo", "The 3DS must be connected to the same"));
    printf("%s\n\n", UI_TEXT("hotspot que el receptor.", "hotspot as the receiver."));

    struct sockaddr_in destination;
    char localIp[INET_ADDRSTRLEN];
    snprintf(localIp, sizeof(localIp), "%s", UI_TEXT("no disponible", "unavailable"));
    if (!initialize_network(&destination, localIp, &targetAddress, targetPort)) {
        wait_for_b_exit();
        cleanup();
        gfxExit();
        if (returnToCaller) aptSetChainloaderToCaller();
        return 1;
    }

    char statusMessage[96] = "";
    if (!lcdReady) {
        snprintf(statusMessage, sizeof(statusMessage),
                 UI_TEXT("Aviso: control de LCD no disponible.",
                         "Warning: LCD backlight control unavailable."));
    }

    if (motionSensorsEnabled) {
        start_motion_sensors(statusMessage);
    } else {
        stop_motion_sensors();
        if (lcdReady) snprintf(statusMessage, sizeof(statusMessage),
            UI_TEXT("Sensores de movimiento desactivados.",
                    "Motion sensors disabled."));
    }

    uint16_t sequence = 0;
    uint16_t motionSequence = 0;
    uint32_t lastMotionDropLog = 0;
    uint64_t lastMotionStatsMs = 0;
    int lastError = 0;
    unsigned int frame = 0;
    bool ipComboWasActive = false;
    bool screenComboWasActive = false;
    bool touchWasActive = false;
    bool hasLastAttemptedState = false;
    bool hasLastSentState = false;
    bool lastSendFailed = false;
    bool ackPending = false;
    bool soundConnectionState = false;
    uint32_t previousGamepadSoundMask = 0;
    ControllerFrameState lastAttemptedState = { 0 };
    ControllerFrameState lastSentState = { 0 };
    u64 lastSendAttemptMs = 0;
    u64 lastSuccessfulSendMs = 0;
    u64 ackPollDeadlineMs = 0;

    while (aptMainLoop()) {
        if (aptCheckHomePressRejected()) {
            returnToCaller = launchedFromHomebrew;
            break;
        }
        hidScanInput();
        update_battery_status(false);
        u32 held = hidKeysHeld();

        /* Atajos de sistema: se activan una sola vez al completar la combinacion. */
        const u32 ipComboMask = configuredIpCombo;
        const u32 screenComboMask = configuredScreenCombo;
        bool captureModeAtFrameStart = comboCaptureMode != CAPTURE_NONE;
        bool ipComboCandidate = comboCaptureMode == CAPTURE_NONE && (held & ipComboMask) == ipComboMask;
        bool screenComboCandidate = comboCaptureMode == CAPTURE_NONE && (held & screenComboMask) == screenComboMask;
        bool comboConflict = ipComboCandidate && screenComboCandidate;
        bool ipCombo = ipComboCandidate && !comboConflict;
        bool screenCombo = screenComboCandidate && !comboConflict;
        bool forceUiRefresh = false;
        bool modeChanged = false;
        if (ipCombo && !ipComboWasActive) {
            change_target_ip(targetIp, &targetAddress, &destination, statusMessage);
            forceUiRefresh = true;
        }
        if (screenCombo && !screenComboWasActive) {
            toggle_screen_power(statusMessage);
            forceUiRefresh = true;
        }
        ipComboWasActive = ipCombo;
        screenComboWasActive = screenCombo;

        circlePosition circle;
        hidCircleRead(&circle);
        circlePosition cstick = { 0 };
        if (new3dsInputsAvailable && new3dsControlsEnabled && physicalControlsEnabled)
            hidCstickRead(&cstick);
        const bool cstickActive = new3dsInputsAvailable && new3dsControlsEnabled &&
            physicalControlsEnabled && (cstick.dx != 0 || cstick.dy != 0);

        touchPosition touch;
        bool touchActive = (held & KEY_TOUCH) != 0;
        uint16_t touchX = 0;
        uint16_t touchY = 0;
        if (touchActive) {
            hidTouchRead(&touch);
            touchX = touch.px;
            touchY = touch.py;
        }

        /* Un toque despierta ambas pantallas cuando el modo de menu las apago. */
        bool touchPressed = touchActive && !touchWasActive;
        touchWasActive = touchActive;
        if (both_screens_off() && touchPressed) {
            (void)set_screen_power(false, false, statusMessage);
            forceUiRefresh = true;
        } else if (touchPressed) {
            touchPosition pressedTouch;
            pressedTouch.px = touchX;
            pressedTouch.py = touchY;

            /* Los sonidos de menu se emiten solo cuando el toque activa una opcion real. */
            if (touch_on_screen_power(&pressedTouch)) {
                toggle_screen_power(statusMessage);
                forceUiRefresh = true;
            } else if (tutorialMode) {
                if (touch_in_rows(touchY, TOUCH_ROW_TUTORIAL, 4)) {
                    if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_TUTORIAL, false)) {
                        /* Boton izquierdo: cerrar el tutorial. */
                        tutorialMode = false;
                        (void)save_tutorial_seen();
                    } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_TUTORIAL, true)) {
                        /* Boton derecho: avanzar o finalizar. */
                        if (tutorialPage < 3) {
                            tutorialPage++;
                        } else {
                            tutorialMode = false;
                            (void)save_tutorial_seen();
                        }
                    }
                    forceUiRefresh = true;
                }
            } else if (controllerMode) {
                /* La flecha superior derecha sale del modo mando hacia las secciones. */
                if (touch_on_game_config(&pressedTouch)) {
                    enter_settings_mode(statusMessage);
                    modeChanged = true;
                    forceUiRefresh = true;
                }
            } else if (layoutEditorMode) {
                handle_layout_editor_touch(&pressedTouch, &modeChanged, &forceUiRefresh);
            } else if (inputSourcesMenuMode) {
                if (editor_back_touched(&pressedTouch)) {
                    inputSourcesMenuMode = false;
                    new3dsOverrideConfirmPending = false;
                    unavailableNew3dsTapCount = 0;
                    if (inputSourcesReturnToGamepad) {
                        inputSourcesReturnToGamepad = false;
                        enter_gamepad_mode(statusMessage);
                    }
                    modeChanged = true;
                } else if (new3dsOverrideConfirmPending) {
                    if (touchY >= 146 && touchY < 198) {
                        if (touchX < 160) {
                            new3dsOverrideConfirmPending = false;
                            statusMessage[0] = '\0';
                        } else {
                            new3dsCompatibilityOverride = true;
                            new3dsControlsEnabled = true;
                            new3dsOverrideConfirmPending = false;
                            unavailableNew3dsTapCount = 0;
                            (void)save_input_sources();
                            snprintf(statusMessage, sizeof(statusMessage), "%s",
                                UI_TEXT("Compatibilidad New 3DS activada.", "New 3DS compatibility enabled."));
                        }
                    }
                } else if (touchY >= 58 && touchY < 88) {
                    set_physical_controls_enabled(!physicalControlsEnabled);
                } else if (touchY >= 104 && touchY < 134) {
                    set_touchscreen_controls_enabled(!touchscreenControlsEnabled);
                } else if (touchY >= 150 && touchY < 180) {
                    if (new3ds_input_sources_available()) {
                        set_new3ds_controls_enabled(!new3dsControlsEnabled);
                    } else {
                        const u64 tapNow = osGetTime();
                        if (tapNow - lastUnavailableNew3dsTapMs > 1500u)
                            unavailableNew3dsTapCount = 0;
                        lastUnavailableNew3dsTapMs = tapNow;
                        ++unavailableNew3dsTapCount;
                        if (unavailableNew3dsTapCount >= 3u) {
                            unavailableNew3dsTapCount = 0;
                            new3dsOverrideConfirmPending = true;
                        }
                    }
                } else if (touchY >= 196 && touchY < 226) {
                    set_motion_sensors_enabled(!motionSensorsEnabled, statusMessage);
                }
                forceUiRefresh = true;
            } else if (touch_on_game_config(&pressedTouch)) {
                /* La misma flecha permite volver al mando desde Red, Atajos o Ajustes. */
                receiverDiscoveryMenuMode = false;
                enter_gamepad_mode(statusMessage);
                modeChanged = true;
                forceUiRefresh = true;
            } else if (comboCaptureMode != CAPTURE_NONE) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_CAPTURE, false)) {
                    bool saved = finish_combo_capture(held, statusMessage);
                    if (saved) {
                        ipComboWasActive = (held & configuredIpCombo) == configuredIpCombo;
                        screenComboWasActive = (held & configuredScreenCombo) == configuredScreenCombo;
                    }
                    forceUiRefresh = true;
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_CAPTURE, true)) {
                    comboCaptureMode = CAPTURE_NONE;
                    statusMessage[0] = '\0';
                    ipComboWasActive = (held & configuredIpCombo) == configuredIpCombo;
                    screenComboWasActive = (held & configuredScreenCombo) == configuredScreenCombo;
                    forceUiRefresh = true;
                }
            } else if (touchY < 24) {
                int requestedTab = config_tab_from_touch(&pressedTouch);
                if (requestedTab >= 0 && requestedTab != configTab) {
                    configTab = requestedTab;
                    receiverDiscoveryMenuMode = false;
                    forceUiRefresh = true;
                }
            } else if (configTab == 0 && receiverDiscoveryMenuMode) {
                for (unsigned int i = 0; i < discoveredReceiverCount; ++i) {
                    const unsigned int row = 8u + i * 4u;
                    if (touch_on_full_width_row(&pressedTouch, (int)row, 4)) {
                        (void)select_discovered_receiver(i, targetIp, &targetAddress, &targetPort,
                                                          &destination, statusMessage);
                        receiverDiscoveryMenuMode = false;
                        ackPending = false;
                        forceUiRefresh = true;
                        break;
                    }
                }
            } else if (configTab == 0 && touch_on_full_width_row(&pressedTouch, 24, 4)) {
                ui_play_sound(UI_SOUND_SEARCH);
                ackPending = false;
                (void)discover_receivers(targetIp, &targetAddress, &targetPort,
                                         &destination, statusMessage);
                forceUiRefresh = true;
            } else if (configTab == 0 && touch_in_rows(touchY, TOUCH_ROW_IP_PORT, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_IP_PORT, false)) {
                    change_target_ip(targetIp, &targetAddress, &destination, statusMessage);
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_IP_PORT, true)) {
                    change_target_port(&targetPort, &destination, statusMessage);
                }
                forceUiRefresh = true;
            } else if (configTab == 0 && touch_in_rows(touchY, 12, 4)) {
                if (touch_on_pair_button(&pressedTouch, 12, false)) {
                    if (recentEndpointCount > 0)
                        select_recent_endpoint(0, targetIp, &targetAddress, &targetPort, &destination, statusMessage);
                } else if (touch_on_pair_button(&pressedTouch, 12, true)) {
                    if (recentEndpointCount > 1)
                        select_recent_endpoint(1, targetIp, &targetAddress, &targetPort, &destination, statusMessage);
                }
                forceUiRefresh = true;
            } else if (configTab == 0 && touch_in_rows(touchY, 16, 4)) {
                if (touch_on_pair_button(&pressedTouch, 16, false)) {
                    if (recentEndpointCount > 2)
                        select_recent_endpoint(2, targetIp, &targetAddress, &targetPort, &destination, statusMessage);
                } else if (touch_on_pair_button(&pressedTouch, 16, true)) {
                    if (recentEndpointCount > 3)
                        select_recent_endpoint(3, targetIp, &targetAddress, &targetPort, &destination, statusMessage);
                }
                forceUiRefresh = true;
            } else if (configTab == 0 && touch_on_full_width_row(&pressedTouch, 20, 4)) {
                if (recentEndpointCount > 4)
                    select_recent_endpoint(4, targetIp, &targetAddress, &targetPort, &destination, statusMessage);
                forceUiRefresh = true;
            } else if (configTab == 1 && touch_in_rows(touchY, TOUCH_ROW_SHORTCUTS, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_SHORTCUTS, false)) {
                    begin_combo_capture(CAPTURE_IP_COMBO, statusMessage);
                    ipComboWasActive = false;
                    screenComboWasActive = false;
                    forceUiRefresh = true;
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_SHORTCUTS, true)) {
                    begin_combo_capture(CAPTURE_SCREEN_COMBO, statusMessage);
                    ipComboWasActive = false;
                    screenComboWasActive = false;
                    forceUiRefresh = true;
                }
            } else if (configTab == 2 && resetConfirmPending &&
                       touch_in_rows(touchY, TOUCH_ROW_CONFIRM, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_CONFIRM, false)) {
                    reset_configuration(targetIp, &targetPort, &destination, statusMessage);
                    resetConfirmPending = false;
                    ipComboWasActive = false;
                    screenComboWasActive = false;
                    layoutEditorMode = false;
                    layoutHiddenListMode = false;
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_CONFIRM, true)) {
                    resetConfirmPending = false;
                    statusMessage[0] = '\0';
                }
                forceUiRefresh = true;
            } else if (configTab == 2 && !resetConfirmPending &&
                       touch_in_rows(touchY, TOUCH_ROW_SHORTCUTS, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_SHORTCUTS, false)) {
                    toggle_language(statusMessage);
                    forceUiRefresh = true;
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_SHORTCUTS, true)) {
                    layoutEditorMode = true;
                    layoutEditorDetail = false;
                    layoutMacroEditMode = false;
                    layoutHiddenListMode = false;
                    layoutEditorDragActive = false;
                    layoutEditorStatus[0] = '\0';
                    modeChanged = true;
                    forceUiRefresh = true;
                    statusMessage[0] = '\0';
                }
            } else if (configTab == 2 && !resetConfirmPending &&
                       touch_in_rows(touchY, TOUCH_ROW_BRIGHTNESS, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_BRIGHTNESS, false)) {
                    (void)set_display_brightness(brightnessLevel - 1, statusMessage);
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_BRIGHTNESS, true)) {
                    (void)set_display_brightness(brightnessLevel + 1, statusMessage);
                }
                forceUiRefresh = true;
            } else if (configTab == 2 && !resetConfirmPending &&
                       touch_in_rows(touchY, TOUCH_ROW_THEME, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_THEME, false)) {
                    cycle_ui_theme(statusMessage);
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_THEME, true)) {
                    resetConfirmPending = true;
                    statusMessage[0] = '\0';
                }
                forceUiRefresh = true;
            } else if (configTab == 2 && !resetConfirmPending &&
                       touch_in_rows(touchY, TOUCH_ROW_UI_SOUNDS, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_UI_SOUNDS, false)) {
                    toggle_hud_style(statusMessage);
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_UI_SOUNDS, true)) {
                    toggle_sound_setting(statusMessage);
                }
                forceUiRefresh = true;
            } else if (configTab == 2 && !resetConfirmPending &&
                       touch_in_rows(touchY, TOUCH_ROW_TUTORIAL, 4)) {
                if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_TUTORIAL, false)) {
                    tutorialMode = true;
                    tutorialPage = 0;
                    statusMessage[0] = '\0';
                } else if (touch_on_pair_button(&pressedTouch, TOUCH_ROW_TUTORIAL, true)) {
                    inputSourcesReturnToGamepad = false;
                    inputSourcesMenuMode = true;
                    modeChanged = true;
                }
                forceUiRefresh = true;
            }
        }

        if (touchPressed) {
            if (touch_on_screen_power(&touch)) {
                ui_play_sound(UI_SOUND_CLICK);
            } else if (controllerMode && touch_on_game_config(&touch)) {
                ui_play_sound(UI_SOUND_BACK);
            } else if (!controllerMode && (modeChanged || forceUiRefresh)) {
                ui_play_sound(editor_back_touched(&touch)
                    ? UI_SOUND_BACK : UI_SOUND_CLICK);
            }
        }

        if (layoutEditorMode && !layoutEditorDetail && layoutEditorDragActive) {
            if (touchActive) {
                editor_update_drag(&touch, &forceUiRefresh);
            } else {
                layoutEditorDragActive = false;
                if (layoutEditorDragMoved) editor_save_layout();
                forceUiRefresh = true;
            }
        }

        if (modeChanged) {
            invalidate_ui_cache();
        }

        bool configTouchActive = controllerMode && touchActive && touchY < 24 &&
            (touchX < 32 || touchX >= 288);

        TouchLayoutInput touchInput;
        const bool touchControlsActive = controllerMode && !modeChanged && touchActive &&
            !configTouchActive && touchscreenControlsEnabled;
        if (!touchscreenControlsEnabled) touch_layout_cancel_touchpad(&touchLayout);
        const u64 frameNowMs = osGetTime();
        touch_layout_apply(
            &touchLayout, touchControlsActive, touchX, touchY, frameNowMs, &touchInput
        );
        if (controllerMode && touchInput.openInputSources) {
            inputSourcesReturnToGamepad = true;
            enter_settings_mode(statusMessage);
            inputSourcesMenuMode = true;
            touch_layout_cancel_touchpad(&touchLayout);
            modeChanged = true;
            forceUiRefresh = true;
        }

        /* Repintar la perilla mientras se mueve y una vez al soltar para centrarla. */
        bool nextRightStickActive = controllerMode && touchInput.rightStickActive;
        if (renderedRightStickActive || nextRightStickActive) {
            rightStickNeedsRedraw = true;
        }
        renderedRightStickActive = nextRightStickActive;
        renderedRightStickX = renderedRightStickActive ? touchInput.rightStickX : 0;
        renderedRightStickY = renderedRightStickActive ? touchInput.rightStickY : 0;

        u32 physicalHeldForMapping = 0;
        if (physicalControlsEnabled && !captureModeAtFrameStart &&
            comboCaptureMode == CAPTURE_NONE) {
            physicalHeldForMapping = held & ~(KEY_ZL | KEY_ZR);
            if (ipCombo) physicalHeldForMapping &= ~ipComboMask;
            if (screenCombo) physicalHeldForMapping &= ~screenComboMask;
            if (comboConflict) physicalHeldForMapping &= ~(ipComboMask | screenComboMask);
        }
        if (physicalControlsEnabled && new3ds_input_sources_available() &&
            new3dsControlsEnabled && !captureModeAtFrameStart &&
            comboCaptureMode == CAPTURE_NONE) {
            physicalHeldForMapping |= held & (KEY_ZL | KEY_ZR);
        }

        uint8_t physicalMacroMask = 0;
        bool physicalL2DigitalMode = false;
        bool physicalL2Pressed = false;
        bool physicalR2DigitalMode = false;
        bool physicalR2Pressed = false;
        uint32_t buttons = map_physical_buttons(
            physicalHeldForMapping,
            &physicalMacroMask,
            &physicalL2DigitalMode,
            &physicalL2Pressed,
            &physicalR2DigitalMode,
            &physicalR2Pressed
        );

        buttons |= touchInput.buttons;
        buttons |= ((uint32_t)((touchInput.macroMask | physicalMacroMask) & 0x0Fu) << 14);

        const int16_t actionRightX = (int16_t)(cstickActive ? cstick.dx : touchInput.rightStickX);
        const int16_t actionRightY = (int16_t)(cstickActive ? cstick.dy : touchInput.rightStickY);
        StickActionOutput stickActionOutput = {0};
        stick_action_apply(
            &stickActions[0], &stickActionRuntime[0],
            physicalControlsEnabled ? (int16_t)circle.dx : 0,
            physicalControlsEnabled ? (int16_t)circle.dy : 0,
            frameNowMs, &stickActionOutput
        );
        stick_action_apply(
            &stickActions[1], &stickActionRuntime[1],
            actionRightX, actionRightY, frameNowMs, &stickActionOutput
        );
        buttons |= stickActionOutput.buttonMask;

        uint32_t gamepadSoundMask = buttons;
        if (touchInput.leftTriggerPressed || physicalL2Pressed ||
            stickActionOutput.leftTriggerPressed) gamepadSoundMask |= (1u << 30);
        if (touchInput.rightTriggerPressed || physicalR2Pressed ||
            stickActionOutput.rightTriggerPressed) gamepadSoundMask |= (1u << 31);
        if (controllerMode &&
            (gamepadSoundMask & ~previousGamepadSoundMask) != 0u) {
            ui_play_sound(UI_SOUND_GAMEPAD);
        }
        previousGamepadSoundMask = controllerMode ? gamepadSoundMask : 0u;

        ControllerFrameState currentState = {
            .flags = (uint8_t)((touchControlsActive ? 1u : 0u) |
                (touchInput.leftTriggerDigitalMode || physicalL2DigitalMode || stickActionOutput.leftTriggerDigitalMode ? (1u << 1) : 0u) |
                (touchInput.rightTriggerDigitalMode || physicalR2DigitalMode || stickActionOutput.rightTriggerDigitalMode ? (1u << 2) : 0u) |
                (touchInput.leftTriggerPressed || physicalL2Pressed || stickActionOutput.leftTriggerPressed ? (1u << 3) : 0u) |
                (touchInput.rightTriggerPressed || physicalR2Pressed || stickActionOutput.rightTriggerPressed ? (1u << 4) : 0u)),
            .sourceFlags = (uint8_t)((physicalControlsEnabled ? 4u : 0u) |
                (touchscreenControlsEnabled ? 8u : 0u) |
                ((new3ds_input_sources_available() && new3dsControlsEnabled) ? 16u : 0u)),
            .touchpadFlags = (uint8_t)((touchInput.touchpadContact ? 1u : 0u) |
                (touchInput.mouseLeftClick ? 2u : 0u) |
                (touchInput.mouseRightClick ? 4u : 0u) |
                (touchInput.mouseLeftHeld ? 8u : 0u) |
                (touchInput.mouseRightHeld ? 16u : 0u)),
            .buttons = buttons,
            .circleX = physicalControlsEnabled ? (int16_t)circle.dx : 0,
            .circleY = physicalControlsEnabled ? (int16_t)circle.dy : 0,
            .touchX = touchControlsActive ? touchX : 0,
            .touchY = touchControlsActive ? touchY : 0,
            .rightStickX = (int16_t)(cstickActive ? cstick.dx : touchInput.rightStickX),
            .rightStickY = (int16_t)(cstickActive ? cstick.dy : touchInput.rightStickY),
            .leftTrigger = touchscreenControlsEnabled ? touchInput.leftTrigger : 0,
            .rightTrigger = touchscreenControlsEnabled ? touchInput.rightTrigger : 0,
            .mouseDx = touchInput.mouseDx, .mouseDy = touchInput.mouseDy,
            .new3dsCStickX = (new3dsInputsAvailable && new3dsControlsEnabled && physicalControlsEnabled)
                ? (int16_t)cstick.dx : 0,
            .new3dsCStickY = (new3dsInputsAvailable && new3dsControlsEnabled && physicalControlsEnabled)
                ? (int16_t)cstick.dy : 0,
            .new3dsButtonFlags = (uint8_t)(
                (new3dsInputsAvailable && new3dsControlsEnabled && physicalControlsEnabled &&
                 (held & KEY_ZL) ? 1u : 0u) |
                (new3dsInputsAvailable && new3dsControlsEnabled && physicalControlsEnabled &&
                 (held & KEY_ZR) ? 2u : 0u))
        };

        const u64 nowMs = osGetTime();
        if (nowMs - lastNetworkInfoPollMs >= NETWORK_INFO_REFRESH_MS) {
            lastNetworkInfoPollMs = nowMs;
            const bool hadNetworkAddress = networkInfoAvailable;
            bool addressChanged = false;
            const bool networkHasAddress = refresh_local_network_info(localIp, &addressChanged);
            if (!networkHasAddress) {
                if (hadNetworkAddress) {
                    log_network_event("Se perdio la direccion IPv4 local", lastNetworkInfoError, "SOCU_GetIPInfo");
                }
                receiverConnected = false;
                ackPending = false;
            } else if (addressChanged || !hadNetworkAddress) {
                log_network_event(addressChanged ? "Cambio la direccion IPv4 local" : "Se recupero la direccion IPv4 local",
                                  0, "SOCU_GetIPInfo OK");
                receiverConnected = false;
                lastReceiverAckMs = 0;
                ackPending = false;
                forceNetworkSend = true;
                if (recreate_udp_socket()) {
                    lastSocketRecoveryMs = nowMs;
                    log_network_event("Socket UDP reabierto tras cambio de red", 0, "socket ready");
                } else {
                    lastError = lastSocketRecoveryError;
                    lastSendFailed = true;
                    log_network_event("Fallo al reabrir socket tras cambio de red",
                                      lastSocketRecoveryError, strerror(lastSocketRecoveryError));
                }
            }
        }

        const bool relativeMouseEvent = currentState.mouseDx != 0 || currentState.mouseDy != 0 ||
            currentState.touchpadFlags != 0;
        const bool stateChanged = relativeMouseEvent || (lastSendFailed
            ? (!hasLastAttemptedState || !controller_frame_state_equal(&currentState, &lastAttemptedState))
            : (!hasLastSentState || !controller_frame_state_equal(&currentState, &lastSentState)));
        const bool keepaliveDue = !hasLastSentState ||
            nowMs - lastSuccessfulSendMs >= SEND_KEEPALIVE_INTERVAL_MS;
        const bool retryBlocked = lastSendFailed &&
            nowMs - lastSendAttemptMs < SEND_KEEPALIVE_INTERVAL_MS;
        const bool shouldSend = !retryBlocked && (forceNetworkSend || stateChanged || keepaliveDue);

        if (shouldSend) {
            uint8_t packet[PACKET_SIZE];
            build_packet(packet, sequence, &currentState);
            lastAttemptedState = currentState;
            hasLastAttemptedState = true;
            lastSendAttemptMs = nowMs;

            ssize_t result = sendto(udpSocket, packet, sizeof(packet), 0,
                                    (struct sockaddr *)&destination, sizeof(destination));
            if (result == (ssize_t)sizeof(packet)) {
                if (lastLoggedSendError != 0) {
                    log_network_event("Se recupero el envio UDP", 0, "sendto OK");
                    lastLoggedSendError = 0;
                }
                lastError = 0;
                sequence++;
                lastSentState = currentState;
                hasLastSentState = true;
                lastSuccessfulSendMs = nowMs;
                lastSendFailed = false;
                forceNetworkSend = false;
                ackPending = true;
                ackPollDeadlineMs = nowMs + ACK_POLL_WINDOW_MS;
            } else {
                const int sendError = result < 0 ? errno : EIO;
                if (lastLoggedSendError != sendError) {
                    log_network_event("Fallo al enviar UDP", sendError, strerror(sendError));
                    lastLoggedSendError = sendError;
                }
                lastError = sendError;
                lastSendFailed = true;

                if (is_recoverable_network_error(sendError) &&
                    (lastSocketRecoveryMs == 0 ||
                     nowMs - lastSocketRecoveryMs >= SOCKET_RECOVERY_RETRY_MS)) {
                    lastSocketRecoveryMs = nowMs;
                    receiverConnected = false;
                    ackPending = false;
                    if (recreate_udp_socket()) {
                        forceNetworkSend = true;
                        log_network_event("Socket UDP reabierto tras error de envio", 0, "socket ready");
                    } else {
                        log_network_event("Fallo la recuperacion del socket UDP",
                                          lastSocketRecoveryError, strerror(lastSocketRecoveryError));
                    }
                }
            }
        }

        /* Motion uses its own unacknowledged UDP datagrams; controller 3DCP
         * remains first-priority and keeps its existing 60 Hz/state-change path. */
        WawiMotionSample motionSamples[MOTION_BATCH_MAX];
        const size_t motionCount = motionSensorsEnabled
            ? wawi_motion_capture_drain(&motionCapture, motionSamples, MOTION_BATCH_MAX)
            : 0u;
        if (motionCount > 0) {
            for (size_t sampleIndex = 0; sampleIndex < motionCount; ++sampleIndex) {
                const WawiMotionSample *sample = &motionSamples[sampleIndex];
                motionSamplesRead++;
                if (sample->sensor_type == WAWI_MOTION_SAMPLE_ACCEL) {
                    motionLatestAccel = *sample;
                    motionHaveAccelSample = true;
                } else if (sample->sensor_type == WAWI_MOTION_SAMPLE_GYRO) {
                    motionLatestGyro = *sample;
                    motionHaveGyroSample = true;
                }
            }
            uint8_t motionPacket[MOTION_PACKET_MAX_SIZE];
            const size_t motionLength = build_motion_packet(
                motionPacket, motionSequence, motionSamples, motionCount
            );
            if (motionLength > 0) {
                const ssize_t motionSent = sendto(
                    udpSocket, motionPacket, motionLength, 0,
                    (struct sockaddr *)&destination, sizeof(destination)
                );
                if (motionSent == (ssize_t)motionLength) {
                    motionSequence++;
                    motionDatagramsTransmitted++;
                    motionSamplesTransmitted += (uint32_t)motionCount;
                } else {
                    motionSendErrors++;
                    const int motionError = motionSent < 0 ? errno : EIO;
                    if (motionError != EAGAIN && motionError != EWOULDBLOCK) {
                        log_network_event(
                            "Fallo al enviar muestra IMU",
                            motionError,
                            strerror(motionError)
                        );
                    }
                }
            } else {
                motionSendErrors++;
                log_network_event("No se pudo codificar paquete IMU", -1, "3DMS encoder rejected captured samples");
            }
        }
        const uint32_t motionDrops = motionSensorsEnabled
            ? wawi_motion_capture_dropped(&motionCapture)
                + wawi_motion_capture_overruns(&motionCapture)
            : 0u;
        if (motionSensorsEnabled && motionDrops >= lastMotionDropLog + 32u) {
            lastMotionDropLog = motionDrops;
            log_network_event(
                "Muestras IMU perdidas",
                (int)(motionDrops > INT_MAX ? INT_MAX : motionDrops),
                "sensor ring overrun or capture queue full"
            );
        }

        if (motionSensorsEnabled && nowMs - lastMotionStatsMs >= 5000u) {
            char motionStats[128];
            snprintf(
                motionStats, sizeof(motionStats),
                "accel=%.1f Hz (%s, %u raw/g); gyro=%.1f Hz (%s); dropped=%u",
                wawi_motion_capture_accel_hz(&motionCapture),
                wawi_motion_capture_accel_calibrated(&motionCapture) ? "ready" : "calibrating",
                (unsigned int)wawi_motion_capture_accel_raw_per_g(&motionCapture),
                wawi_motion_capture_gyro_hz(&motionCapture),
                wawi_motion_capture_gyro_calibrated(&motionCapture) ? "ready" : "calibrating",
                (unsigned int)motionDrops
            );
            log_network_event("Estado del flujo IMU", 0, motionStats);
            lastMotionStatsMs = nowMs;
        }
        const bool accelCalibrationPending = motionSensorsEnabled &&
            motionCapture.accelerometer_enabled &&
            !wawi_motion_capture_accel_calibrated(&motionCapture);
        const bool gyroCalibrationPending = motionSensorsEnabled &&
            motionCapture.gyroscope_enabled &&
            !wawi_motion_capture_gyro_calibrated(&motionCapture);
        if (accelCalibrationPending || gyroCalibrationPending) {
            snprintf(statusMessage, sizeof(statusMessage),
                     UI_TEXT("Calibrando IMU: manten la 3DS quieta.",
                             "Calibrating IMU: keep the 3DS still."));
        } else if (strcmp(statusMessage, UI_TEXT("Calibrando IMU: manten la 3DS quieta.",
                                                 "Calibrating IMU: keep the 3DS still.")) == 0) {
            statusMessage[0] = '\0';
        }

        if (ackPending) {
            if (poll_receiver_ack(&destination, sequence)) ackPending = false;
            else if (nowMs >= ackPollDeadlineMs) ackPending = false;
        }
        if (receiverConnected && osGetTime() - lastReceiverAckMs > RECEIVER_TIMEOUT_MS) {
            receiverConnected = false;
        }
        if (receiverConnected != soundConnectionState) {
            ui_play_sound(receiverConnected ? UI_SOUND_SUCCESS : UI_SOUND_DISCONNECT);
            soundConnectionState = receiverConnected;
        }

        const char *connectionStatus;
        if (lastError) {
            connectionStatus = UI_TEXT("Error al enviar UDP", "UDP send error");
        } else if (receiverConnected) {
            connectionStatus = UI_TEXT("Conectado con el receptor", "Receiver connected");
        } else if (hasLastSentState) {
            connectionStatus = UI_TEXT("Esperando respuesta del receptor...", "Waiting for receiver response...");
        } else {
            connectionStatus = UI_TEXT("Iniciando envio UDP...", "Starting UDP transmission...");
        }

        bool editorDragFrame = layoutEditorMode && !layoutEditorDetail && layoutEditorDragActive;
        bool regularUiRefresh = (forceUiRefresh && !editorDragFrame) ||
            (frame % UI_REFRESH_EVERY_N_FRAMES) == 0;
        bool stickUiRefresh = rightStickNeedsRedraw && (frame % 2u) == 0;
        bool touchFeedbackChanged = !bottomScreenOff && controllerMode &&
            !bottomUiNeedsRedraw && touch_gamepad_feedback_changed(&currentState);
        if (forceUiRefresh && !editorDragFrame) bottomUiNeedsRedraw = true;
        if (editorDragFrame && regularUiRefresh && layoutEditorDragMoved) {
            bottomUiNeedsRedraw = true;
        }
        if (regularUiRefresh || stickUiRefresh || touchFeedbackChanged) {
            if (!topScreenOff && regularUiRefresh) {
                if (layoutEditorMode && !tutorialMode) {
                    draw_gamepad_help();
                } else {
                    draw_status(targetIp, targetPort, buttons, (int16_t)circle.dx,
                                (int16_t)circle.dy, touchActive, touchX, touchY,
                                lastError, connectionStatus, statusMessage);
                }
            }
            bool bottomWasDrawn = false;
            if (!bottomScreenOff && bottomUiNeedsRedraw && regularUiRefresh) {
                if (tutorialMode) {
                    draw_tutorial_page();
                } else if (controllerMode) {
                    draw_touch_gamepad(&currentState);
                } else if (layoutEditorMode) {
                    if (stickActionsMenuMode) {
                        draw_stick_actions_menu();
                    } else if (physicalRemapMenuMode) {
                        draw_physical_remap_menu();
                    } else if (layoutTemplateMenuMode) {
                        draw_layout_template_menu();
                    } else if (!layoutEditorDetail) {
                        if (layoutHiddenListMode) draw_layout_hidden_list();
                        else draw_layout_editor_list();
                    } else if (layoutMacroEditMode) draw_layout_macro_editor();
                    else draw_layout_editor_detail();
                } else {
                    draw_bottom_controls(statusMessage);
                }
                bottomUiNeedsRedraw = false;
                rightStickNeedsRedraw = false;
                bottomWasDrawn = true;
            } else if (!bottomScreenOff && controllerMode && !bottomUiNeedsRedraw) {
                if (touchFeedbackChanged && draw_touch_gamepad_feedback(&currentState)) {
                    bottomWasDrawn = true;
                }
                if (rightStickNeedsRedraw && stickUiRefresh) {
                    draw_right_stick_region();
                    rightStickNeedsRedraw = false;
                    bottomWasDrawn = true;
                }
            }
            /* El editor limita el repintado completo; UDP conserva sus 60 Hz. */
            if ((!topScreenOff && regularUiRefresh) || bottomWasDrawn) {
                gfxFlushBuffers();
            }
        }

        frame++;
        gspWaitForVBlank();
    }

    ui_play_sound(UI_SOUND_CLOSE);
    ui_sound_wait_for_playback();
    cleanup();
    gfxExit();
    if (returnToCaller) aptSetChainloaderToCaller();
    return 0;
}
