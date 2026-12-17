package org.itech.ahb.fhir;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.itech.ahb.fhir.FhirBundleBuilder.AnalyzerResult;
import org.itech.ahb.profile.AstmResultParts;
import org.itech.ahb.profile.AstmResultRecordSelection;
import org.itech.ahb.profile.ControlRecognitionRule;
import org.itech.ahb.profile.ControlResultRecognition;
import org.itech.ahb.profile.ControlResultRecognitionEvaluator;
import org.itech.ahb.profile.ResultReading;
import org.itech.ahb.profile.SampleFlags;

/**
 * Extracts lab results from ASTM LIS2-A2 messages.
 *
 * <p>Ported from OE's {@code GenericASTMLineInserter} — same field extraction
 * logic for O-record (accession) and R-record (test/value/units), without the
 * OE-specific test mapping lookup.
 *
 * <p>ASTM record layout:
 * <ul>
 *   <li>O|seq|specimenId^loc|...|actionCode|... — O.2 = accession, O.12 = "Q" for QC</li>
 *   <li>R|seq|^^^testCode|value|units|... — R.2 = test, R.3 = value, R.4 = units</li>
 * </ul>
 */
@Slf4j
public class ASTMResultParser {

    private static final String FIELD_DELIMITER = "|";
    private static final String COMPONENT_DELIMITER = "^";
    private static final int O_SPECIMEN_ID_FIELD = 2;
    private static final int R_TEST_ID_FIELD = 2;
    private static final int R_VALUE_FIELD = 3;
    private static final int R_UNITS_FIELD = 4;
    private static final int R_STARTED_FIELD = 11;
    private static final int R_COMPLETED_FIELD = 12;
    /** A record delivered under its whole test field keeps the length OpenELIS stores a code in. */
    private static final int MAX_UNREAD_CODE_LENGTH = 255;
    private static final int CODE_DIGEST_LENGTH = 32;
    private static final DateTimeFormatter ASTM_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter ASTM_DATE_TIME_MINUTES = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private static final DateTimeFormatter ASTM_DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    /** FHIR dateTime: seconds are required whenever a time is present. */
    private static final DateTimeFormatter FHIR_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    /**
     * Parse ASTM message lines using the pinned profile's explicit control
     * recognition mode.
     *
     * @param lines ASTM message lines
     * @param recognition profile-owned control-result recognition
     * @return parsed results with accession, or null if no results found
     */
    public static HL7ResultParser.ParsedResults parse(
            List<String> lines, ControlResultRecognition recognition,
            AstmResultRecordSelection resultRecordSelection) {
        return parse(lines, recognition, resultRecordSelection, null);
    }

