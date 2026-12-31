# Makefile de WAWIctrl for 3DS.
.DEFAULT_GOAL := all
.SUFFIXES:

ifeq ($(strip $(DEVKITARM)),)
$(error No se encontro DEVKITARM. Abre una terminal nueva de Linux Mint e intenta de nuevo.)
endif

TOPDIR ?= $(CURDIR)
LOGO_HEADER := $(TOPDIR)/build/wawictrl_logo.generated.h

TARGET := WAWIctrl
APP_TITLE := WAWIctrl for Nintendo 3DS
APP_AUTHOR := soka575-wawa
APP_DESCRIPTION := UDP gamepad controller for Android
ICON := assets/icon.png
APP_ICON := $(TOPDIR)/$(ICON)
export APP_ICON

BANNERTOOL ?= bannertool
MAKEROM ?= makerom
BANNER_IMAGE := assets/banner.png
BANNER_AUDIO := ../assets/audio/banner.wav
RSF_PATH := assets/WAWIctrl.rsf

$(LOGO_HEADER): $(TOPDIR)/../assets/branding/android_foreground.png $(TOPDIR)/tools/png_to_rgb565_header.py
	@python3 "$(TOPDIR)/tools/png_to_rgb565_header.py" "$(TOPDIR)/../assets/branding/android_foreground.png" "$@"

include $(DEVKITARM)/3ds_rules

BUILD := build
SOURCES := source
DATA :=
INCLUDES := source
GRAPHICS :=
GFXBUILD := $(BUILD)

ARCH := -march=armv6k -mtune=mpcore -mfloat-abi=hard -mtp=soft
CFLAGS := -g -Wall -O2 -mword-relocations -ffunction-sections -fdata-sections $(ARCH)
CFLAGS += -I$(CTRULIB)/include -I$(CURDIR)/source -D__3DS__
CXXFLAGS := $(CFLAGS) -fno-rtti -fno-exceptions -std=gnu++11
ASFLAGS := -g $(ARCH)
LDFLAGS = -specs=3dsx.specs -g $(ARCH) -Wl,-Map,$(notdir $*.map)
LIBS := -lctru -lm
LIBDIRS := $(CTRULIB)

# La CIA es independiente: contiene el mismo ELF y aparece directamente en HOME.
.PHONY: cia
cia: all
	@command -v $(BANNERTOOL) >/dev/null 2>&1 || { echo "Falta bannertool. Instala las herramientas 3DS y vuelve a intentar."; exit 1; }
	@command -v $(MAKEROM) >/dev/null 2>&1 || { echo "Falta makerom. Instala las herramientas 3DS y vuelve a intentar."; exit 1; }
	@mkdir -p $(BUILD)
	@$(BANNERTOOL) makesmdh -s "$(APP_TITLE)" -l "$(APP_DESCRIPTION)" -p "$(APP_AUTHOR)" -i "$(APP_ICON)" -f visible -o "$(BUILD)/WAWIctrl.icn"
	@$(BANNERTOOL) makebanner -i "$(BANNER_IMAGE)" -a "$(BANNER_AUDIO)" -o "$(BUILD)/WAWIctrl.bnr"
	@$(MAKEROM) -f cia -target t -exefslogo -o "$(CURDIR)/$(TARGET).cia" -elf "$(CURDIR)/$(TARGET).elf" -rsf "$(RSF_PATH)" -banner "$(BUILD)/WAWIctrl.bnr" -icon "$(BUILD)/WAWIctrl.icn" -major 2 -minor 0 -micro 0
	@echo "CIA generada: $(TARGET).cia"

ifneq ($(BUILD),$(notdir $(CURDIR)))

export OUTPUT := $(CURDIR)/$(TARGET)
export TOPDIR := $(CURDIR)
export VPATH := $(foreach dir,$(SOURCES),$(CURDIR)/$(dir))
export DEPSDIR := $(CURDIR)/$(BUILD)

CFILES := $(foreach dir,$(SOURCES),$(notdir $(wildcard $(dir)/*.c)))
CPPFILES := $(foreach dir,$(SOURCES),$(notdir $(wildcard $(dir)/*.cpp)))
SFILES := $(foreach dir,$(SOURCES),$(notdir $(wildcard $(dir)/*.s)))

ifeq ($(strip $(CPPFILES)),)
export LD := $(CC)
else
export LD := $(CXX)
endif

export OFILES_SOURCES := $(CPPFILES:.cpp=.o) $(CFILES:.c=.o) $(SFILES:.s=.o)
export OFILES_BIN :=
export OFILES := $(OFILES_BIN) $(OFILES_SOURCES)

export INCLUDE := $(foreach dir,$(INCLUDES),-I$(CURDIR)/$(dir)) \
                  $(foreach dir,$(LIBDIRS),-I$(dir)/include) \
                  -I$(CURDIR)/$(BUILD)
export LIBPATHS := $(foreach dir,$(LIBDIRS),-L$(dir)/lib)
export _3DSXDEPS := $(OUTPUT).smdh

.PHONY: all clean cia
all: $(BUILD) $(DEPSDIR)
	@$(MAKE) --no-print-directory -C $(BUILD) -f $(CURDIR)/Makefile $(OUTPUT).3dsx

$(BUILD):
	@mkdir -p $@

ifneq ($(DEPSDIR),$(BUILD))
$(DEPSDIR):
	@mkdir -p $@
endif

clean:
	@echo "Limpiando compilacion anterior..."
	@rm -rf $(BUILD) $(TARGET).3dsx $(TARGET).smdh $(TARGET).elf $(TARGET).lst $(TARGET).cia

else

# Generar el SMDH que Homebrew Launcher necesita junto al 3DSX.
# Se usa la misma identidad visual que la CIA.
$(OUTPUT).smdh: $(APP_ICON)
	@command -v $(BANNERTOOL) >/dev/null 2>&1 || { echo "Falta bannertool. Instala 3ds-bannertool y vuelve a intentar."; exit 1; }
	@$(BANNERTOOL) makesmdh -s "$(APP_TITLE)" -l "$(APP_DESCRIPTION)" -p "$(APP_AUTHOR)" -i "$(APP_ICON)" -f visible -o "$@"

$(OUTPUT).3dsx: $(OUTPUT).elf $(_3DSXDEPS)
$(OFILES_SOURCES): $(LOGO_HEADER)
$(OUTPUT).elf: $(OFILES)

-include $(DEPSDIR)/*.d

endif
