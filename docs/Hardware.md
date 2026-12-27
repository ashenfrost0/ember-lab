# Hardware and wiring

## Budget in India

Planning allowances in INR for one module each, excluding shipping. Prices vary by clone, kit, antenna, connector, seller and stock. These are budget estimates, with Indian catalogues linked for comparison. A basic ESP32-WROOM bench with an OTG adapter, data cable and jumper kit comes to roughly **₹610–1,370**. Reuse a data cable when possible. Buy one SPI peripheral for a first experiment.

| Item | ₹ | Electrical interface and purpose | Firmware and Android path | Important constraint |
|---|---:|---|---|---|
| ESP32 DevKit, WROOM-32, 4 MB | 320–650 | USB 5 V in, 3.3 V logic, UART bridge | PlatformIO devkit, USB serial or read-only BLE ADC | Avoid WROVER boards using pins 16/17 for PSRAM |
| ESP32-S3-DevKitC-1, 8 MB | 650–1,450 | USB 5 V in, 3.3 V logic, UART bridge | PlatformIO s3, USB serial or BLE ADC | Use the UART socket, check pin labels and flash size |
| CC1101, 433 MHz matched board | 250–650 | 3.3 V SPI, power and timing samples | RadioLib RF / BURST, USB plots | Match antenna and network to 433 MHz, receive only |
| PN532 breakout with SPI switch | 450–1,000 | Choose a 3.3 V supply and logic compatible version, ISO 14443A test tag | Adafruit PN532, command PN532, USB UID | Set SPI switches while unpowered, verify module labels |
| MFRC522 / RC522 | 80–200 | 3.3 V SPI, ISO 14443A test tag | MFRC522, RC522, USB UID | SDA label acts as chip select in SPI mode |
| RDM6300 + coil | 220–550 | 5 V supply, serial 9600, 125 kHz EM4100 test tag | RDM frame check, USB ID | Check TX level, use divider on 5 V TX |
| nRF24L01+ basic module | 90–250 | 3.3 V SPI, lab receiver | RF24, NRF, USB fixed 8-byte packet | Fit local 10 µF and 100 nF decoupling, auto-ack off |
| SX1276 breakout matched to 865 MHz | 550–1,400 | 3.3 V SPI, LoRa receiver power | RadioLib, LORA, USB RSSI | Check frequency matching, firmware measures power only |
| RTL-SDR USB receiver | 1,800–6,500 | USB 5 V, IQ data | External Android iqsrc / rtl_tcp driver, SDR receiver | Powered OTG hub if unstable, antenna input rating applies, bias tee off |
| 940 nm IR emitter + transistor | 25–100 | 3.3 V control into NPN stage, regulated 5 V LED rail | IRremote, IR command over USB | Current-limited low-power test circuit below |
| TSOP38238 receiver | 35–120 | 3.3 V, active-low demodulated output | IRremote, IRRX, USB timing graph | 38 kHz nominal, use matched module for other carriers |
| USB-C OTG adapter | 90–250 | Type-C host to USB-A female, USB data and VBUS | Android USB Host, no firmware | Data-capable OTG adapter, verify host mode |
| USB-to-UART CP2102 or CH340 | 100–320 | USB 5 V in, 3.3 V TTL signals | usb-serial-for-android, ASCII terminal | Check signal level separately from VCC jumper |
| USB data cable | 80–220 | USB-A to board socket | Bridge serial | Charge-only cables fail enumeration |
| Breadboard, jumper and passive kit | 120–250 | Low-voltage prototyping | GPIO, PWM, ADC | Check power rail continuity first |

