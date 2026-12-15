# Truck day — Phoenix 0.3.3 (build 10)

Park the 2011 F-150, set the parking brake and keep the head unit powered during installation.
**Never run `scripts/install-all.sh` on the truck.** The emulator mock uses the real vendor
service's package ID, `com.syu.ms`. Leave the vendor Bluetooth and CAN apps installed and
enabled; their background dependencies have not been ruled out.

## Before updating

- [ ] Record installed Launcher, HVAC Bar and Android Auto receiver versions, current HOME, overlay and usage access,
      startup preference, saved presets and pairing status. Confirm access to the stock UI
      and keep the last working builds and signing keys available.
- [ ] Confirm **HVAC Bar** has Usage Access in Android's special app access settings.
      Steering routing and recovery from vendor screens depend on it. OTA preserves existing
      access but doesn't grant it if missing. The overlay being visible alone isn't proof.
- [ ] Check free space for the APK download, installation and first-run game data. Confirm
      the unit reports `armeabi-v7a` or `arm64-v8a`. Use a matching signing certificate for
      **each** installed package. If signatures differ, stop; don't uninstall to force an update.
- [ ] Build with the existing `-Pphoenix.update.owner=… -Pphoenix.update.repo=…` settings
      (or equivalent Gradle properties). Omitting them disables future checks in the new
      Launcher. Before distributing, provide the applicable licenses, corresponding source
      and build scripts for the GPL-covered work; see [game licensing](../doom/README.md).
      Never publish personal IWADs, captures or signing keys.

## Install using one route

- **OTA:** In Phoenix Settings → System, use **Check for Launcher updates**, confirm
  Android's installer, then reopen Settings. Run **Check for HVAC Bar updates** and
  **Check for Receiver updates** separately. Confirm each installation. Check About
  for the installed versions, then recheck the receiver to verify it is up to date.
  The receiver button targets Open Headunit, not a custom AUTO package.
  The button first appears in Launcher 0.3.2. For wireless Android Auto, install
  `phoenix-receiver-v0.3.3.apk` (`com.andrerinas.headunitrevived`, build 124).
  The receiver source is in the
  [Phoenix fork](https://github.com/swdimock/open-headunit/tree/phoenix-v0.3.3).
- **ADB alternative:** Check `adb devices -l` and use
  `ANDROID_SERIAL=<truck-serial> bash scripts/truck-install.sh` only if the debug signatures
  match and OTA properties are configured in Gradle. This script installs both debug APKs,
  reapplies overlay access and also installs `build/receiver/aa-receiver-debug.apk` if
  present. Check out `phoenix-v0.3.3` in `../open-headunit` and run
  `bash scripts/build-receiver.sh` from `phoenix-android` first.
  The install script does not change the default HOME.

**For release maintainers:** Include `phoenix-receiver-vX.Y.Z.apk` in the latest
GitHub release. `X.Y.Z` must match the receiver's `-phoenix.X.Y.Z` version suffix.
If the receiver is unchanged, carry forward its APK with the original filename.

## Parked acceptance checks

- [ ] Confirm Launcher and HVAC Bar show 0.3.3, retained preferences and working update checks.
      Check the receiver version in Android App info. Open AUTO with the phone unplugged
      and verify the graphite connection card above the climate strip. Open the receiver
      directly to check the connection chooser. Plug in the phone and verify projection and audio.
      Confirm AUTO / RADIO / PHONE / SETTINGS / DOOM fit on one row and DOOM is excluded
      from Start in. Verify Back, header HOME and HVAC HOME, and the live bottom 140 px
      climate strip on every panel. Check a known working climate control and restore it.
- [ ] **Wireless Android Auto:** Unplug the phone, enable Bluetooth and Wi-Fi, choose
      Settings → Android Auto transport → Wireless, then reopen AUTO. Verify the paired
      phone connects with audio and no TCP retries. Confirm reconnection after ignition wake.
- [ ] **Radio:** From AUX open Radio; verify FM, then reopen on a tuned band without cycling.
      Check the bottom of the frequency digits with station text visible and hidden.
      Check FM1/FM2/AM, Sirius, AUX, power, volume ±, mute indication, RDS and Home
      readout. Test seek ±, tune ± (tap, hold and release), scan, preset recall 1–6 and
      hold-to-store on a spare preset. Restore the original station. Verify DIRECT and
      digits 0–9, TEXT, SOUND, MENU, CLOCK, FOLDER, PHONE, UP/DOWN and OK.
      Record unsupported functions separately from failed commands.
- [ ] Verify a source change doesn't leave `PAFordCarSyncActi` in front. Check steering
      MEDIA → Radio → Android Auto → Radio, with no double band change, repeated navigation
      or delayed AUX switch. With AA already projecting check that the receiver still works.
- [ ] **Phone:** Use the Pixel 10 Pro XL. Check discovery, pairing, connect/disconnect,
      retained pairing, name/PIN and auto-answer status. Avoid Bluetooth reset on a paired
      truck. Allow contact and history sharing on the phone. Sync and search contacts;
      confirm name resolution, history filters and callback. Recents deletion is local;
      sync may restore records. Do not expect it to unpair devices or erase phone history.
- [ ] With a consenting test caller check dial, redial, ring over another panel, answer,
      decline, timer, two-way audio, microphone mute, truck/phone transfer, DTMF and end.
      Verify normal audio returns and `com.syu.bt` doesn't keep focus. Repeat an incoming
      call while AA is projecting; Phoenix must not take over. Disconnect AA and retest.
- [ ] **Game, parked only:** Play bundled Freedoom, check touch, keyboard/gamepad, effects
      and music through SYNC/AUX, mute, pause, HOME and resume. Save, restart and load.
      Optionally import a trusted, legally owned complete IWAD through the document picker.
      Confirm HVAC remains usable and leaving the game silences it. The warning is not a
      vehicle-motion interlock.
- [ ] Check ignition off/on and cold boot: overlay returns, settings persist, no stuck
      controls or unexpected game launch, and AA reconnects with audio as before.

If focus, calls or climate fail, stop testing and use the working stock controls. Record
versions, source, foreground activity and timing; redact personal data before sharing.
For local diagnostics use `scripts/truck-dump.sh` and `scripts/truck-pull.sh` as appropriate
(`docs/captures/`). Don't disable vendor packages to mask a focus problem. For OTA recovery,
rebuild known-good code with a higher version code and newer tag; an older tag will not be
offered by the updater.

**Optional diagnostic, not part of rollout:** If the vendor call UI still takes focus,
first verify the actual activity name and Usage Access. Only on a test unit where
`com.syu.bt` has independently been confirmed UI-only and ADB remains available, the
temporary user-0 test is `adb -s <serial> shell pm disable-user --user 0 com.syu.bt`;
restore immediately with `adb -s <serial> shell pm enable --user 0 com.syu.bt` and
recheck pairing and call audio. This prerequisite is unverified on the truck. Never
disable `com.syu.ms`.
