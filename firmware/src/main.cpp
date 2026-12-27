#include <Arduino.h>
#include <Wire.h>
#include <SPI.h>
#include <NimBLEDevice.h>
#include <Adafruit_PN532.h>
#include <MFRC522.h>
#include <RF24.h>
#include <RadioLib.h>
#define DECODE_NEC
#define DECODE_SONY
#define DECODE_RC5
#define IR_SEND_PIN_VARIABLE
#include <IRremote.hpp>

#if CONFIG_IDF_TARGET_ESP32S3
const char *board = "s3";
constexpr int adcPin=4, inputPin=7, outputPin=5, pwmPin=6, rxPin=1, txPin=2;
constexpr int sda=8, scl=9, clk=12, miso=13, mosi=11, cs=10;
constexpr int irq=14, aux=15, rst=16, led=17, receiver=18;
#else
const char *board = "devkit";
constexpr int adcPin=34, inputPin=32, outputPin=13, pwmPin=14, rxPin=16, txPin=17;
constexpr int sda=21, scl=22, clk=18, miso=19, mosi=23, cs=27;
constexpr int irq=26, aux=25, rst=33, led=4, receiver=35;
#endif
String attachment;
NimBLECharacteristic *meter = nullptr;
uint32_t lastOutput = 0;
bool driving = false;

void releaseOutputs() {
    ledcWrite(2,0);
    digitalWrite(outputPin,LOW);
    driving=false;
}

void advertiseMeter() {
    if (!meter) {
        NimBLEDevice::init("Ember ADC");
        auto service=NimBLEDevice::createServer()->createService("125ed901-0b79-4701-a05f-9a55f76f24bd");
        meter=service->createCharacteristic("125ed902-0b79-4701-a05f-9a55f76f24bd",NIMBLE_PROPERTY::READ);
        service->start();
        NimBLEDevice::getAdvertising()->addServiceUUID(service->getUUID());
        NimBLEDevice::getAdvertising()->start();
    }
    Serial.println("OK BLE ADC_PUBLIC_UNTIL_RESET");
}

bool hexBytes(const String &s, uint8_t *bytes) {
    if (s.length()<2 || s.length()>64 || s.length()%2) return false;
    for (unsigned i=0;i<s.length();i+=2) {
        if (!isxdigit(s[i]) || !isxdigit(s[i+1])) return false;
        bytes[i/2]=strtoul(s.substring(i,i+2).c_str(),nullptr,16);
    }
    return true;
}
void printHex(uint8_t *bytes, int count) {
    for (int i=0;i<count;i++) Serial.printf("%02X",bytes[i]);
    Serial.println();
}
int number(const String &s) {
    if (!s.length() || s.length()>6) return -1;
    for (unsigned i=0;i<s.length();i++) if (!isdigit(s[i])) return -1;
    return s.toInt();
}
bool claim(const String &name) {
    if (attachment.length() && name!=attachment) {
        Serial.println("ERR SPI_PROFILE_RESET_REQUIRED");
        return false;
    }
    attachment=name;
    return true;
}
void setup() {
    Serial.begin(115200);
    Serial1.setTimeout(200);
    Serial1.begin(9600,SERIAL_8N1,rxPin,txPin);
    pinMode(inputPin,INPUT);
    pinMode(outputPin,OUTPUT);
    ledcSetup(2,1000,8);
    ledcAttachPin(pwmPin,2);
    releaseOutputs();
    Wire.begin(sda,scl,100000);
    pinMode(cs,OUTPUT);
    digitalWrite(cs,HIGH);
    SPI.begin(clk,miso,mosi,cs);
    pinMode(led,OUTPUT);
    digitalWrite(led,LOW);
}
bool selectPn(Adafruit_PN532 &reader,uint8_t *uid,uint8_t &count) {
    reader.begin();
    if (!reader.getFirmwareVersion() || !reader.SAMConfig()) {
        Serial.println("ERR PN532");
        return false;
    }
    reader.setPassiveActivationRetries(2);
    if (!reader.readPassiveTargetID(PN532_MIFARE_ISO14443A,uid,&count,900)) {
        Serial.println("ERR NO_TAG");
        return false;
    }
    return true;
}

Adafruit_PN532 pn532(cs,&SPI);

