package org.itech.ahb.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.itech.ahb.profile.PackagedProfiles;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("OGC-1054 established analyzer profile contract")
class AnalyzerProfileContractTest {

  private static final Path CONTRACT_ROOT = Path.of("contracts", "analyzer", "v1");
  private static final Path FIXTURE_ROOT = CONTRACT_ROOT.resolve("fixtures");
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final JsonSchema PROFILE_SCHEMA = loadSchema("analyzer-profile.schema.json");
  private static final List<String> PROFILE_FIXTURES = List.of(
    "analyzer-profile-astm.json",
    "analyzer-profile-file.json"
  );

  @Test
  @DisplayName("complete established profiles conform through one generic contract path")
  void completeEstablishedProfilesConform() throws IOException {
    for (String fixtureName : PROFILE_FIXTURES) {
      JsonNode profile = fixture(fixtureName);
      Set<ValidationMessage> messages = PROFILE_SCHEMA.validate(profile);
      assertTrue(messages.isEmpty(), () -> fixtureName + " violates analyzer-profile.schema.json: " + messages);
      assertSemanticProfile(profile);
    }
  }

  @Test
  @DisplayName("every profile retains runtime communication and analyzer-instance defaults")
  void profilesRetainBothResponsibilities() throws IOException {
    for (String fixtureName : PROFILE_FIXTURES) {
      JsonNode profile = fixture(fixtureName);
      assertTrue(profile.path("protocol").isObject(), fixtureName);
      assertFalse(profile.path("protocol").path("name").asText().isBlank(), fixtureName);
      assertTrue(profile.path("configDefaults").isObject(), fixtureName);
      assertTrue(profile.path("configDefaults").size() > 0, fixtureName);
      assertTrue(profile.path("default_test_mappings").isArray(), fixtureName);

      if ("FILE".equals(profile.path("protocol").path("name").asText())) {
        assertTrue(profile.path("supported_extensions").size() > 0, fixtureName);
        assertTrue(profile.path("column_mapping").size() > 0, fixtureName);
        assertFalse(profile.path("configDefaults").path("filePattern").asText().isBlank(), fixtureName);
      } else {
        assertTrue(profile.path("default_test_mappings").size() > 0, fixtureName);
        assertFalse(profile.path("protocol").path("version").asText().isBlank(), fixtureName);
        assertTrue(profile.path("transport").size() > 0, fixtureName);
        assertFalse(profile.path("communication").path("mode").asText().isBlank(), fixtureName);
        assertFalse(profile.path("configDefaults").path("connectionRole").asText().isBlank(), fixtureName);
        if ("ASTM".equals(profile.path("protocol").path("name").asText())) {
          assertEquals("LIS01_A", profile.path("protocol").path("lowerLayerVersion").asText(), fixtureName);
        }
      }
    }
  }

  @Test
  @DisplayName("ASTM profiles declare the Bridge lower-layer listener they require")
  void astmProfilesRequireASupportedLowerLayerVersion() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    ObjectNode protocol = (ObjectNode) profile.path("protocol");

    assertEquals("LIS01_A", protocol.path("lowerLayerVersion").asText());

