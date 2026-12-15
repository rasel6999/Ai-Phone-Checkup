# AI Phone Checkup

Android app for checking a used phone before buying or selling it, made for a repair shop.
It finds signs of a replaced screen or battery, a fake or modified phone, and tests every part,
then gives a report with a QR code the buyer can scan.

## What it checks

**Identity**
- Official device: Android key attestation. The secure chip signs the bootloader lock state,
  verified boot state, patch level and (Android 12+) brand and model. The chain must end at
  Google's attestation root; Google's revocation list is checked when online.
- Software: root (su, Magisk, KernelSU…), test-keys or debug builds, unlocked bootloader,
  Samsung Knox warranty bit, build fingerprint that doesn't match the brand.
- Clone check: chip and camera count against the model reference; attested model against `Build.MODEL`.
- IMEI: typed from *#06# (apps can't read it on Android 10+). Check digit, known fake numbers,
  TAC against the shop's list. Blacklist status needs a paid GSMA service and is not checked.

**Display**: touch controller name, highest refresh rate, HDR and fingerprint against the model
reference; black/white/RGB/grey screens; touch grid; multi-touch; fingerprint test.

**Battery**: capacity estimate from the fuel gauge vs design capacity, cycle count (Android 14+),
missing gauge data (copy batteries), load test with voltage chart, charging port.

**Sound**: loudspeaker, earpiece, both microphones with playback, headphones left and right
separately (3.5 mm, USB-C, Bluetooth), headset mic.

**Camera and more**: back and front camera, flashlight, vibration, volume/power/headset buttons,
sensors (accelerometer, gyroscope, compass, proximity, light, barometer), SIM, Wi-Fi, Bluetooth, NFC.

**Report**: QR code with the summary, full text report to share, full device details.

All "replaced" findings are worded as "likely": software can only give hints.

## Model reference database

`androidApp/src/main/assets/devices.json` holds a few example models (from spec sheets, not
verified on real phones). The real value comes from the shop: open **Shop reference** on a
phone you know is original and tap **Save as original reference**. That stores its touch
controller, refresh rate, HDR, chip, camera count, battery capacity and IMEI model code (TAC).
Export the list and send it to the developer to bundle it into the next version, or import it
on another shop phone.

## Not done yet

- Play Integrity (Google Play certification verdict). It needs the app in Play Console, a Google
  Cloud project and a small server to decode the verdict. Key attestation already gives the
  hardware-level answer offline.
- Bluetooth headset microphone, stereo speaker left/right, camera lens-by-lens test.

## Build

GitHub Actions builds the APK on every push and publishes it on the Releases page as
"Build N" (`AI-Phone-Checkup.apk`, release build signed with the debug key so it installs directly).

```bash
./gradlew :androidApp:assembleDebug
```

Requirements: JDK 17+, Android SDK (compile SDK 37). minSdk 26 (Android 8).

## Credits

Ideas from FP2-Checkup (Fairphone) and CapacityInfo; no code copied. QR codes by ZXing (Apache-2.0).


## AI helper (serverless)
Home > AI helper. The shop types its own API key (OpenAI or any OpenAI-compatible API: address and model are editable).
The key is stored only in the app's private storage on that phone, never in the APK or this repo.
- Explain the result: plain-language bullets and a buy / buy with care / better not verdict.
- Price estimate: fair used price range in OMR.
- Photo check: pick or take a photo of the body or screen; the AI lists cracks, dents, burn-in and signs of opening.
- Ask anything about the tested phone.
The offline "Easy summary" on the Report screen works without AI or internet.
