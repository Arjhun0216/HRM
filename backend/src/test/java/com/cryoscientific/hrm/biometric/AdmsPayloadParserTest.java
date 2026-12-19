package com.cryoscientific.hrm.biometric;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AdmsPayloadParserTest {

    private final AdmsPayloadParser parser = new AdmsPayloadParser();

    @Test
    void parsesClassicTabSeparatedAttLogKeepingRawCodes() {
        String line = "101\t2026-12-19 09:05:12\t0\t1\t0";
        AdmsPayloadParser.ParsedLine parsed = parser.parseLine("ATTLOG", line);

        assertThat(parsed.kind()).isEqualTo(AdmsPayloadParser.RecordKind.ATTENDANCE);
        assertThat(parsed.deviceUserId()).isEqualTo("101");
        assertThat(parsed.deviceLocalTimeRaw()).isEqualTo("2026-12-19 09:05:12");
        assertThat(parsed.punchStatusRaw()).isEqualTo("0");
        assertThat(parsed.verifyTypeRaw()).isEqualTo("1");
        assertThat(parsed.workCodeRaw()).isEqualTo("0");
        assertThat(parsed.rawLine()).isEqualTo(line);
    }

    @Test
    void parsesPushV3KeyValueRtLog() {
        String line = "time=2026-12-19 09:10:00\tpin=204\tstatus=0\tverifytype=15\tworkcode=0";
        AdmsPayloadParser.ParsedLine parsed = parser.parseLine("rtlog", line);

        assertThat(parsed.kind()).isEqualTo(AdmsPayloadParser.RecordKind.ATTENDANCE);
        assertThat(parsed.deviceUserId()).isEqualTo("204");
        assertThat(parsed.deviceLocalTimeRaw()).isEqualTo("2026-12-19 09:10:00");
        assertThat(parsed.punchStatusRaw()).isEqualTo("0");
        assertThat(parsed.verifyTypeRaw()).isEqualTo("15");
        assertThat(parsed.workCodeRaw()).isEqualTo("0");
    }

    @Test
    void parsesUserMetadataLine() {
        String line = "USER PIN=101\tName=Arjun Kumar\tPri=0";
        AdmsPayloadParser.ParsedLine parsed = parser.parseLine("OPERLOG", line);

        assertThat(parsed.kind()).isEqualTo(AdmsPayloadParser.RecordKind.DEVICE_USER);
        assertThat(parsed.deviceUserId()).isEqualTo("101");
        assertThat(parsed.deviceUserName()).isEqualTo("Arjun Kumar");
    }

    @Test
    void parsesTabSeparatedUserPrefixAndSpaceSeparatedPairs() {
        String tabPrefix = "USER\tPIN=2\tName=Ravi Shankar\tPri=0";
        AdmsPayloadParser.ParsedLine parsedTab = parser.parseLine("OPERLOG", tabPrefix);
        assertThat(parsedTab.kind()).isEqualTo(AdmsPayloadParser.RecordKind.DEVICE_USER);
        assertThat(parsedTab.deviceUserId()).isEqualTo("2");
        assertThat(parsedTab.deviceUserName()).isEqualTo("Ravi Shankar");

        String spacePairs = "USER PIN=3 Name=Meera Pri=0";
        AdmsPayloadParser.ParsedLine parsedSpace = parser.parseLine("OPERLOG", spacePairs);
        assertThat(parsedSpace.kind()).isEqualTo(AdmsPayloadParser.RecordKind.DEVICE_USER);
        assertThat(parsedSpace.deviceUserId()).isEqualTo("3");
        assertThat(parsedSpace.deviceUserName()).isEqualTo("Meera");
    }

    @Test
    void blocksBiometricTemplateLines() {
        String fpLine = "FP PIN=101\tFID=0\tTMP=AAAAFAKEFINGERPRINTTEMPLATE==";
        AdmsPayloadParser.ParsedLine parsed = parser.parseLine("OPERLOG", fpLine);

        assertThat(parsed.kind()).isEqualTo(AdmsPayloadParser.RecordKind.IGNORED_BIOMETRIC_TEMPLATE);
        assertThat(parsed.rawLine()).doesNotContain("FAKEFINGERPRINTTEMPLATE");
    }

    @Test
    void preservesUnknownLineSafely() {
        String weird = "SOME_CUSTOM_FIRMWARE_EVENT_XYZ";
        AdmsPayloadParser.ParsedLine parsed = parser.parseLine("ATTLOG", weird);

        assertThat(parsed.kind()).isEqualTo(AdmsPayloadParser.RecordKind.UNKNOWN);
        assertThat(parsed.rawLine()).isEqualTo(weird);
    }
}