    protocol.remove("lowerLayerVersion");
    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty());

    protocol.put("lowerLayerVersion", "UNKNOWN");
    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty());
  }

  @Test
  @DisplayName("RS-232 support declares every runtime setting in the profile")
  void rs232TransportSettingsAreCompleteAndClosed() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    ObjectNode settings = (ObjectNode) profile.path("transport_config").path("RS-232");
    List<String> requiredSettings = List.of(
      "default_baud_rate",
      "data_bits",
      "stop_bits",
      "parity",
      "flow_control",
      "read_timeout_ms",
      "message_timeout_ms",
      "reconnect_interval_ms",
      "max_reconnect_attempts",
      "rts_enabled",
      "dtr_enabled"
    );

    for (String setting : requiredSettings) {
      ObjectNode missing = profile.deepCopy();
      ((ObjectNode) missing.path("transport_config").path("RS-232")).remove(setting);
      assertFalse(PROFILE_SCHEMA.validate(missing).isEmpty(), setting + " must be required");
    }

    settings.put("invented_setting", true);
    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty());
  }

  @Test
  @DisplayName("the evolved contract does not invent a model requirement for socket profiles")
  void socketProfileDoesNotRequireAnInventedModel() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    profile.remove("model");

    Set<ValidationMessage> messages = PROFILE_SCHEMA.validate(profile);
    assertTrue(messages.isEmpty(), messages::toString);
  }

  @ParameterizedTest(name = "{0} {1}")
  @DisplayName("A profile cannot carry a setting nothing acts on")
  @CsvSource(
    {
      "analyzer-profile-astm.json, '', analyzer_name",
      "analyzer-profile-astm.json, '', msh3_pattern",
      "analyzer-profile-astm.json, capabilities, inboundResults",
      "analyzer-profile-astm.json, capabilities, connectionTest",
      "analyzer-profile-astm.json, configDefaults, aggregationMode",
      "analyzer-profile-astm.json, configDefaults, aggregationWindowSeconds",
      "analyzer-profile-astm.json, configDefaults, flagMappings",
      "analyzer-profile-astm.json, configDefaults, transforms",
      "analyzer-profile-file.json, configDefaults, hasHeader",
      "analyzer-profile-file.json, configDefaults, encoding",
      "analyzer-profile-file.json, configDefaults, sheetIndex"
    }
  )
  void aSettingNothingActsOnIsRefused(String fixtureName, String section, String setting) throws IOException {
    ObjectNode profile = fixture(fixtureName).deepCopy();
    assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), fixtureName);
    ObjectNode owner = section.isEmpty() ? profile : profile.withObject(section);

    for (JsonNode value : List.of(
      TextNode.valueOf("value"),
      BooleanNode.TRUE,
      IntNode.valueOf(1),
      JSON.createObjectNode()
    )) {
      owner.set(setting, value);
      assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty(), setting + " as " + value.getNodeType());
    }
  }

  @Test
  @DisplayName("A profile is written to the one current contract")
  void anEarlierContractVersionIsRefused() throws IOException {
    for (String fixtureName : List.of("analyzer-profile-astm.json", "analyzer-profile-file.json")) {
      ObjectNode profile = fixture(fixtureName).deepCopy();
      assertEquals("2.0", profile.path("schemaVersion").asText(), fixtureName);
      assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), fixtureName);

      profile.put("schemaVersion", "1.0");
      assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty(), fixtureName);
    }
  }

  @ParameterizedTest(name = "{0}")
  @DisplayName("A test cannot carry what an earlier contract allowed")
  @CsvSource({ "normalized_coding", "specimen_type_hint", "result_value_hints" })
  void anEarlierTestFieldIsRefused(String field) throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    ObjectNode test = (ObjectNode) profile.withArray("default_test_mappings").get(0);

    for (JsonNode value : List.of(TextNode.valueOf("value"), JSON.createObjectNode().put("key", "value"))) {
      test.set(field, value);
      assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty(), field + " as " + value.getNodeType());
    }
  }

  @Test
  @DisplayName("A profile has no authoring block")
  void authoringIsRefused() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    profile.putObject("authoring").put("notes", "notes");

    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty());
  }

  @Test
  @DisplayName("FILE profiles retain established metadata identity and column-only defaults")
  void fileProfileMayBeColumnOnly() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-file.json").deepCopy();
    profile.remove(List.of("manufacturer", "model"));
    ((ObjectNode) profile.path("profileMeta")).put("manufacturer", "fixture-manufacturer");
    profile.withArray("default_test_mappings").removeAll();
    ((ObjectNode) profile.path("protocol")).put("format", "XML");
    ObjectNode defaults = (ObjectNode) profile.path("configDefaults");
    defaults.put("fileFormat", "XML");

    Set<ValidationMessage> messages = PROFILE_SCHEMA.validate(profile);
    assertTrue(messages.isEmpty(), messages::toString);
  }

  @Test
  @DisplayName("FILE profiles can own generic spreadsheet header detection")
  void fileProfileMayDeclareSpreadsheetHeaderDetection() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-file.json").deepCopy();
    ObjectNode detection = profile.putObject("sheet_detection");
    detection.put("strategy", "header_scan");
    detection.putArray("preferred_sheet_names").add("Results");
    detection.put("header_marker", "Specimen");
    detection.put("max_sheets_to_scan", 5);
    detection.put("max_rows_to_scan", 100);

    assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), PROFILE_SCHEMA.validate(profile).toString());
  }

  @Test
  @DisplayName("a new profile may start without analyzer test concepts")
  void profileMayStartWithoutDefaultTestMappings() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    profile.withArray("default_test_mappings").removeAll();

    Set<ValidationMessage> messages = PROFILE_SCHEMA.validate(profile);
    assertTrue(messages.isEmpty(), messages::toString);
    assertSemanticProfile(profile);
  }

  @Test
  @DisplayName("control recognition is explicit RULES or affirmed NONE")
  void controlRecognitionIsDiscriminated() throws IOException {
    ObjectNode rulesProfile = fixture(PROFILE_FIXTURES.get(0)).deepCopy();
    assertEquals("RULES", rulesProfile.path("controlResultRecognition").path("mode").asText());
    assertTrue(rulesProfile.path("controlResultRecognition").path("rules").size() > 0);
    assertFalse(rulesProfile.path("configDefaults").has("qcRules"));

    ObjectNode missing = rulesProfile.deepCopy();
    missing.remove("controlResultRecognition");
    assertFalse(PROFILE_SCHEMA.validate(missing).isEmpty());

    ObjectNode emptyRules = rulesProfile.deepCopy();
    ((ObjectNode) emptyRules.path("controlResultRecognition").path("rules")).removeAll();
    assertTrue(PROFILE_SCHEMA.validate(emptyRules).isEmpty());
    ((ObjectNode) emptyRules.path("controlResultRecognition")).remove("rules");
    assertFalse(PROFILE_SCHEMA.validate(emptyRules).isEmpty());

    ObjectNode noneProfile = rulesProfile.deepCopy();
    ObjectNode none = JSON.createObjectNode();
    none.put("mode", "NONE");
    none.put("affirmedNoControlResults", true);
    noneProfile.set("controlResultRecognition", none);
    assertTrue(PROFILE_SCHEMA.validate(noneProfile).isEmpty());

    none.put("affirmedNoControlResults", false);
    assertFalse(PROFILE_SCHEMA.validate(noneProfile).isEmpty());
  }

  @Test
  @DisplayName("HL7 profiles require socket fields and protocol-specific recognition references")
  void hl7ProfileContractValidatesSocketFieldsAndRecognition() throws IOException {
    ObjectNode profile = fixture("analyzer-profile-astm.json").deepCopy();
    profile.putObject("protocol").put("name", "HL7").put("version", "2.5.1");
    ObjectNode overrides = ((ObjectNode) profile.path("configDefaults")).putObject("extractionOverrides");
    overrides.putObject("resultParts").put("testCode", "OBX.3.1").put("value", "OBX.5");
    ObjectNode astmSelection = overrides.putObject("resultRecordSelection");
    astmSelection.put("mode", "FIELD_NON_BLANK").put("targetField", "R.4.1");
    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty(), "accepted an ASTM record selection on an HL7 profile");
    overrides
      .putObject("resultRecordSelection")
      .put("mode", "EXCLUDE")
      .put("targetField", "OBX.3.1")
      .putArray("values")
      .add("08001");
    ObjectNode rules = (ObjectNode) profile.path("controlResultRecognition").path("rules");
    rules.removeAll();
    ObjectNode rule = rules.putObject("fixture-control");
    rule.put("ruleType", "FIELD_EQUALS").put("targetField", "MSH.3.1").put("operand", "CONTROL");
    assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), PROFILE_SCHEMA.validate(profile)::toString);

    for (String missing : List.of("transport", "transport_config", "communication", "identifier_pattern")) {
      ObjectNode invalid = profile.deepCopy();
      invalid.remove(missing);
      assertFalse(PROFILE_SCHEMA.validate(invalid).isEmpty(), "accepted missing HL7 " + missing);
    }
    for (String field : List.of("H.3", "MSH.0", "MSH.3.0", "SAMPLE_ID", "MSH.3.1.1.1")) {
      rule.put("targetField", field);
      assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty(), "accepted invalid HL7 field " + field);
    }
    rule.remove("targetField");
    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty(), "accepted FIELD_EQUALS without a source field");
    rule.put("ruleType", "SPECIMEN_ID_PREFIX");
    assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), PROFILE_SCHEMA.validate(profile)::toString);
  }

  @ParameterizedTest(name = "{0} without {1}")
  @DisplayName("An ASTM or HL7 profile says where each part of a result sits")
  @CsvSource(
    {
      "cepheid-genexpert-astm, resultParts",
      "cepheid-genexpert-astm, resultParts.testCode",
      "mindray-bc5380, resultParts",
      "mindray-bc5380, resultParts.testCode",
      "mindray-bc5380, resultParts.value"
    }
  )
  void aSocketProfileWithoutResultPartsIsRefused(String profileId, String missing) {
    ObjectNode profile = PackagedProfiles.load(JSON, profileId);
    assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), PROFILE_SCHEMA.validate(profile)::toString);

    ObjectNode overrides = (ObjectNode) profile.path("configDefaults").path("extractionOverrides");
    if (missing.equals("resultParts")) {
      overrides.remove("resultParts");
    } else {
      ((ObjectNode) overrides.path("resultParts")).remove(missing.substring("resultParts.".length()));
    }

    String required = missing.substring(missing.lastIndexOf('.') + 1);
    Set<ValidationMessage> messages = PROFILE_SCHEMA.validate(profile);
    assertTrue(
      messages.stream().anyMatch(message -> message.getMessage().contains("'" + required + "'")),
      () -> profileId + " without " + missing + " was not refused for it: " + messages
    );
  }

  @Test
  @DisplayName("catalog-generated revision state is separate from authored profile behavior")
  void catalogMetadataIsSeparate() throws IOException {
    for (String fixtureName : PROFILE_FIXTURES) {
      JsonNode profile = fixture(fixtureName);
      assertFalse(profile.has("revision"), fixtureName);
      assertFalse(profile.has("revisionFingerprint"), fixtureName);
      assertFalse(profile.has("source"), fixtureName);
      assertFalse(profile.has("status"), fixtureName);
      assertTrue(profile.path("catalog").path("revision").asInt() > 0, fixtureName);
      assertTrue(
        profile.path("catalog").path("revisionFingerprint").asText().matches("sha256:[0-9a-f]{64}"),
        fixtureName
      );
      assertTrue(
        profile.path("catalog").path("recognitionFingerprint").asText().matches("sha256:[0-9a-f]{64}"),
        fixtureName
      );
    }
  }

  @Test
  @DisplayName("catalog responses expose the established analyzer profile without an adapter")
  void catalogResponsesUseEstablishedProfiles() throws IOException {
    JsonNode entrySchema = JSON.readTree(CONTRACT_ROOT.resolve("profile-catalog-entry.schema.json").toFile());
    assertEquals(
      "https://openelis-global.org/contracts/analyzer/v1/analyzer-profile.schema.json",
      entrySchema.path("properties").path("profile").path("$ref").asText()
    );

    JsonNode response = fixture("profile-catalog-response.json");
    JsonNode profile = response.path("profiles").path(0).path("profile");
    assertEquals(fixture("analyzer-profile-file.json"), profile);
    assertTrue(PROFILE_SCHEMA.validate(profile).isEmpty(), PROFILE_SCHEMA.validate(profile).toString());
    assertFalse(profile.has("profileId"));
    assertFalse(profile.has("revision"));
    assertTrue(profile.path("profileMeta").path("id").isTextual());
    assertTrue(profile.path("catalog").path("revision").isInt());
  }

  @Test
  @DisplayName("profiles exclude OpenELIS bindings, instance secrets, and operational QC")
  void profilesExcludeForeignAuthority() throws IOException {
    ObjectNode profile = fixture(PROFILE_FIXTURES.get(0)).deepCopy();
    profile.put("labUnitId", "not-profile-data");
    assertFalse(PROFILE_SCHEMA.validate(profile).isEmpty());
  }

  @Test
  @DisplayName("semantic validation rejects duplicate raw identities and qualitative values")
  void mappingSemanticsAreDeterministic() throws IOException {
    ObjectNode duplicateCode = fixture(PROFILE_FIXTURES.get(0)).deepCopy();
    duplicateCode
      .withArray("default_test_mappings")
      .add(duplicateCode.path("default_test_mappings").path(0).deepCopy());
    assertFalse(semanticViolations(duplicateCode).isEmpty());

    ObjectNode duplicateValue = fixture(PROFILE_FIXTURES.get(0)).deepCopy();
    JsonNode qualitative = duplicateValue.withArray("default_test_mappings").findValue("values");
    ((com.fasterxml.jackson.databind.node.ArrayNode) qualitative).add(qualitative.path(0).asText());
    assertFalse(semanticViolations(duplicateValue).isEmpty());
  }

  private static void assertSemanticProfile(JsonNode profile) {
    List<String> violations = semanticViolations(profile);
    assertTrue(violations.isEmpty(), () -> "semantic profile violations: " + violations);
  }

  private static List<String> semanticViolations(JsonNode profile) {
    java.util.ArrayList<String> violations = new java.util.ArrayList<>();
    Set<String> rawIdentities = new HashSet<>();

    for (JsonNode mapping : profile.path("default_test_mappings")) {
      String code = mapping.path("test_code").asText();
      if (!rawIdentities.add(code)) {
        violations.add("duplicate analyzer identity: " + code);
      }
      for (JsonNode alias : mapping.path("aliases")) {
        if (!rawIdentities.add(alias.asText())) {
          violations.add("duplicate analyzer identity: " + alias.asText());
        }
      }

      Set<String> values = new HashSet<>();
      for (JsonNode value : mapping.path("values")) {
        if (!values.add(value.asText())) {
          violations.add("duplicate raw result value for " + code + ": " + value.asText());
        }
      }
      if ("qualitative".equals(mapping.path("result_type").asText()) && values.isEmpty()) {
        violations.add("qualitative result has no raw values: " + code);
      }
    }

    return List.copyOf(violations);
  }

  private static JsonNode fixture(String name) throws IOException {
    return JSON.readTree(FIXTURE_ROOT.resolve(name).toFile());
  }

  private static JsonSchema loadSchema(String name) {
    try {
      return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(
        JSON.readTree(CONTRACT_ROOT.resolve(name).toFile())
      );
    } catch (IOException exception) {
      throw new ExceptionInInitializerError(exception);
    }
  }
}
