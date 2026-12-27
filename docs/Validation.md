# Validation and troubleshooting

## Automated coverage

| Check | Expected result |
|---|---|
| Gradle wrapper, Android SDK 35, JDK 17 | Debug APK assembles from fresh source |
| Android lint | Completes without errors. Version freshness checks may warn about pinned build dependencies and target SDK |
| JVM unit tests | Channel mapping, host and hex validation, RMS, IR pulse timing and RF bounds |
| Serial integration test | Fragmented and oversized replies, capability negotiation and malformed outbound frames |
| SDR loopback | Real TCP socket, command order, signed FFT offset, classification hints and demodulation |
| Analysis relay integration | Kotlin client exchanges an authenticated synthetic report with a separate mocked Python relay process |
| PlatformIO build | ESP32 DevKit and ESP32-S3 compile and link |
| APK verification | APK signature and package metadata inspected locally |

There were nine JVM tests. Android hardware, firmware flashing, radio measurements, the app UI on the target handset, and live OpenAI requests require separate validation. The Windows Bluetooth entry supplied model evidence but ADB had no attached target. The supplied emulator-free tests verify code paths and synthetic inputs only. Use these steps to record hardware outcomes before deployment.

## Bench acceptance by phase

| Phase | Checklist |
|---|---|
| 1 · Capabilities | Open Device health. Record model, Android version, battery, USB host, sensor list, NFC and IR. Compare to the India variant report. Check motion readings at rest and during a small rotation |
| 2 · Native tools | Enable Wi-Fi and precise Location. Request a scan beside your own AP. Confirm BSSID, frequency, channel and RSSI. Move farther away and compare connected RSSI. Run DNS, ping and TLS against a host you control. Check TLS success and certificate details against that host. Try a known QR image, a small file hash and GPS outdoors. Test CSV export |
| 3 · USB/BLE | Upload the matching firmware. Run tools/bench.py on an otherwise disconnected board. With OTG on the phone, open the VID/PID and identify. Unplug while the meter runs, then reconnect. Enable BLE ADC deliberately and compare GATT reading with USB ADC and a meter |
| 4 · Electronics | Use the protected circuits in Hardware. Read digital low and high. Confirm PWM duty with a scope and verify output timeout. Feed known low-voltage ADC values. Try a pull-up-equipped 3.3 V I²C device. For UART loopback wire RX1 to TX1, send a few bytes and read them with RX. Check SPI against a known digital peripheral |
| 5 · Tags and IR | Connect one module per boot and compare known lab-tag UIDs. On PN532, use an unlocked formatted Type 2 tag with a short NDEF Text record at page 4. Read it, replace with a disposable value and read again. Check wrong-tag rejection by moving the tag out of field and presenting a second one before the write. Validate NEC, Sony and RC5 with owned remotes and carrier-matched receivers |
| 6 · RF and SDR | Attach the matched receive module and verify the noise floor. With a low-level known lab source at a permitted frequency, compare signal-on versus signal-off. Run an RSSI sweep and capture the burst trace. Test LoRa RSSI or nRF24 only with the corresponding owned bench source. Connect the RTL-SDR via the driver, tune to a permitted source and check frequency with a known reference |
| 7 · Visualization | In simulation, verify the moving FFT peak and waterfall and generated ADC plots. With a real SDR, record one second and verify a 480,000-byte CU8 file. Reopen the CSV to confirm headers and units. Check apparent shift using two known source offsets. Exercise AM and FM at low speaker volume |
| 8 · Packaging | Verify version and signature. Install on the phone. Save/export a snapshot, reopen the app and inspect it. Check stop, disconnect, denial and timeout states. Run Android profiler during live spectra and confirm work releases when inactive |
| Optional AI | Start your authorized Windows relay and ADB reverse. Use a disposable synthetic report. Compare the preview with the text actually submitted. Try a wrong relay code and a stopped relay, then close the review. Run the included mock test for a zero-billing check |

## Common symptoms

| Symptom | What to check |
|---|---|
| ADB device list empty | Use a data cable, phone USB debugging, an unlocked screen and the authorization prompt. Check Device Manager for the ADB interface |
| Board missing in Android | Enable OTG on the vivo if the option is present. Check host adapter and cable. Tap Refresh USB. For S3 use the USB-UART port |
| Permission prompt completed but still disconnected | Tap Open serial again to query the Android USB permission. Android may forget permission after unplugging |
| HELLO times out or returns gibberish | Wait for reset, use 115200, close terminal on Windows, verify firmware and port. For a blocked instrument command try disconnecting, wait for its timeout and reconnect |
| PlatformIO upload fails | Correct board environment, COM port, data cable, closed monitor, and BOOT/EN procedure for the exact board |
| Wi-Fi stays cached | Android may throttle foreground requests. Enable Wi-Fi and precise Location. Wait, scan again and compare timestamps |
| GATT returns empty or rejects a characteristic | Check permissions, pairing expectations and advertised properties. Try a known BLE peripheral. Exit and reconnect after a timeout |
| NFC/IR adapter absent | Use the matching external module. Confirm switches, pinout, supply and common ground |
| PN532 NDEF read fails | Check SPI mode and use a formatted Type 2 test tag with short NDEF as its first TLV. Other layouts can still return UID using PN532 |
| RF module unresponsive | Check band-specific module, SPI and shared ground, antenna and decoupling, then power-cycle when changing modules |
| SDR disconnects or spectrum appears wrong | Use a powered OTG hub, check driver device and data format, close other SDR clients and confirm requested center/sample rate |
| Unexpected flat ADC/logic | Verify input and ground at the actual GPIO. Confirm input scale and divider before changing source voltage |
| Relay fails | Confirm Python relay is running and printed a fresh code, the ADB reverse port exists and the API project supports the model. HTTP 401 indicates auth trouble. HTTP 429 can indicate rate or quota limits |
| Windows clean reports locked files | Close any IDE build or lint process holding them, stop the Gradle daemon, or extract a fresh source copy and run the wrapper there |

Always record the physical device, board revision, firmware build, adapter, module, test stimulus and observed result in a saved experiment.
