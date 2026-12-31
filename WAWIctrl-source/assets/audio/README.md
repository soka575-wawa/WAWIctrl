# Shared WAWIctrl audio sources

These WAV files are source assets for the Nintendo 3DS executable.

- `banner.wav` is passed to bannertool when generating the 3DS HOME Menu banner.
- The other ten WAV files are embedded in the executable through `3ds/source/audio_assets.s`; `main.c` uses them for menu navigation, controller feedback, receiver search, connection/disconnection and the credits easter egg.

The build references these files from the 3DS Makefile and assembly source. They are not copied to the SD card, and moving them here does not remove or change their runtime use.
