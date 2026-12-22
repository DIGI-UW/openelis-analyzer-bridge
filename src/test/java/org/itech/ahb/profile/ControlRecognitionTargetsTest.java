package org.itech.ahb.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.itech.ahb.fhir.ASTMResultParser;
import org.itech.ahb.fhir.FhirBundleBuilder.AnalyzerResult;
import org.itech.ahb.fhir.FileResultParser;
import org.itech.ahb.fhir.HL7ResultParser;
import org.itech.ahb.fhir.TestReadings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A field a control rule names is one the parser of that protocol compares: a profile that names
 * any other field is refused, and every field left is shown to tell a control from a routine result.
 */
class ControlRecognitionTargetsTest {

  private static final String RULE = "candidate";
  private static final String CONTROL_VALUE = "QC";
  private static final String ROUTINE_VALUE = "QC-2";

  /** Every meaning a file column can have that a rule could name, under a header of that name. */
  private static final Map<String, String> FILE_COLUMNS = fileColumns();

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final AnalyzerProfileValidator validator = new AnalyzerProfileValidator(objectMapper);
  private final ControlRecognitionAuthoring authoring = new ControlRecognitionAuthoring(objectMapper);

  @Test
  void everyFileFieldTheContractListsTellsAControlRowFromARoutineRow() throws Exception {
    List<String> listed = fileTargetsTheContractLists();
    assertThat(listed).contains("QC_TASK");

    SoftAssertions.assertSoftly(softly -> {
      for (String target : listed) {
        softly
          .assertThat(controlFlags(parseFile(target, CONTROL_VALUE, target)))
          .as(target + " control")
          .containsOnly(true);
        softly
          .assertThat(controlFlags(parseFile(target, ROUTINE_VALUE, target)))
          .as(target + " routine")
          .containsOnly(false);
      }
    });
  }

  @Test
  void aFileProfileOffersItsAuthorOnlyTheFieldsItsRowsAreComparedOn() throws Exception {
    ObjectNode profile = fileProfile();

    List<ControlRecognitionAuthoring.Source> offered = authoring.inspect(profile).availableSources();

    assertThat(offered).extracting(ControlRecognitionAuthoring.Source::label).containsExactly("Control task");
    ObjectNode authored = authoring.apply(profile, equalsCondition(offered.get(0).key()));
    assertThat(validator.validationIssues(authored)).isEmpty();
    String target = authored.path("controlResultRecognition").path("rules").path(RULE).path("targetField").asText();
    assertThat(controlFlags(parseFile(target, CONTROL_VALUE, target))).containsOnly(true);
    assertThat(controlFlags(parseFile(target, ROUTINE_VALUE, target))).containsOnly(false);
  }

  @ParameterizedTest
  @ValueSource(strings = { "SAMPLE_ID", "TEST_CODE", "RESULT", "INTERPRETATION", "UNITS", "TEST_DATE", "CT_VALUE" })
  void aFileRuleOnAFieldItsRowsAreNotComparedOnIsRefusedWithTheReason(String target) throws Exception {
    ObjectNode profile = withRule(fileProfile(), target);

    assertThat(validator.validationIssues(profile)).containsExactly(
      "$.controlResultRecognition.rules." +
      RULE +
      ".targetField " +
      target +
      " cannot be compared: a rule on a file reads the control task column (QC_TASK) only"
    );
  }

  @Test
  void aFieldRuleSavedBeforeItsFieldWasRefusedIsShownButNotOfferedAgain() throws Exception {
    ObjectNode draft = withRule(fileProfile(), "SAMPLE_ID");

    ControlRecognitionAuthoring.View view = authoring.inspect(draft);

    assertThat(view.conditions()).singleElement().satisfies(condition -> assertThat(condition.key()).isEqualTo(RULE));
    assertThat(view.availableSources())
      .extracting(ControlRecognitionAuthoring.Source::label)
      .containsExactly("Control task");
    assertThatThrownBy(() -> authoring.apply(draft, equalsCondition(view.conditions().get(0).sourceKey())))
      .isInstanceOf(ProfileCatalogException.class)
      .hasMessageContaining("Select a valid recognition condition source");
  }

