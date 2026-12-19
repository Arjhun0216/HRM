package com.cryoscientific.hrm.biometric;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Pure, independently testable parser for ZKTeco ADMS / Push v3.0 payloads.
 *
 * Design rules:
 *  - Preserves exact raw punch status / verify type / work code strings.
 *    Does NOT invent human meanings for numeric device codes.
 *  - Detects and rejects biometric template lines (FP / FACE / BIODATA / USERPIC)
 *    so biometric templates are NEVER stored in MongoDB.
 */
public class AdmsPayloadParser {

    private static final Set<String> BIOMETRIC_TABLES = Set.of(
            "BIODATA", "FACE", "FP", "FINGERTMP", "TEMPLATEV10", "USERPIC", "BIOPHOTO"
    );

    public enum RecordKind {
        ATTENDANCE,
        DEVICE_USER,
        OPERLOG,
        IGNORED_BIOMETRIC_TEMPLATE,
        UNKNOWN
    }

    public record ParsedLine(
            RecordKind kind,
            String deviceUserId,
            String deviceUserName,
            String deviceLocalTimeRaw,
            String punchStatusRaw,
            String verifyTypeRaw,
            String workCodeRaw,
            String parseStatus,
            String rawLine
    ) {}

    public boolean isBiometricTemplateTable(String table) {
        return table != null && BIOMETRIC_TABLES.contains(table.trim().toUpperCase());
    }

    public ParsedLine parseLine(String table, String rawLine) {
        String trimmed = rawLine == null ? "" : rawLine.trim();
        if (trimmed.isEmpty()) {
            return new ParsedLine(RecordKind.UNKNOWN, null, null, null, null, null, null, "EMPTY", "");
        }

        String upperTable = table == null ? "" : table.trim().toUpperCase();

        // Never store biometric templates even if pushed under another table name
        if (isBiometricTemplateTable(upperTable)
                || startsWithAnyPrefix(trimmed, "FP ", "FACE ", "BIODATA ", "USERPIC ", "BIOPHOTO ", "TEMPLATEV10 ")) {
            return new ParsedLine(
                    RecordKind.IGNORED_BIOMETRIC_TEMPLATE,
                    null, null, null, null, null, null,
                    "SKIPPED_BIOMETRIC_TEMPLATE",
                    "[REDACTED_BIOMETRIC_TEMPLATE]"
            );
        }

        // Key-value tab-separated format (common in Push v3.0 rtlog / USERINFO / OPERLOG)
        if (trimmed.contains("=")) {
            return parseKeyValueLine(upperTable, trimmed);
        }

        // Classic positional tab-separated ATTLOG line:
        // PIN \t YYYY-MM-DD HH:mm:ss \t Status \t Verify \t WorkCode \t Reserved...
        if ("ATTLOG".equals(upperTable) || "RTLOG".equals(upperTable) || upperTable.isEmpty()) {
            return parsePositionalAttLog(trimmed);
        }

        if ("OPERLOG".equals(upperTable)) {
            return new ParsedLine(RecordKind.OPERLOG, null, null, null, null, null, null, "RAW_OPERLOG", trimmed);
        }

        return new ParsedLine(RecordKind.UNKNOWN, null, null, null, null, null, null, "RAW_CAPTURED", trimmed);
    }

    private ParsedLine parsePositionalAttLog(String line) {
        String[] parts = line.split("\t", -1);
        if (parts.length < 2) {
            return new ParsedLine(RecordKind.UNKNOWN, null, null, null, null, null, null, "PARTIAL_UNRECOGNIZED", line);
        }

        String pin = clean(parts, 0);
        String timeRaw = clean(parts, 1);
        String statusRaw = clean(parts, 2);
        String verifyRaw = clean(parts, 3);
        String workCodeRaw = clean(parts, 4);

        // Quick sanity check that column 1 looks like a date/time before calling it parsed attendance
        if (pin == null || timeRaw == null || !timeRaw.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            return new ParsedLine(RecordKind.UNKNOWN, pin, null, timeRaw, statusRaw, verifyRaw, workCodeRaw,
                    "RAW_CAPTURED", line);
        }

        return new ParsedLine(
                RecordKind.ATTENDANCE,
                pin,
                null,
                timeRaw,
                statusRaw,
                verifyRaw,
                workCodeRaw,
                "PARSED_RAW_CODES",
                line
        );
    }

    private ParsedLine parseKeyValueLine(String upperTable, String line) {
        // Strip leading record prefix like "USER " or "OPLOG " if present
        String kvSection = line;
        String prefix = "";
        int firstSpace = line.indexOf(' ');
        int firstEquals = line.indexOf('=');
        if (firstSpace > 0 && (firstEquals < 0 || firstSpace < firstEquals)) {
            prefix = line.substring(0, firstSpace).trim().toUpperCase();
            kvSection = line.substring(firstSpace + 1).trim();
        }

        Map<String, String> fields = new LinkedHashMap<>();
        for (String token : kvSection.split("\t")) {
            int eq = token.indexOf('=');
            if (eq > 0) {
                String key = token.substring(0, eq).trim().toLowerCase();
                String val = token.substring(eq + 1).trim();
                fields.put(key, val);
            }
        }

        if ("USER".equals(prefix) || "USER".equals(upperTable) || "USERINFO".equals(upperTable)) {
            String pin = firstNonBlank(fields, "pin", "userid");
            String name = firstNonBlank(fields, "name");
            if (pin != null) {
                return new ParsedLine(
                        RecordKind.DEVICE_USER,
                        pin,
                        name,
                        null, null, null, null,
                        "PARSED_DEVICE_USER",
                        line
                );
            }
        }

        if ("RTLOG".equals(upperTable) || "ATTLOG".equals(upperTable)
                || (fields.containsKey("pin") && fields.containsKey("time"))) {
            String pin = firstNonBlank(fields, "pin", "userid");
            String timeRaw = firstNonBlank(fields, "time", "att_time");
            String statusRaw = firstNonBlank(fields, "status", "inoutstatus", "state", "event");
            String verifyRaw = firstNonBlank(fields, "verifytype", "verify", "verify_mode");
            String workCodeRaw = firstNonBlank(fields, "workcode");
            if (pin != null && timeRaw != null) {
                return new ParsedLine(
                        RecordKind.ATTENDANCE,
                        pin,
                        null,
                        timeRaw,
                        statusRaw,
                        verifyRaw,
                        workCodeRaw,
                        "PARSED_RAW_CODES",
                        line
                );
            }
        }

        if ("OPERLOG".equals(upperTable) || "OPLOG".equals(prefix)) {
            return new ParsedLine(RecordKind.OPERLOG, null, null, null, null, null, null, "RAW_OPERLOG", line);
        }

        return new ParsedLine(RecordKind.UNKNOWN, null, null, null, null, null, null, "RAW_CAPTURED", line);
    }

    private boolean startsWithAnyPrefix(String line, String... prefixes) {
        String upper = line.toUpperCase();
        for (String prefix : prefixes) {
            if (upper.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private String clean(String[] parts, int index) {
        if (index >= parts.length) {
            return null;
        }
        String val = parts[index].trim();
        return val.isEmpty() ? null : val;
    }

    private String firstNonBlank(Map<String, String> fields, String... keys) {
        for (String key : keys) {
            String val = fields.get(key);
            if (val != null && !val.isBlank()) {
                return val;
            }
        }
        return null;
    }
}