    /**
     * Parse ASTM message lines, reading every part of each result record where the pinned
     * profile says it sits. A profile that declares no result parts is read as it always was.
     *
     * @param reading how the pinned profile reads a result; null for the established reading
     */
    public static HL7ResultParser.ParsedResults parse(
            List<String> lines, ControlResultRecognition recognition,
            AstmResultRecordSelection resultRecordSelection, ResultReading reading) {
        if (lines == null || lines.isEmpty()) return null;
        if (resultRecordSelection == null) {
            throw new IllegalArgumentException("ASTM result-record selection is required");
        }
        AstmResultParts parts = reading == null ? null : reading.astmParts();

        String accession = null;
        ControlResultRecognitionEvaluator.Assessment recognitionAssessment = null;
        List<AnalyzerResult> results = new ArrayList<>();
        List<SampleFlag> sampleFlags = new ArrayList<>();
        InstrumentPatient patient = null;
        String specimenDescriptor = null;
        // The result a following C record belongs to; null after a record that said nothing.
        int commentTarget = -1;

        for (String line : lines) {
            if (line == null || line.isEmpty()) continue;

            String segment = getSegmentType(line);

            switch (segment) {
                case "O" -> {
                    accession = extractAccessionNumber(line);
                    String[] fields = line.split(Pattern.quote(FIELD_DELIMITER));
                    Map<String, String> fieldValues = new HashMap<>();
                    for (int i = 0; i < fields.length; i++) {
                        fieldValues.put("O." + (i + 1), fields[i].trim());
                    }
                    recognitionAssessment = ControlResultRecognitionEvaluator.evaluate(
                            recognition, accession, fieldValues);
                    if (parts != null) {
                        String descriptor = AstmResultParts.read(parts.specimenDescriptor(), fields);
                        specimenDescriptor = descriptor.isEmpty() ? null : descriptor;
                    }
                }
                case "P" -> {
                    if (parts != null) {
                        patient = readPatient(line, parts);
                    }
                }
                case "C" -> {
                    if (parts != null && commentTarget >= 0) {
                        String note = readNote(line, parts);
                        if (note != null) {
                            AnalyzerResult target = results.get(commentTarget);
                            results.set(commentTarget, target.withParts(target.parts().withNote(note)));
                        }
                    }
                }
                case "R" -> {
                    commentTarget = -1;
                    SampleFlags.Reported flag = reading == null || parts == null
                            ? null
                            : flagOf(line.split(Pattern.quote(FIELD_DELIMITER), -1), parts, reading);
                    if (flag != null) {
                        SampleFlag raised = new SampleFlag(flag.code(), flag.name(), flag.value());
                        // A cartridge's control is reported under each of its tests; it is one flag on the sample.
                        if (flag.raised() && accession != null && !sampleFlags.contains(raised)) {
                            sampleFlags.add(raised);
                        }
                    } else {
                        AnalyzerResult result = parts == null
                                ? parseResultRecord(line, resultRecordSelection, accession)
                                : parseResultRecord(line, resultRecordSelection, parts, reading, accession);
                        if (result != null && accession == null) {
                            log.warn("ASTM result record {} has a value but no order record with a specimen ID before it;"
                                    + " it cannot be delivered", field(line.split(Pattern.quote(FIELD_DELIMITER), -1), 1));
                        } else if (result != null) {
                            result = result.withControlRecognition(recognitionAssessment);
                            if (recognitionAssessment.matchedRule().isPresent()) {
                                ControlRecognitionRule rule = recognitionAssessment.matchedRule().orElseThrow();
                                result = result.withControl(true)
                                        .withControlLevel(rule.controlLevel());
                            }
                            results.add(result);
                            commentTarget = parts == null ? -1 : results.size() - 1;
                        }
                    }
                }
            }
        }

        if (accession == null) accession = "ASTM-UNKNOWN";

        return results.isEmpty()
                ? null
                : new HL7ResultParser.ParsedResults(accession, results, patient, specimenDescriptor, sampleFlags);
    }

    /**
     * Parse from raw ASTM message string (splits on newlines).
     */
    public static HL7ResultParser.ParsedResults parseRaw(
            String rawAstm, ControlResultRecognition recognition,
            AstmResultRecordSelection resultRecordSelection) {
        return parseRaw(rawAstm, recognition, resultRecordSelection, null);
    }

    public static HL7ResultParser.ParsedResults parseRaw(
            String rawAstm, ControlResultRecognition recognition,
            AstmResultRecordSelection resultRecordSelection, ResultReading reading) {
        if (rawAstm == null || rawAstm.isBlank()) return null;
        List<String> lines = new ArrayList<>();
        for (String line : rawAstm.split("\r")) {
            if (!line.isBlank()) lines.add(line.trim());
        }
        return parse(lines, recognition, resultRecordSelection, reading);
    }

    /** The patient a P record reports, where the profile says to read one; null when it reports none. */
    private static InstrumentPatient readPatient(String patientRecord, AstmResultParts parts) {
        String[] fields = patientRecord.split(Pattern.quote(FIELD_DELIMITER), -1);
        String identifier = AstmResultParts.read(parts.patientId(), fields);
        String name = AstmResultParts.read(parts.patientName(), fields);
        String[] components = name.split(Pattern.quote(COMPONENT_DELIMITER), -1);
        String family = components.length > 0 ? components[0].trim() : "";
        String given = components.length > 1 ? components[1].trim() : "";
        if (identifier.isEmpty() && family.isEmpty() && given.isEmpty()) {
            return null;
        }
        return new InstrumentPatient(
                identifier.isEmpty() ? null : identifier,
                family.isEmpty() ? null : family,
                given.isEmpty() ? null : given);
    }