  @ParameterizedTest
  @ValueSource(strings = { "O.3", "O.12", "O.16" })
  void anAstmRuleOnAWholeOrderFieldTellsAControlFromARoutineResult(String target) throws Exception {
    ObjectNode profile = withRule(PackagedProfiles.load(objectMapper, "cepheid-genexpert-astm"), target);

    assertThat(validator.validationIssues(profile)).isEmpty();
    assertThat(controlFlags(parseAstm(profile, target, CONTROL_VALUE))).containsOnly(true);
    assertThat(controlFlags(parseAstm(profile, target, ROUTINE_VALUE))).containsOnly(false);
  }

  @ParameterizedTest
  @ValueSource(strings = { "O.3.1", "O.16.2", "H.5", "P.3", "R.4" })
  void anAstmRuleOnAnythingButAWholeOrderFieldIsRefusedWithTheReason(String target) throws Exception {
    ObjectNode profile = withRule(PackagedProfiles.load(objectMapper, "cepheid-genexpert-astm"), target);

    assertThat(validator.validationIssues(profile)).containsExactly(
      "$.controlResultRecognition.rules." +
      RULE +
      ".targetField " +
      target +
      " cannot be compared: a rule on an ASTM message reads a whole field of the order record, such as O.12"
    );
  }

  @ParameterizedTest
  @ValueSource(strings = { "MSH.11", "PID.3", "OBR.4", "OBR.4.1", "OBX.3.1" })
  void anHl7RuleOnASegmentFieldOrComponentTellsAControlFromARoutineResult(String target) throws Exception {
    ObjectNode profile = withRule(PackagedProfiles.load(objectMapper, "mindray-bc5380"), target);

    assertThat(validator.validationIssues(profile)).isEmpty();
    assertThat(controlFlags(parseHl7(profile, target, CONTROL_VALUE))).containsOnly(true);
    assertThat(controlFlags(parseHl7(profile, target, ROUTINE_VALUE))).containsOnly(false);
  }

  private ObjectNode fileProfile() throws Exception {
    ObjectNode profile = PackagedProfiles.load(objectMapper, "hain-fluorocycler-xt");
    ObjectNode columns = profile.putObject("column_mapping");
    FILE_COLUMNS.forEach(columns::put);
    assertThat(validator.validationIssues(profile)).isEmpty();
    return profile;
  }

  private ObjectNode withRule(ObjectNode profile, String target) {
    ObjectNode recognition = profile.putObject("controlResultRecognition").put("mode", "RULES");
    recognition
      .putObject("rules")
      .putObject(RULE)
      .put("ruleType", "FIELD_EQUALS")
      .put("targetField", target)
      .put("operand", CONTROL_VALUE);
    return profile;
  }

  private static ControlRecognitionAuthoring.Update equalsCondition(String sourceKey) {
    return new ControlRecognitionAuthoring.Update(
      "RULES",
      false,
      List.of(
        new ControlRecognitionAuthoring.ConditionInput(RULE, "FIELD_VALUE_EQUALS", sourceKey, CONTROL_VALUE, null, null)
      )
    );
  }

  /** One row of a file, with the given value in the column the rule names. */
  private List<HL7ResultParser.ParsedResults> parseFile(String ruleTarget, String value, String column) {
    Map<String, String> row = new LinkedHashMap<>();
    row.put("SAMPLE_ID", "SAMPLE-1");
    row.put("TEST_CODE", "HIV");
    row.put("RESULT", "1200");
    row.put("INTERPRETATION", "Detected");
    row.put("QC_TASK", "Unknown");
    row.put("UNITS", "copies/mL");
    row.put("TEST_DATE", "2026-12-22");
    row.put("CT_VALUE", "21.5");
    row.put(column, value);
    String csv = String.join(",", row.keySet()) + "\n" + String.join(",", row.values()) + "\n";
    return FileResultParser.parseCsv(
      csv.getBytes(StandardCharsets.UTF_8),
      FILE_COLUMNS,
      ",",
      0,
      null,
      ControlResultRecognition.rules(
        List.of(new ControlRecognitionRule(RULE, "FIELD_EQUALS", ruleTarget, CONTROL_VALUE, null, null))
      )
    );
  }

