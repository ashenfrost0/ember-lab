# EMBER/1 bridge protocol

## USB and capability negotiation

Use a USB-to-UART bridge supported by usb-serial-for-android. Ember firmware uses 115200 baud, 8 data bits, no parity, one stop bit and no flow control. Open the matching VID/PID with Android USB permission. Select the UART socket on an S3 DevKitC-1. Allow two seconds after board boot. The app can open arbitrary supported serial adapters as a generic terminal and probes a device when requested.

Commands are one printable ASCII line with at most 128 characters, followed by LF. CR is ignored. Empty lines produce an error. Replies begin with OK or ERR and end with LF. The Android reader buffers fragmented chunks, drops oversized frames at the next LF and handles several replies per USB read. Keep one request in flight. Only the connected application receives replies. The protocol has no authentication and relies on a physical wired connection.

```text
> HELLO
< OK EMBER/1 devkit INFO ADC IN OUT PWM LOGIC I2C UART RX SPI BLE PN532 NDEF RC522 RDM IR IRRX RF BURST LORA NRF
> ADC
< OK ADC 1273
> PWM 256
< ERR COMMAND_OR_RANGE
```

`devkit` and `s3` identify the board profile. Advertised tokens describe firmware commands. Connected modules still need a successful probe or measurement. Unknown protocol versions leave the app in terminal mode. On an access error or known-session timeout, reopen the port and send HELLO again. Hardware attach/detach triggers refresh. If the first request times out, wait for board boot and retry Identify Ember.

## Commands

| Command | Inputs and response |
|---|---|
| HELLO | Protocol version, board name and available commands |
| INFO | Firmware version and board, uptime, free heap, CPU frequency and active SPI profile |
| ADC | Calibrated ADC driver reading in mV at the GPIO, before Android divider scaling |
| IN | One 0 or 1 sample |
| OUT 0 or 1 | Set dedicated output, OK SET |
| PWM 0…255 | Dedicated 1 kHz channel, duty code, OK SET |
| LOGIC | 128 input samples with nominal 100 µs delay between samples. Scheduling and read overhead add jitter |
| I2C | ACK at 7-bit addresses 08–77 hex on the wired bus, 100 kHz |
| UART A1B2 | Write 1–32 bytes on UART1, 9600 8N1. Each byte is two hex digits |
| RX | Pull up to 32 available UART1 bytes as hex |
| SPI A1B2 | Full-duplex 1–32 bytes, hardware SPI mode 0, 500 kHz, MSB first. Use a dedicated digital lab peripheral |
| BLE | Start publishing **Ember ADC**, a read-only public BLE service, until board reset |
| PN532 | Return UID of a nearby ISO 14443A test tag |
| NDEF | Read a simple short-length NDEF TLV starting at page 4 on a formatted Type 2 tag. Reply is OK NDEF, capacity bytes, UID, message hex |
| NDEF UID HEX | Rewrite a short English NDEF Text record on the matching, writable Type 2 tag, then verify affected pages |
| RC522 | Return UID of a nearby ISO 14443A test tag |
| RDM | Wait for a checksummed 125 kHz reader frame, returns fixed-width ID |
| IR NEC 16 32 | Send an owned appliance command. NEC address and command 0–255. Sony address 0–31 and command 0–127. RC5 address 0–31 and command 0–63 |
| IRRX | Listen up to two seconds. Reply gives decoded protocol, address, command and alternating demodulated timings in µs when detected |
| RF 433920 | CC1101 receive-only measurement, frequency in kHz, reply RSSI in nominal dBm |
| BURST 433920 | Receive-only 64-point RSSI trace with total elapsed µs, approximately 0.5 ms between samples plus SPI overhead |
| LORA 865200 | SX1276 receiver RSSI in nominal dBm, frequency in kHz, fixed receive profile and no packet decode |
| NRF | nRF24L01+ receive-only bench frame, RF24 channel 76, five-byte ASCII pipe EMBER, eight-byte payload, default data rate, auto-ack disabled |

The GPIO output and PWM share a five-second watchdog that starts at the latest set command. The exact time depends on firmware loop availability. Use passive LEDs or instrumentation during bench checks.

Each boot claims the one SPI connector for the first selected SPI driver. NDEF and PN532 share a profile. Power down before changing the installed module and then reboot. Long operations return bounded errors, including ERR FRAME, ERR COMMAND_OR_RANGE, ERR NO_TAG, ERR NO_VALID_FRAME, ERR IR_TIMEOUT and ERR SPI_PROFILE_RESET_REQUIRED. NDEF read accepts up to 128 message bytes. NDEF write supports up to 25 UTF-8 text bytes, checks UID and Type 2 capability bytes, and expects an existing short NDEF TLV starting at page 4. Successful write replaces the message. If power or tag contact is interrupted, the old contents may no longer be readable. Use an expendable, user-owned test tag. RC522 and RDM are UID-only tools.

The 433 MHz firmware hardware profile is 433050–434790 kHz, with 25 kHz steps in the app. Supply a narrower receive window appropriate to your test setup and local requirements. Firmware constrains LoRa monitoring to 865000–867000 kHz. These are engineering limits. Use lab signals or other frequencies you are permitted to monitor. Disconnect antennas or use a shielded test setup where appropriate. [TI CC1101 specifications](https://www.ti.com/product/CC1101) · [Semtech SX1276 specifications](https://www.semtech.com/products/wireless-rf/lora-connect/sx1276)

## BLE ADC

| Item | Value |
|---|---|
| Advertising name | Ember ADC |
| Primary service | 125ed901-0b79-4701-a05f-9a55f76f24bd |
| ADC characteristic | 125ed902-0b79-4701-a05f-9a55f76f24bd |
| Format | 2 bytes, unsigned little-endian mV, updated about four times per second |
| Access | Read. Available to nearby devices while the board is advertising |
| Android path | Bluetooth → BLE → Ember ADC → Open GATT → characteristic → Read or Poll |

An independently powered board can continue advertising after the phone disconnects. Reset the board to end exposure. Use the BLE meter with lab data only.

## SDR and optional relay

The Android SDR screen opens a localhost rtl_tcp-compatible CU8 stream on port 1234. It requests sample-rate command 2 and tune command 1 using network byte order, accepts a standard RTL0 dongle header or a headerless driver stream, and records unsigned interleaved I/Q without a container. Sample format and rate depend on the driver. Its FFT uses 1024 windowed samples at a requested 240 kS/s. [Android rtl_tcp driver integration](https://github.com/signalwareltd/rtl_tcp_andro-/blob/master/README.md)

For AI review, the app connects to port 18765 through ADB reverse. The loopback relay and app exchange fresh challenges and authenticate the selected message with a random per-process session code and HMAC-SHA-256. The app limits the text to 12,000 characters and the relay limits it to 48,000 UTF-8 bytes. The relay sends the authorized preview over HTTPS. No key, cookies or OpenAI credentials are stored on the handset.