void tagRead(bool pn) {
    uint8_t uid[10]={}, count=0;
    if (pn) {
        if (!selectPn(pn532,uid,count)) return;
    } else {
        static MFRC522 reader(cs,rst);
        reader.PCD_Init();
        if (reader.PICC_IsNewCardPresent() && reader.PICC_ReadCardSerial()) {
            count=reader.uid.size;
            memcpy(uid,reader.uid.uidByte,count);
            reader.PICC_HaltA();
        }
    }
    if (!count || count>10) Serial.println("ERR NO_TAG");
    else {
        Serial.print("OK UID ");
        printHex(uid,count);
    }
}

void type2Ndef(const String &argument) {
    uint8_t uid[10]={}, count=0;
    if (!selectPn(pn532,uid,count)) return;

    uint8_t cc[4]={}, locks[4]={};
    if (count!=7 || !pn532.ntag2xx_ReadPage(3,cc) ||
        !pn532.ntag2xx_ReadPage(2,locks) || cc[0]!=0xE1 ||
        (cc[1]>>4)!=1 || cc[2]<4 || (cc[3]>>4)!=0) {
        Serial.println("ERR TYPE2_NDEF_REQUIRED");
        return;
    }
    const int capacity=cc[2]*8;
    uint8_t contents[132]={};
    if (!pn532.ntag2xx_ReadPage(4,contents) || contents[0]!=0x03 ||
        contents[1]==0xFF || contents[1]>128 || contents[1]+2>capacity) {
        Serial.println("ERR UNSUPPORTED_NDEF_LAYOUT");
        return;
    }
    if (argument.isEmpty()) {
        int length=contents[1];
        for (int i=4;i<length+2;i+=4) {
            if (!pn532.ntag2xx_ReadPage(4+i/4,contents+i)) {
                Serial.println("ERR NDEF_READ");
                return;
            }
        }
        Serial.printf("OK NDEF %d ",capacity);
        for (int i=0;i<count;i++) Serial.printf("%02X",uid[i]);
        Serial.print(" ");
        printHex(contents+2,length);
        return;
    }

    const int split=argument.indexOf(' ');
    uint8_t expected[32]={}, msg[32]={};
    const String target=argument.substring(0,split);
    const String data=split>0 ? argument.substring(split+1) : "";
    const int length=data.length()/2;
    if (target.length()!=14 || !hexBytes(target,expected) ||
        memcmp(uid,expected,count) || !hexBytes(data,msg) ||
        length<8 || msg[0]!=0xD1 || msg[1]!=1 || msg[2]!=length-4 ||
        msg[3]!='T' || msg[4]!=2 || msg[5]!='e' || msg[6]!='n' ||
        locks[2] || locks[3] || cc[3] || length+3>capacity) {
        Serial.println("ERR NDEF_WRITE_TARGET_OR_FORMAT");
        return;
    }
    uint8_t page[36]={};
    page[0]=0x03;
    page[1]=length;
    memcpy(page+2,msg,length);
    page[length+2]=0xFE;
    uint8_t staging[4]={0x03,0,0xFE,0};
    bool ok=pn532.ntag2xx_WritePage(4,staging);
    for (int i=4;ok && i<length+3;i+=4) ok=pn532.ntag2xx_WritePage(4+i/4,page+i);
    if (ok) ok=pn532.ntag2xx_WritePage(4,page);
    for (int i=0;ok && i<length+3;i+=4) {
        uint8_t verify[4]={};
        ok=pn532.ntag2xx_ReadPage(4+i/4,verify) && memcmp(page+i,verify,4)==0;
    }
    Serial.println(ok ? "OK NDEF_WRITTEN" : "ERR NDEF_WRITE_OR_VERIFY");
}

void readRdm() {
    uint32_t start=millis();
    while (millis()-start<1000) {
        if (Serial1.read()!=2) { delay(1); continue; }
        char body[14]={};
        if (Serial1.readBytes(body,13)!=13 || body[12]!=3) break;
        body[12]=0;
        uint8_t bytes[6]={};
        if (!hexBytes(String(body),bytes) || strlen(body)!=12) break;
        uint8_t check=0;
        for (auto b:bytes) check^=b;
        if (check) break;
        Serial.print("OK RDM ");
        printHex(bytes,5);
        return;
    }
    Serial.println("ERR NO_VALID_FRAME");
}