[Indian ESP32 catalogue](https://robu.in/product-category/espressif-dev-boards-and-modules/) · [RC522](https://robu.in/product/rc522-rfid-card-reader-module-13-56mhz/) · [RF modules](https://robu.in/product-tag/rf/) · [RTL-SDR kits](https://robu.in/brand/rtl-sdr/)

## Board diagrams

Use printed GPIO numbers. Confirm the pinout of the exact board revision before wiring. Power down before rewiring, connect grounds first and use a single power source for each rail. The diagrams assume 3.3 V logic throughout. Keep breadboard wiring short. Use isolated, current-limited low-voltage sources. Keep live mains, vehicle circuits and energized unknown signals away from the bench.

```text
Android USB-C ─ OTG host ─ USB data cable ─┬─ DevKit USB-UART ─ UART0 ─ ESP32
                                          ├─ S3 USB-UART ───── UART0 ─ ESP32-S3
                                          ├─ CP2102 / CH340 ── TTL target
                                          └─ RTL-SDR + antenna ─ Android IQ driver

Select one path or a compatible powered hub with backfeed protection.
USB carries VBUS, D+, D− and ground through standard intact connectors.
Generic 3.3 V UART adapter TX → target RX, RX ← target TX, GND ↔ GND.
Leave adapter VCC open on an independently powered target.
```

| Net | ESP32 DevKit | S3 | Connect to |
|---|---:|---:|---|
| ADC | 34 | 4 | Protected divider below |
| IN | 32 | 7 | 0–3.3 V digital input, external 10 kΩ pull-down |
| OUT | 13 | 5 | Test LED with 1 kΩ series resistor to ground |
| PWM | 14 | 6 | 1 kHz output, same LED circuit or high-impedance scope |
| RX1 / TX1 | 16 / 17 | 1 / 2 | UART peripheral TX / RX respectively |
| SDA / SCL | 21 / 22 | 8 / 9 | 100 kHz I²C, each pulled up to 3.3 V via 4.7 kΩ if absent |
| SCK / MISO / MOSI | 18 / 19 / 23 | 12 / 13 / 11 | CLK, module output, module input |
| CS | 27 | 10 | One active-low selection |
| IRQ / AUX / RST | 26 / 25 / 33 | 14 / 15 / 16 | Per-module auxiliary pins below |
| IR TX / RX | 4 / 35 | 17 / 18 | Transistor drive / TSOP output |

[ESP32 DevKitC guide](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32/esp32-devkitc/user_guide.html) · [S3 DevKitC-1 guide](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide_v1.1.html)

### One SPI board at a time

Each row is a complete wiring path using the net table above. Connect 3V3 and GND to the module’s corresponding power pins. Fit a 100 nF capacitor near VCC. Add the antenna recommended by the breakout supplier. Unused auxiliary lines remain open. First SPI operation selects the driver until reset. Use raw SPI only with a dedicated non-radio digital test peripheral.

```text
ESP net    SCK   MISO     MOSI    CS       IRQ     AUX     RST
CC1101     SCLK  SO/GDO1  SI      CSn      GDO0    GDO2    —
PN532      SCK   MISO     MOSI    SSEL     —       —       —
RC522      SCK   MISO     MOSI    SDA/SS   —       —       RST
nRF24L01+  SCK   MISO     MOSI    CSN      —       CE      —
SX1276     SCK   MISO     MOSI    NSS      DIO0    DIO1    RESET
SPI test   SCK   SDO      SDI     CS       —       —       —
```

[TI CC1101](https://www.ti.com/product/CC1101) · [PN532 SPI](https://learn.adafruit.com/adafruit-pn532-rfid-nfc/breakout-wiring) · [nRF24L01+](https://devzone.nordicsemi.com/cfs-file/__key/communityserver-discussions-components-files/4/nRF24L01P_5F00_PS_5F00_v1.0.pdf) · [Semtech SX1276](https://www.semtech.com/products/wireless-rf/lora-connect/sx1276)

### Digital and analog circuits

```text
OUT or PWM ─ 1 kΩ ─ LED anode → cathode ─ GND
IN ─ 10 kΩ ─ GND                 IN ─ push button ─ 3V3

Isolated 0–5 V DC ─ 10 kΩ ─┬─ 1 kΩ ─┬─ ADC
                            │         ├─ 100 nF ─ GND
                          10 kΩ       ├─ Schottky anode → cathode 3V3
                            │         └─ Schottky cathode ← anode GND
                           GND
```

The equal divider gives 2.5 V at 5 V input. Use 1% resistors. Power the ESP before applying input and remove input before disconnecting power. Clamps handle minor transients only. Check the divider midpoint with a meter first. Enter 2.0 for the multiplier, then calibrate with a known source using applied millivolts divided by unscaled ADC millivolts. Readings near the converter limits can be nonlinear. Drive loads through appropriate external drivers. [Espressif ADC reference](https://docs.espressif.com/projects/esp-idf/en/stable/esp32/api-reference/peripherals/adc/index.html)

### Low-frequency reader and infrared

```text
RDM6300 ANT1 / ANT2 ─ supplied loop
RDM6300 VCC / GND ─ regulated 5 V / shared ground
5 V TX ─ 10 kΩ ─┬─ RX1        RDM RX unused
                └─ 18 kΩ ─ GND

5 V ─ 220 Ω ─ 940 nm LED anode → cathode ─ NPN collector
IR TX ─ 2.2 kΩ ─ NPN base                 NPN emitter ─ GND
                  └─ 47 kΩ ─ GND

TSOP38238 pin 1 OUT ─ IR RX
          pin 2 GND ─ GND
          pin 3 VS  ─ 3V3       100 nF between VS and GND
```

At 5 V the UART divider gives approximately 3.21 V. A measured 3.3 V logic TX can feed RX1 directly. Confirm markings for the transistor package, TSOP orientation and module version. Use an LED rated for at least 20 mA continuous and a small-signal NPN such as a 2N3904. With 1.2 V LED drop and 0.2 V saturation, the estimate is 16 mA. Aim at an owned appliance from close range. [RDM6300 module](https://handsontec.com/dataspecs/module/RDM6300.pdf) · [TSOP382 series](https://www.vishay.com/docs/82491/tsop382.pdf)
