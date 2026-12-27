# Architecture and compatibility

## System

```mermaid
flowchart LR
    UI["Android · Compose dashboard"] --> Native["Native Wi-Fi, Bluetooth, NFC, IR, sensors"]
    UI --> Network["Local interfaces and selected-host diagnostics"]
    UI --> Host["USB Host and serial driver"]
    Host <-->|"EMBER/1 ASCII · 115200"| ESP["ESP32 or ESP32-S3"]
    ESP --> Pins["ADC, GPIO, UART, I²C, SPI, IR"]
    ESP --> Peripherals["One SPI peripheral"]
    ESP -->|"Opt-in BLE ADC service"| Native
    UI --> DSP["FFT, waterfall, envelope, audio"]
    DSP <-->|"Local CU8 IQ stream"| SDR["External USB SDR driver"]
    UI --> Data["SQLite snapshots, file picker exports"]
    Data -->|"Edited preview · explicit send"| Relay["Windows loopback relay via USB ADB"]
    Relay -->|"HTTPS · Responses API"| Model["OpenAI"]
```

The dashboard discovers independently installed tools with the `lab.ember.TOOL` intent. An extension is an exported Android activity that declares that action and the DEFAULT category. The package name appears before launch. Each extension supplies its own permissions and UI. The dashboard sends no experiment data. The built-in tools are grouped in Kotlin files by subsystem and built into one APK.

Foreground tools use Android callbacks, bounded buffers and coroutines. The foreground lifecycle stops sensor listeners, scans, USB polling and IQ streaming when the instrument is no longer visible. GATT serializes reads and writes, and the USB bridge waits for a reply before issuing the next polling command. Reports and IR presets stay on device during normal use. Android Storage Access Framework provides explicit exports. The optional Windows relay sends only the reviewed report text for analysis.

## vivo T3 5G India variant

| Capability | Evidence | Ember behavior |
|---|---|---|
| Android, SoC | Vivo lists Funtouch OS 14 at launch and Dimensity 7200 | APK targets API 35, requires Android 11 or newer, reports the installed OS |
| Wi-Fi | Vivo lists 2.4 and 5 GHz | Access point snapshot, channel counts, advertised security flags and connected RSSI |
| Bluetooth | Vivo lists Bluetooth 5.3. Windows enumerated the handset as a Bluetooth device | Classic discovery and classification, BLE advertisement capture and GATT. Runtime permissions apply |
| USB-C OTG | Vivo lists host support | Android reports USB host feature and enumerates attached VID/PID. Bridge and SDR still require physical tests |
| NFC / FM | Both listed as unsupported | Use a PN532 for supported Type 2 tags and a USB SDR for permitted AM/FM reception |
| IR | Vivo page leaves IR unspecified | App calls ConsumerIrManager. Use the ESP32 emitter and receiver if the handset lacks an emitter |
| Accelerometer, gyro, compass, ambient light, proximity | Listed by Vivo | Runtime sensor list, data, orientation and magnetic heading where rotation vector is exposed |
| GNSS | GPS, BeiDou, GLONASS, Galileo and QZSS listed | Android GPS provider, location and horizontal accuracy, hardware fix dependent |
| Camera and microphone | Cameras listed. Windows registered Bluetooth hands-free audio | System camera capture for QR. Android microphone level, dBFS |
| GPIO, LF RFID, independent Sub-GHz and IQ | Requires external hardware for this design | USB and BLE paths described in the hardware and protocol guides |

The HP Victus reported an Intel Core i5-13420H, 16 GB memory, JDK 17 and Android SDK platforms 35 and 36. Windows Bluetooth names confirm enumeration only. ADB did not list a connected handset during the work. The installed Android build, permissions and actual sensor accuracy remain unmeasured. [Vivo India specifications](https://www.vivo.com/in/products/param/t3-5g) · [Android Wi-Fi scanning rules](https://developer.android.com/develop/connectivity/wifi/wifi-scan) · [Android USB Host](https://developer.android.com/develop/connectivity/usb/host)

## Flipper Zero comparison

| Capability | Ember on vivo T3 | Stock Flipper Zero |
|---|---|---|
| Sub-GHz | USB CC1101, narrow profile with RSSI sweeps and envelope timing. USB SDR for general IQ | Built-in sub-GHz module with multiple regional profiles |
| 13.56 MHz NFC | PN532 accessory required for the vivo | Built-in |
| 125 kHz RFID | RDM6300 for EM4100-compatible tag reads | Built-in reader with more protocol coverage |
| IR | ESP32 with emitter and demodulating receiver, NEC/Sony/RC5 or Android emitter when present | Built-in bidirectional IR with additional protocols |
| iButton | Unimplemented | Built-in contacts |
| GPIO | USB external bridge with 3.3 V logic and basic analog input | Header pins on device |
| Wi-Fi/BLE | Integrated Wi-Fi diagnostics and Android BLE tooling | Built-in BLE, Wi-Fi via accessory |
| Sensors, navigation, camera | Android sensors, GNSS, microphone and QR camera | No comparable phone sensor, camera or GNSS suite |
| Display and recording | Phone screen, local snapshots, FFT, waterfall, CSV and IQ exports | 128×64 display and microSD support |
| Portability | Phone plus separate peripherals and cables. Powered hub may help with SDR | Pocket-size integrated instrument with physical controls |

The phone offers a larger display, more memory and compute for visualization and DSP. Flipper integrates the radio hardware and power system in a single enclosure. [Flipper Zero hardware specifications](https://docs.flipper.net/zero/development/hardware/tech-specs)

## Coverage and limits

- Android Wi-Fi scan updates follow platform throttles. Channel counts are access point counts by primary channel. They do not measure airtime utilization. Local network inventory lists the phone’s interfaces, addresses, gateways, DNS and network flags. DNS, ping, traceroute and TLS target one selected host at a time. Traceroute depends on the system binary. TLS verifies the hostname and certificate chain using the Android trust store.
- BLE sensor graphs interpret the first one or two bytes as an unsigned value. Other formats need device-specific decoding. ESP32 BLE publishes ADC data only when requested over USB. Board control uses USB. Native NFC can write NDEF Text on compatible tags. PN532 support on the vivo handles the limited Type 2 layout in the protocol guide.
- IR profiles save individual buttons. Native sends depend on Android’s transmitter and carrier range. The external receiver captures demodulated marks and spaces. Use a receiver matched to the carrier.
- CC1101 and SX1276 commands measure received power. The firmware has no radio transmit command. nRF24 uses a fixed receive-only lab pipe and expects an existing owned transmitter. The CC1101 timing trace is a short RSSI envelope. SDR supports IQ-based OOK and 2-FSK hints, whose thresholds can misclassify noise and other signals.
- SDR requires a compatible local driver and dongle. Audio demodulation is elementary mono AM/FM for lab inspection. IQ captures use 8-bit interleaved I/Q at the requested 240 kS/s. FFT power is relative dBFS, not calibrated dBm. Apparent Doppler includes receiver drift and binning. A stable source and reference clock are required for quantitative results.
- The camera path captures stills for QR. The mic reports level, and the sensor graph renders one channel at a time while CSV includes all sampled values. Android versions and vendor firmware govern sensor availability.
- GPIO logic is a short approximate 10 kHz capture. It cannot substitute for a calibrated logic analyzer or scope. The app reports ADC millivolts with a manual calibration multiplier. The output watchdog returns OUT and PWM low about five seconds after the latest output command. A blocking peripheral command can delay that cutoff. Never use it as a safety interlock.

See [validation](Validation.md) for the hardware checks across the original development phases.