    /**
     * The note or error a C record carries. Its comment text is id^code^description^details^time
     * (Cepheid 301-2002 Rev E 6.3.4.1.7); a comment of one component is the text itself.
     */
    private static String readNote(String commentRecord, AstmResultParts parts) {
        String[] fields = commentRecord.split(Pattern.quote(FIELD_DELIMITER), -1);
        String text = AstmResultParts.read(parts.note(), fields);
        if (text.isEmpty()) {
            return null;
        }
        String[] components = text.split(Pattern.quote(COMPONENT_DELIMITER), -1);
        if (components.length == 1) {
            return text;
        }
        String id = components[0].trim();
        String code = components.length > 1 ? components[1].trim() : "";
        String description = components.length > 2 ? components[2].trim() : "";
        String details = components.length > 3 ? components[3].trim() : "";
        String time = components.length > 4 ? astmTime(components[4].trim()) : null;
        StringBuilder note = new StringBuilder(id);
        if (!code.isEmpty()) {
            note.append(' ').append(code);
        }
        if (!description.isEmpty()) {
            note.append(": ").append(description);
        }
        if (!details.isEmpty()) {
            note.append(" (").append(details).append(')');
        }
        if (time != null) {
            note.append(" at ").append(time.substring(0, Math.min(time.length(), 19)));
        }
        return note.toString();
    }

    /**
     * Extract segment type identifier.
     * Ported from GenericASTMLineInserter.getSegmentType().
     */
    /**
     * The flag an R record carries: its code, the name beside the code, and its call or number. A
     * part of a test (a cartridge's internal control) is named by its identity within the test, as
     * the profile's parts name it; any other record by its test code.
     */
    private static SampleFlags.Reported flagOf(String[] fields, AstmResultParts parts, ResultReading reading) {
        String value = AstmResultParts.read(parts.call(), fields);
        if (value.isEmpty()) value = AstmResultParts.read(parts.number(), fields);
        Identity identity = Identity.of(fields, parts);
        SampleFlags.Reported part = identity.subIdentity().isEmpty()
                ? null
                : reading.sampleFlags().read(identity.subIdentity(), null, value);
        return part != null
                ? part
                : reading.sampleFlags().read(identity.testCode(), identity.assayName(), value);
    }

    /**
     * The test and the part of it an R record reports. A record names its test in the profile's test
     * code part; a record that names its assay is the assay's main result, and its analyte part is not
     * part of its identity.
     *
     * <p>Xpert MTB/RIF Ultra, MTB/XDR and HIV-1 Qual XC instead send a main result with its test code
     * part empty, the panel's code in component 2 of that field and the result's name (MTB, RIF
     * Resistance, HIV-1) in the analyte part (OGC-1791). Such a result is coded by its name, as Xpert
     * MTB/RIF codes its results (MTB, RIF) under its panel code. Each main result then has an identity
     * of its own, apart from the panel's detail lines, which use the same names under the panel's code
     * (HIV-1 Qual's HIV-1 line). A record with an empty test code part that names no assay or no result
     * is coded by its panel code, as {@link #extractTestCode} reads a record without parts. A profile
     * that does not say where the assay and the result name sit cannot tell such records apart, so
     * there they have no code. A record coded in its usual part keeps the identity it always had.
     */
    private record Identity(String testCode, String subIdentity, String assayName) {
        private static final int PANEL_CODE_COMPONENT = 2;

