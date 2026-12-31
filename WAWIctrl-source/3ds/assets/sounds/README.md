# WAWIctrl 3DS sound assets

Put the seven user-authored files in this directory. The runtime reads the same names from `sdmc:/3ds/WAWIctrl/sounds/`.

- `connection_success.wav` — receiver connection confirmed
- `disconnect.wav` — receiver disconnected or ACK timeout
- `search_receivers.wav` — receiver discovery started
- `click.wav` — menu option selected
- `back.wav` — back action
- `gamepad_button.wav` — physical or touchscreen gamepad button
- `close.wav` — app exit

Format: PCM WAV, 16-bit, mono or stereo, 8–48 kHz, up to one second. The app normalizes quieter clips during load. Missing files fall back to built-in temporary tones.

After adding/changing files, copy them to the SD card. No 3DS build is required.
