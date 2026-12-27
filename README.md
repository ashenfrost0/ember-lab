# Ember Lab

Ember Lab is a field notebook and electronics workbench for Android 9 and newer. One debug APK includes ARM and x86 builds in 32-bit and 64-bit variants. The dashboard adapts to phone and tablet widths. Features such as NFC, Bluetooth, GNSS, infrared and USB host depend on the device and its permissions. The vivo T3 5G running Android 16 is the physical test device.

## Download and install

1. On a device running Android 9 or newer, [download the universal APK for Ember Lab 0.3](https://github.com/ashenfrost0/ember-lab/releases/download/v0.3/Ember-Lab-v0.3-universal.apk).
2. Open the downloaded APK from your browser's download list or your Files app.
3. If Android asks, allow that app to install unknown apps. Return to the installer and tap **Install**, then **Open**.

You can also find the APK and its SHA-256 checksum on the [GitHub release page](https://github.com/ashenfrost0/ember-lab/releases/tag/v0.3).

## Vending demo

Open **Vending demo** from the dashboard. This offline simulator uses a fictional machine and simulated payment approvals.

1. Tap **Show faulty example** to display a scripted dispense with no approved payment.
2. Tap **Attempt dispense** to see the protected model reject an unpaid request.
3. Tap **Simulate payment approval**, then **Attempt dispense** twice. The first attempt releases one simulated item. The repeat is blocked because the approval was already used.
4. Tap **Reset demo** before the next walkthrough.

## Start with the phone

Open **Device health** to check the features your device reports. See [the compatibility report](docs/Design.md) for an example. Open **Sensors → Vibration**, then set the phone on a table and compare the RMS with a gentle tap. Try **SDR receiver → Simulation** for a generated moving tone and **USB & ESP32 → Simulate ADC input** for a generated waveform. Open **Experiments** to view, export or delete saved results.

Scroll horizontally for more actions in a row. Use Back to close a tool. Switching away releases foreground instruments, including the serial connection, and can discard live readings. Save first. Only the explicit Save action adds a snapshot to SQLite. Saved items can include tag identifiers, precise location, network names, device addresses and serial text. IR presets use private preferences. IQ recording uses a single temporary file that is replaced on the next capture.

## Build on Windows 11

1. Install Android Studio with SDK Platform 35, Build Tools 34.0.0 and 35.0.0, and Platform Tools. Select JDK 17 for Gradle. In Android Studio open the directory containing this README and sync. Accept SDK licenses locally if prompted. A first build needs internet for Google, Maven Central, JitPack and Gradle. The Gradle 8.11.1 wrapper is included.
2. From PowerShell in this folder run the commands below. Adjust the SDK path to the path shown under SDK Manager. The test suite uses Python 3.11 on PATH for the loopback test. Set EMBER_PYTHON to the Python executable if needed.

```powershell
$env:ANDROID_HOME = "$env:USERPROFILE\Android\Sdk"
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

On macOS or Linux, set `ANDROID_HOME` to the SDK installed by Android Studio and run `./gradlew testDebugUnitTest lintDebug assembleDebug`. Install Python 3.11 and set `EMBER_PYTHON` if it is unavailable as `python3`.

The output is `app/build/outputs/apk/debug/app-debug.apk`. For USB installation, enable Developer options and USB debugging on the Android device, use a data cable and authorize the computer. Use a single connected device.

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" devices -l
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```

Alternatively copy the APK to the phone and open it with the system package installer. Locally generated debug keys can differ. Export saved results before uninstalling any prior build. For distribution use Android Studio’s Generate Signed Bundle / APK flow with your own protected release key. Keep keys outside the repository.

## Add a board

Start with one ESP32-WROOM-32 DevKit, USB data cable and USB-C OTG adapter. Check [wiring and cost](docs/Hardware.md) first. Install Python 3.11 and run from this folder. Put the virtual environment outside the repo. Use the board’s USB-to-UART port. Upload replaces the selected board's existing firmware.

```powershell
python -m venv ..\ember-pio
..\ember-pio\Scripts\python.exe -m pip install platformio==6.2.0
..\ember-pio\Scripts\pio.exe run -d firmware
..\ember-pio\Scripts\pio.exe device list
..\ember-pio\Scripts\pio.exe run -d firmware -e devkit -t upload --upload-port COM5
..\ember-pio\Scripts\python.exe tools\bench.py COM5
```

Replace COM5 with the listed board port. For ESP32-S3-DevKitC-1 use `-e s3`. Close any serial monitor before testing. Disconnect the board from the computer, enable OTG if your Android device has a separate switch, and connect the USB data cable through the adapter. In **USB & ESP32**, choose the matching VID/PID, open serial, grant permission, then open again and tap **Identify Ember** after boot. The board menu appears after a compatible response. See [commands and limits](docs/Protocol.md). Generic USB serial starts without an automatic probe.

## Optional AI on a selected snapshot

Use **Experiments → Inspect → Review for AI analysis**. Edit the preview to remove private values. The limit is 12,000 characters. The app sends the displayed excerpt only after **Send preview to OpenAI**. The response appears in the review panel and is discarded on close. It cannot execute commands. API service requires internet and may incur usage charges. Hardware work and local reports run independently.

1. Connect the phone to the Windows computer via authorized USB debugging. Disconnect OTG equipment first. The Windows relay needs an OpenAI project key in its own process environment. The key stays off Android. Use the [OpenAI quickstart](https://developers.openai.com/api/docs/quickstart) for account access.
2. Start an ADB reverse tunnel and run the relay. The following uses a masked prompt in PowerShell 7 if the environment lacks a key.

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" reverse tcp:18765 tcp:18765
if (!$env:OPENAI_API_KEY) { $env:OPENAI_API_KEY = Read-Host "OpenAI API key" -MaskInput }
python tools\relay.py
```

3. Enter the printed 16-character session code in Ember. The relay binds to loopback only. It calls the Responses API with store disabled, using gpt-4.1-mini by default. Set EMBER_MODEL on Windows for another compatible text model. Model availability depends on project access. Review generated interpretations against measurements.
4. Stop with Ctrl+C and remove the tunnel. Close the shell to discard its session key.

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" reverse --remove tcp:18765
```

The relay test uses a mock and synthetic text. No live API billing or access was tested. [Responses API](https://developers.openai.com/api/docs/guides/text) · [API key safety](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety) · [ADB reverse](https://developer.android.com/develop/ui/views/layout/webapps/access-local-server)

## Project map

- [Architecture, capability report and Flipper comparison](docs/Design.md)
- [Parts, pin maps and circuits](docs/Hardware.md)
- [Serial protocol and lab commands](docs/Protocol.md)
- [Test evidence, bench acceptance and troubleshooting](docs/Validation.md)

The Android app uses Kotlin, Compose, coroutines, SQLite, usb-serial-for-android and ZXing. PlatformIO resolves the Arduino framework, NimBLE-Arduino, Adafruit PN532 and BusIO, MFRC522, Arduino-IRremote, RF24 and RadioLib. Check dependency licenses before redistributing binaries. The repository excludes downloaded libraries, build products, IDE state, keys and local SDK paths.