        static Identity of(String[] fields, AstmResultParts parts) {
            String assayName = AstmResultParts.read(parts.assayName(), fields);
            String analyte = AstmResultParts.read(parts.analyte(), fields);
            String complement = AstmResultParts.read(parts.complement(), fields);
            String testCode = AstmResultParts.read(parts.testCode(), fields);
            if (testCode.isEmpty() && parts.testCode().component() > PANEL_CODE_COMPONENT
                    && parts.assayName() != null && parts.analyte() != null) {
                String panelCode = parts.testCode().withComponent(PANEL_CODE_COMPONENT).read(fields);
                boolean namedMainResult = !panelCode.isEmpty() && !assayName.isEmpty() && !analyte.isEmpty();
                testCode = namedMainResult ? analyte : panelCode;
            }
            String part = assayName.isEmpty() ? analyte : "";
            String subIdentity = complement.isEmpty() ? part : part + "&" + complement;
            return new Identity(testCode, subIdentity, assayName);
        }
    }

    private static String getSegmentType(String line) {
        int pos = line.indexOf(FIELD_DELIMITER);
        if (pos > 0) return line.substring(0, pos);
        return line.length() > 0 ? line.substring(0, 1) : "";
    }

    /**
     * Extract accession number from O-record.
     * Ported from GenericASTMLineInserter.extractAccessionNumber().
     *
     * O|seq|specimenId^location|...
     *       [2]
     */
    private static String extractAccessionNumber(String orderRecord) {
        String[] fields = orderRecord.split(Pattern.quote(FIELD_DELIMITER));
        if (fields.length > O_SPECIMEN_ID_FIELD) {
            String specimenId = fields[O_SPECIMEN_ID_FIELD];
            int component = specimenId.indexOf(COMPONENT_DELIMITER);
            String accession = (component < 0 ? specimenId : specimenId.substring(0, component)).trim();
            return accession.isEmpty() ? null : accession;
        }
        return null;
    }

    /**
     * Parse one R-record to extract a test result.
     * R|seq|^^^testCode|value|units|...
     *       [2]         [3]   [4]
     */
    static AnalyzerResult parseResultRecord(
            String resultRecord, AstmResultRecordSelection resultRecordSelection, String accession) {
        String[] fields = resultRecord.split(Pattern.quote(FIELD_DELIMITER));

        if (!resultRecordSelection.includes(resultRecord)) {
            return null;
        }

        String testCode = extractTestCode(fields);
        String value = cleanResultValue(
                fields.length > R_VALUE_FIELD ? fields[R_VALUE_FIELD] : "");
        if (value == null || value.isEmpty()) return null;
        if (testCode == null || testCode.isEmpty()) {
            log.warn("ASTM result record {} of specimen {} has a value but no test code; it cannot be delivered",
                    field(fields, 1), accession);
            return null;
        }

        String units = fields.length > R_UNITS_FIELD ? fields[R_UNITS_FIELD].trim() : "";
        String timestamp = testTime(fields);

        boolean isNumeric = isNumericValue(value);
        AnalyzerResult result = isNumeric
                ? AnalyzerResult.numeric(testCode, testCode, value, units)
                : AnalyzerResult.text(testCode, testCode, value);

        if (timestamp != null && !timestamp.isEmpty()) {
            result = result.withTimestamp(timestamp);
        }
        return result;
    }