void infrared(String arg) {
    int a=arg.indexOf(' '), b=arg.indexOf(' ',a+1);
    if (a<1 || b<=a+1) { Serial.println("ERR IR_FORMAT"); return; }
    String protocol=arg.substring(0,a);
    int address=number(arg.substring(a+1,b));
    int command=number(arg.substring(b+1));
    if (address<0 || command<0) { Serial.println("ERR IR_RANGE"); return; }
    IrSender.begin(led);
    if (protocol=="NEC" && address<=255 && command<=255) IrSender.sendNEC(address,command,0);
    else if (protocol=="Sony" && address<=31 && command<=127) IrSender.sendSony(address,command,2,12);
    else if (protocol=="RC5" && address<=31 && command<=63) IrSender.sendRC5(address,command,0,true);
    else { Serial.println("ERR IR_RANGE"); return; }
    Serial.println("OK IR");
}

void listenIR() {
    IrReceiver.begin(receiver,DISABLE_LED_FEEDBACK);
    uint32_t start=millis();
    while (millis()-start<2000) {
        if (!IrReceiver.decode()) { delay(2); continue; }
        auto &result=IrReceiver.decodedIRData;
        Serial.print("OK IRRX ");
        Serial.print(getProtocolString(result.protocol));
        Serial.printf(" %u %u",result.address,result.command);
        for (unsigned i=1;i<result.rawDataPtr->rawlen;i++)
            Serial.printf(" %u",result.rawDataPtr->rawbuf[i]*MICROS_PER_TICK);
        Serial.println();
        IrReceiver.resume();
        IrReceiver.stop();
        return;
    }
    IrReceiver.stop();
    Serial.println("ERR IR_TIMEOUT");
}

void monitor433(int freq, bool burst) {
    static CC1101 radio=new Module(cs,irq,RADIOLIB_NC,aux,SPI);
    static bool ready=false;
    int state=ready ? radio.setFrequency(freq/1000.f) : radio.begin(freq/1000.f);
    if (!state) state=radio.receiveDirectAsync();
    ready=state==0;
    if (!ready) { Serial.printf("ERR CC1101 %d\n",state); return; }
    delay(8);
    if (burst) {
        float samples[64];
        uint32_t start=micros();
        for (float &sample:samples) {
            sample=radio.getRSSI();
            delayMicroseconds(500);
        }
        uint32_t elapsed=micros()-start;
        radio.standby();
        Serial.printf("OK BURST %d %u",freq,elapsed);
        for (float sample:samples) Serial.printf(" %.1f",sample);
        Serial.println();
    } else {
        float strength=radio.getRSSI();
        radio.standby();
        Serial.printf("OK RF %d %.1f\n",freq,strength);
    }
}

void listenLoRa(int freq) {
    static SX1276 modem=new Module(cs,irq,rst,aux,SPI);
    int state=modem.begin(freq/1000.f);
    if (!state) state=modem.startReceive();
    if (state) { Serial.printf("ERR SX1276 %d\n",state); return; }
    delay(25);
    float strength=modem.getRSSI(false,true);
    modem.standby();
    Serial.printf("OK LORA %.1f\n",strength);
}
void listenLab() {
    static RF24 radio(aux,cs);
    if (!radio.begin(&SPI)) { Serial.println("ERR NRF"); return; }
    radio.setAutoAck(false);
    radio.setChannel(76);
    radio.setPayloadSize(8);
    radio.openReadingPipe(1,(const uint8_t*)"EMBER");
    radio.startListening();
    uint32_t start=millis();
    while (!radio.available() && millis()-start<1000) delay(1);
    if (radio.available()) {
        uint8_t buf[8];
        radio.read(buf,sizeof(buf));
        Serial.print("OK NRF ");
        printHex(buf,sizeof(buf));
    } else Serial.println("ERR NO_LAB_PACKET");
    radio.stopListening();
    radio.powerDown();
}