  private HL7ResultParser.ParsedResults parseAstm(ObjectNode profile, String target, String value) {
    List<String> message = new ArrayList<>(
      List.of("H|\\^&|||Instrument", "P|1||PATIENT-1", "O|1|SAMPLE-1||^^^HIV|R", "R|1|^^^HIV|1200|copies/mL", "L|1|N")
    );
    place(message, target, value, 1);
    return ASTMResultParser.parse(
      message,
      ControlResultRecognition.fromProfile(profile.path("controlResultRecognition")),
      AstmResultRecordSelection.all(),
      TestReadings.astm()
    );
  }

  private HL7ResultParser.ParsedResults parseHl7(ObjectNode profile, String target, String value) {
    List<String> message = new ArrayList<>(
      List.of(
        "MSH|^~\\&|Instrument|Lab|LIS|Lab|20261222||ORU^R01|1|P|2.3.1",
        "PID|1||PATIENT-1",
        "OBR|1||SAMPLE-1|CBC",
        "OBX|1|NM|WBC||7.5|10*3/uL"
      )
    );
    place(message, target, value, target.startsWith("MSH.") ? 1 : 0);
    return TestReadings.parseHl7(
      message,
      ControlResultRecognition.fromProfile(profile.path("controlResultRecognition"))
    );
  }

  /** Writes the value where the target points; a field number counts from the given offset. */
  private static void place(List<String> message, String target, String value, int offset) {
    String[] path = target.split("\\.");
    int field = Integer.parseInt(path[1]) - offset;
    for (int line = 0; line < message.size(); line++) {
      if (!message.get(line).startsWith(path[0] + "|")) {
        continue;
      }
      List<String> fields = new ArrayList<>(Arrays.asList(message.get(line).split(Pattern.quote("|"), -1)));
      while (fields.size() <= field) {
        fields.add("");
      }
      fields.set(field, path.length > 2 ? "^".repeat(Integer.parseInt(path[2]) - 1) + value : value);
      message.set(line, String.join("|", fields));
      return;
    }
    throw new AssertionError("no record for " + target);
  }

  private static List<Boolean> controlFlags(List<HL7ResultParser.ParsedResults> files) {
    assertThat(files).isNotEmpty();
    return files.stream().flatMap(file -> controlFlags(file).stream()).toList();
  }

  private static List<Boolean> controlFlags(HL7ResultParser.ParsedResults parsed) {
    assertThat(parsed).isNotNull();
    assertThat(parsed.results()).isNotEmpty();
    return parsed.results().stream().map(AnalyzerResult::isControl).toList();
  }

  private List<String> fileTargetsTheContractLists() throws Exception {
    JsonNode schema = objectMapper.readTree(
      Path.of("contracts", "analyzer", "v1", "analyzer-profile.schema.json").toFile()
    );
    List<JsonNode> enums = schema.path("$defs").path("fileControlResultRecognition").findValues("enum");
    return enums
      .stream()
      .flatMap(values -> Stream.iterate(0, index -> index < values.size(), index -> index + 1).map(values::get))
      .map(JsonNode::asText)
      .filter(FILE_COLUMNS::containsKey)
      .toList();
  }

  private static Map<String, String> fileColumns() {
    Map<String, String> columns = new LinkedHashMap<>();
    columns.put("SAMPLE_ID", "sampleId");
    columns.put("TEST_CODE", "testCode");
    columns.put("RESULT", "result");
    columns.put("INTERPRETATION", "interpretation");
    columns.put("QC_TASK", "qcTask");
    columns.put("UNITS", "units");
    columns.put("TEST_DATE", "testDate");
    columns.put("CT_VALUE", "ctValue");
    return columns;
  }
}