    /**
     * Parse one R record into every part the profile locates on it. A record with neither a
     * call, a number nor an off-scale limit says nothing, so it is not a result; one that has only
     * the limit (a below-range log line: no value, flag "<", range "1.60 to 7.00") is that limit,
     * with "<1.60" as its raw value. A record with a value but no test code
     * where {@link Identity} reads one is logged and delivered under its whole test field, so
     * OpenELIS holds it for the lab to see unless a mapping names that text, rather than losing it
     * (OGC-1791); one whose test field is blank has nothing to be delivered under and is logged only.
     */
    static AnalyzerResult parseResultRecord(
            String resultRecord, AstmResultRecordSelection resultRecordSelection, AstmResultParts parts,
            ResultReading reading, String accession) {
        if (!resultRecordSelection.includes(resultRecord)) {
            return null;
        }
        String[] fields = resultRecord.split(Pattern.quote(FIELD_DELIMITER), -1);
        String call = AstmResultParts.read(parts.call(), fields);
        String number = AstmResultParts.read(parts.number(), fields);
        String range = AstmResultParts.read(parts.range(), fields);
        String flag = AstmResultParts.read(parts.flag(), fields);
        boolean offScale = flag.equals("<") || flag.equals(">");
        String comparator = offScale ? flag : null;
        String limit = number.isEmpty() && offScale ? limitOf(range, flag) : null;
        String canonicalLimit = NumericValue.boundedDecimal(limit, reading);
        if (call.isEmpty() && number.isEmpty() && canonicalLimit == null) {
            return null;
        }
        Identity identity = Identity.of(fields, parts);
        String testCode = identity.testCode();
        if (testCode.isEmpty()) {
            String testField = field(fields, R_TEST_ID_FIELD);
            if (testField.isEmpty()) {
                log.warn("ASTM result record {} of specimen {} has a value but no test field; it cannot be delivered",
                        field(fields, 1), accession);
                return null;
            }
            testCode = codeOfLength(testField);
            log.warn("ASTM result record {} of specimen {} has no test code where the profile reads it; delivered"
                    + " under its test field {}, which OpenELIS holds unless a mapping names it",
                    field(fields, 1), accession, testCode);
        }
        String assayName = identity.assayName();
        String subIdentity = identity.subIdentity();
        String canonicalNumber = NumericValue.boundedDecimal(number, reading);
        boolean quantity = canonicalNumber != null || canonicalLimit != null;
        String operator = AstmResultParts.read(parts.operator(), fields);
        String version = AstmResultParts.read(parts.assayVersion(), fields);
        String instrument = AstmResultParts.read(parts.instrument(), fields);
        String status = AstmResultParts.read(parts.status(), fields);
        String units = AstmResultParts.read(parts.unit(), fields);
        String raw = !number.isEmpty() ? number : !call.isEmpty() ? call : flag + limit;
        RecordParts recordParts = new RecordParts(
                subIdentity,
                call.isEmpty() ? null : call,
                canonicalNumber,
                comparator,
                canonicalLimit,
                range.isEmpty() ? null : range,
                flag.isEmpty() || (offScale && quantity) ? List.of() : List.of(flag),
                assayName.isEmpty() ? null : assayName,
                version.isEmpty() ? null : version,
                operator.isEmpty() || operator.equals("<None>") ? null : operator,
                instrument.isEmpty() ? null : instrument,
                status.isEmpty() ? null : status,
                reading.isRunFailure(testCode, subIdentity, raw),
                List.of());
        AnalyzerResult result = quantity
                ? AnalyzerResult.numeric(testCode, testCode, raw, units.isEmpty() ? null : units)
                : AnalyzerResult.text(testCode, testCode, raw, units.isEmpty() ? null : units);
        String time = testTime(fields, parts);
        if (time != null) {
            result = result.withTimestamp(time);
        }
        return result.withParts(recordParts);
    }