void execute(String line) {
    int sep=line.indexOf(' ');
    String cmd=sep<0 ? line : line.substring(0,sep);
    String arg=sep<0 ? "" : line.substring(sep+1);
    int value=number(arg);
    uint8_t data[32]={};
    if (line=="HELLO") {
        Serial.printf("OK EMBER/1 %s INFO ADC IN OUT PWM LOGIC I2C UART RX SPI BLE PN532 NDEF RC522 RDM IR IRRX RF BURST LORA NRF\n",board);
    } else if (line=="INFO") {
        Serial.printf("OK INFO 0.1 %s uptime_ms=%lu heap_bytes=%u cpu_mhz=%u spi=%s\n",
            board,millis(),ESP.getFreeHeap(),ESP.getCpuFreqMHz(),attachment.length() ? attachment.c_str() : "unclaimed");
    } else if (line=="ADC") Serial.printf("OK ADC %u\n",analogReadMilliVolts(adcPin));
    else if (line=="IN") Serial.printf("OK IN %d\n",digitalRead(inputPin));
    else if ((cmd=="OUT" && value>=0 && value<=1) || (cmd=="PWM" && value>=0 && value<=255)) {
        if (cmd=="OUT") digitalWrite(outputPin,value);
        else ledcWrite(2,value);
        lastOutput=millis();
        driving=true;
        Serial.println("OK SET");
    } else if (line=="LOGIC") {
        uint8_t samples[128];
        for (int i=0;i<128;i++) {
            samples[i]=digitalRead(inputPin);
            delayMicroseconds(100);
        }
        Serial.print("OK LOGIC");
        for (auto sample:samples) Serial.printf(" %u",sample);
        Serial.println();
    } else if (line=="I2C") {
        Serial.print("OK I2C");
        for (int addr=8;addr<120;addr++) {
            Wire.beginTransmission(addr);
            if (Wire.endTransmission()==0) Serial.printf(" %02X",addr);
        }
        Serial.println();
    } else if (line=="BLE") advertiseMeter();
    else if (cmd=="UART" && hexBytes(arg,data)) {
        Serial1.write(data,arg.length()/2);
        Serial.println("OK UART");
    } else if (line=="RX") {
        int n=0;
        while (Serial1.available() && n<32) data[n++]=Serial1.read();
        Serial.print("OK RX ");
        printHex(data,n);
    } else if (cmd=="SPI" && hexBytes(arg,data)) {
        if (!claim(cmd)) return;
        SPI.beginTransaction(SPISettings(500000,MSBFIRST,SPI_MODE0));
        digitalWrite(cs,LOW);
        for (unsigned i=0;i<arg.length()/2;i++) data[i]=SPI.transfer(data[i]);
        digitalWrite(cs,HIGH);
        SPI.endTransaction();
        Serial.print("OK SPI ");
        printHex(data,arg.length()/2);
    } else if (line=="PN532" || line=="RC522") {
        if (claim(cmd)) tagRead(cmd=="PN532");
    } else if (cmd=="NDEF") {
        if (claim("PN532")) type2Ndef(arg);
    } else if (line=="RDM") readRdm();
    else if (line=="IRRX") listenIR();
    else if (cmd=="IR") infrared(arg);
    else if ((cmd=="RF" || cmd=="BURST") && value>=433050 && value<=434790) {
        if (claim("RF")) monitor433(value,cmd=="BURST");
    } else if (cmd=="LORA" && value>=865000 && value<=867000) {
        if (claim(cmd)) listenLoRa(value);
    } else if (line=="NRF") {
        if (claim(cmd)) listenLab();
    } else Serial.println("ERR COMMAND_OR_RANGE");
}

void loop() {
    static String line;
    static bool invalid=false;
    static uint32_t lastMeter=0;
    if (driving && millis()-lastOutput>=5000) releaseOutputs();
    if (meter && millis()-lastMeter>=250) {
        lastMeter=millis();
        uint16_t mv=analogReadMilliVolts(adcPin);
        meter->setValue(mv);
    }
    while (Serial.available()) {
        int c=Serial.read();
        if (c=='\n') {
            if (invalid) Serial.println("ERR FRAME");
            else execute(line);
            line="";
            invalid=false;
            break;
        }
        if (c=='\r') continue;
        if (c<32 || c>126 || line.length()>=128) invalid=true;
        else line+=(char)c;
    }
    delay(1);
}