    /**
     * A test field as a code OpenELIS can hold: whole when it fits, else its first characters and a
     * digest of the whole field, so two fields that differ only past the cut keep codes of their own
     * and the same field gives the same code on every replay. Characters are counted as OpenELIS
     * counts them, so no character is split.
     */
    static String codeOfLength(String testField) {
        if (testField.codePointCount(0, testField.length()) <= MAX_UNREAD_CODE_LENGTH) {
            return testField;
        }
        String digest;
        try {
            digest = java.util.HexFormat.of()
                    .formatHex(java.security.MessageDigest.getInstance("SHA-256")
                            .digest(testField.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                    .substring(0, CODE_DIGEST_LENGTH);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required of every Java platform", e);
        }
        int kept = MAX_UNREAD_CODE_LENGTH - CODE_DIGEST_LENGTH - 1;
        return testField.substring(0, testField.offsetByCodePoints(0, kept)) + "#" + digest;
    }

    /** The range limit an off-scale flag points at: the lower limit of "40.00 to 10000000.00" for "<". */
    private static String limitOf(String range, String flag) {
        String[] limits = range.split("\\s+to\\s+", -1);
        String limit = flag.equals("<") ? limits[0] : limits[limits.length - 1];
        return limits.length == 2 && !limit.isBlank() ? limit.trim() : null;
    }

    /** The time the test was performed, from the completed part, else the started part. */
    private static String testTime(String[] resultFields, AstmResultParts parts) {
        for (AstmResultParts.Field part : new AstmResultParts.Field[] {parts.completed(), parts.started()}) {
            String raw = AstmResultParts.read(part, resultFields);
            String time = raw.isEmpty() ? null : astmTime(raw);
            if (time != null) {
                return time;
            }
        }
        return null;
    }

    /**
     * Extract test code from R-record Universal Test ID field.
     * Ported from GenericASTMLineInserter.extractTestCode().
     *
     * Formats: ^^^TEST_CODE (component 4) or ^TEST_CODE (component 2) or plain TEST_CODE
     */
    private static String extractTestCode(String[] resultFields) {
        if (resultFields.length <= R_TEST_ID_FIELD) return null;
        String testIdField = resultFields[R_TEST_ID_FIELD];
        String[] components = testIdField.split(Pattern.quote(COMPONENT_DELIMITER), -1);

        // Standard: ^^^TEST_CODE (4th component)
        if (components.length >= 4 && !components[3].trim().isEmpty()) {
            return components[3].trim();
        }
        // Short: ^TEST_CODE (2nd component)
        if (components.length >= 2 && !components[1].trim().isEmpty()) {
            return components[1].trim();
        }
        // Fallback: whole field
        if (components.length == 1 && !testIdField.trim().isEmpty()) {
            return testIdField.trim();
        }
        return null;
    }

    /**
     * The time the test was performed, as an ISO-8601 date or date-time: the first readable of R.13
     * "date/time test completed" and R.12 "date/time test started". ASTM times carry no offset, so
     * they are read in the JVM's zone, which follows the container's {@code TZ}.
     */
    private static String testTime(String[] resultFields) {
        for (int index : new int[] {R_COMPLETED_FIELD, R_STARTED_FIELD}) {
            String raw = field(resultFields, index);
            String time = raw.isEmpty() ? null : astmTime(raw);
            if (time != null) {
                return time;
            }
        }
        return null;
    }

    /**
     * LIS2-A2 dates are YYYYMMDDHHMMSS, truncated to the precision the instrument knows. An HL7 v2
     * TS without fractional seconds or an offset has the same shape.
     */
    static String astmTime(String raw) {
        ZoneId zone = ZoneId.systemDefault();
        String time;
        try {
            time = switch (raw.length()) {
                case 8 -> LocalDate.parse(raw, ASTM_DATE).toString();
                case 12 -> LocalDateTime.parse(raw, ASTM_DATE_TIME_MINUTES).atZone(zone).format(FHIR_DATE_TIME);
                case 14 -> LocalDateTime.parse(raw, ASTM_DATE_TIME).atZone(zone).format(FHIR_DATE_TIME);
                default -> null;
            };
        } catch (DateTimeParseException e) {
            time = null;
        }
        if (time == null) {
            log.warn("Ignoring unreadable ASTM test time '{}'", raw);
        }
        return time;
    }

    private static String field(String[] fields, int index) {
        return fields.length > index ? fields[index].trim() : "";
    }

    /**
     * Clean ASTM result value by stripping component delimiters.
     * Ported from GenericASTMLineInserter.cleanResultValue().
     *
     * Handles: "NEGATIVE^" → "NEGATIVE", "^3.10" → "3.10"
     */
    private static String cleanResultValue(String value) {
        if (value == null || value.isEmpty()) return value;
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '^') {
            end--;
        }
        String cleaned = value.substring(0, end);
        if (cleaned.startsWith(COMPONENT_DELIMITER)) {
            cleaned = cleaned.substring(1);
        }
        return cleaned.trim();
    }

    private static boolean isNumericValue(String value) {
        return NumericValue.isBoundedDecimal(value);
    }
}
