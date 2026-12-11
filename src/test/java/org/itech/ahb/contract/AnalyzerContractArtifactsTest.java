package org.itech.ahb.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.StrictErrorHandler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.hl7.fhir.r4.model.Bundle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("OGC-1054 v1 analyzer contract artifacts")
class AnalyzerContractArtifactsTest {

  private static final Path CONTRACT_ROOT = Path.of("contracts", "analyzer", "v1");
  private static final Path FIXTURE_ROOT = CONTRACT_ROOT.resolve("fixtures");
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final FhirContext FHIR = FhirContext.forR4();
  private static final JsonSchemaFactory SCHEMAS = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
  private static final String CONNECTION_ID_SYSTEM = "https://openelis-global.org/fhir/analyzer-connection-id";
  private static final String RAW_CODE_SYSTEM = "https://openelis-global.org/fhir/CodeSystem/analyzer-raw-code";
  private static final String SOURCE_TRANSPORT_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-source-transport";
  private static final String CONTRACT_VERSION_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-contract-version";
  private static final String PROFILE_ID_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-profile-id";
  private static final String PROFILE_REVISION_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-profile-revision";
  private static final String SOURCE_PROTOCOL_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-source-protocol";
  private static final String RESULT_CLASSIFICATION_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-result-classification";
  private static final String CONTROL_RECOGNITION_EXTENSION =
    "https://openelis-global.org/fhir/StructureDefinition/analyzer-control-recognition";

  @Test
  void setupCommandsRequireAnActiveSetupAcknowledgement() throws IOException {
    var command = (com.fasterxml.jackson.databind.node.ObjectNode) fixture("connection-activate.json");
    command.put("action", "START_SETUP");
    assertTrue(validationMessages("connection-runtime-command.schema.json", command).isEmpty());
    var acknowledgement = (com.fasterxml.jackson.databind.node.ObjectNode) fixture("connection-activate-ack.json");
    acknowledgement.put("action", "START_SETUP");
    assertFalse(validationMessages("connection-runtime-ack.schema.json", acknowledgement).isEmpty());
    acknowledgement.put("receptionPurpose", "SETUP");
    assertTrue(validationMessages("connection-runtime-ack.schema.json", acknowledgement).isEmpty());
    acknowledgement.put("receptionPurpose", "ROUTINE");
    assertFalse(validationMessages("connection-runtime-ack.schema.json", acknowledgement).isEmpty());
  }

  @Test
  void normalizedTwelveRequiresExactlyOneValidDeliveryPurpose() throws IOException {
    var bundle = fixture("normalized-known-test.fhir.json");
    var device = java.util.stream.StreamSupport.stream(bundle.path("entry").spliterator(), false)
      .map(entry -> entry.path("resource"))
      .filter(resource -> "Device".equals(resource.path("resourceType").asText()))
      .findFirst()
      .orElseThrow();
    for (var extension : device.path("extension")) {
      if (CONTRACT_VERSION_EXTENSION.equals(extension.path("url").asText())) {
        ((com.fasterxml.jackson.databind.node.ObjectNode) extension).put("valueString", "1.2");
      }
    }
    String url = "https://openelis-global.org/fhir/StructureDefinition/analyzer-delivery-purpose";
    var extensions = (com.fasterxml.jackson.databind.node.ArrayNode) device.path("extension");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", bundle).isEmpty());
    var purpose = extensions.addObject().put("url", url).put("valueCode", "SETUP");
    assertTrue(validationMessages("normalized-fhir-bundle.schema.json", bundle).isEmpty());
    purpose.put("valueCode", "unknown");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", bundle).isEmpty());
    purpose.put("valueCode", "SETUP");
    extensions.addObject().put("url", url).put("valueCode", "ROUTINE");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", bundle).isEmpty());
  }

  @Test
  @DisplayName("durable connection create, read, and update use one versioned boundary")
  void durableConnectionFixturesConform() throws IOException {
    assertConforms("connection-create.schema.json", "connection-create.json");
    assertConforms("analyzer-connection.schema.json", "analyzer-connection.json");
    assertConforms("connection-update.schema.json", "connection-update.json");

    JsonNode create = fixture("connection-create.json");
    JsonNode update = fixture("connection-update.json");
    JsonNode connection = fixture("analyzer-connection.json");
    assertEquals("1.0", create.path("schemaVersion").asText());
    assertEquals(create.path("clientAnalyzerId"), connection.path("clientAnalyzerId"));
    assertEquals(create.path("profileRef"), connection.path("profileRef"));
    assertEquals(3, update.path("expectedConfigRevision").asInt());
    assertEquals(4, connection.path("configRevision").asInt());
    assertFalse(connection.path("configFingerprint").asText().isBlank());
    assertTrue(connection.path("fields").isArray());
    assertTrue(connection.path("fields").size() > 0);
  }

  @Test
  @DisplayName("probe and runtime commands identify an exact saved connection revision")
  void commandFixturesConform() throws IOException {
    assertConforms("connection-probe-request.schema.json", "connection-probe-request.json");
    assertConforms("connection-probe-result.schema.json", "connection-probe-result.json");
    assertConforms("connection-runtime-command.schema.json", "connection-activate.json");
    assertConforms("connection-runtime-command.schema.json", "connection-deactivate.json");
    assertConforms("connection-runtime-ack.schema.json", "connection-activate-ack.json");
    assertConforms("connection-runtime-ack.schema.json", "connection-deactivate-ack.json");

    JsonNode probeRequest = fixture("connection-probe-request.json");
    JsonNode probeResult = fixture("connection-probe-result.json");
    assertEquals(probeRequest.path("requestId"), probeResult.path("requestId"));
    assertEquals(probeRequest.path("connectionId"), probeResult.path("connectionId"));
    assertEquals(probeRequest.path("expectedConfigRevision"), probeResult.path("configRevision"));
    assertTrue(probeResult.path("nonMutating").asBoolean());

    JsonNode command = fixture("connection-activate.json");
    JsonNode acknowledgement = fixture("connection-activate-ack.json");
    assertEquals(command.path("commandId"), acknowledgement.path("commandId"));
    assertEquals(command.path("connectionId"), acknowledgement.path("connectionId"));
    assertEquals(command.path("expectedConfigRevision"), acknowledgement.path("configRevision"));
    assertEquals("ACTIVE", acknowledgement.path("actualRuntimeState").asText());
    assertTrue(acknowledgement.path("runtimeFingerprint").asText().matches("sha256:[0-9a-f]{64}"));
  }

  @Test
  @DisplayName("applied runtime acknowledgements cannot contradict their command")
  void appliedRuntimeAcknowledgementMatchesCommand() throws IOException {
    JsonNode invalid = fixture("connection-activate-ack.json").deepCopy();
    ((com.fasterxml.jackson.databind.node.ObjectNode) invalid).put("desiredRuntimeState", "INACTIVE");
    ((com.fasterxml.jackson.databind.node.ObjectNode) invalid).put("actualRuntimeState", "INACTIVE");

    assertFalse(validationMessages("connection-runtime-ack.schema.json", invalid).isEmpty());
  }

  @Test
  @DisplayName("profile catalog fixture carries the human-readable recognition summary")
  void profileCatalogFixtureConforms() throws IOException {
    JsonNode summary = fixture("profile-catalog-response.json")
      .path("profiles")
      .path(0)
      .path("controlRecognitionSummary");
    JsonNode summarySchema = JSON.readTree(CONTRACT_ROOT.resolve("profile-catalog-entry.schema.json").toFile())
      .path("properties")
      .path("controlRecognitionSummary");
    Set<ValidationMessage> messages = SCHEMAS.getSchema(summarySchema).validate(summary);
    assertTrue(messages.isEmpty(), messages.toString());
    assertEquals("RULES", summary.path("mode").asText());
    assertFalse(summary.path("conditions").isEmpty());
    JsonNode condition = summary.path("conditions").path(0);
    assertEquals("FIELD_VALUE_EQUALS", condition.path("kind").asText());
    assertEquals("Control task", condition.path("sourceLabel").asText());
    assertEquals("Positive", condition.path("value").asText());
    assertFalse(condition.has("targetField"));
    assertFalse(condition.has("operand"));
  }

  @Test
  @DisplayName("known, unknown, control, non-match, NONE, and FILE traffic conform to normalized FHIR v1")
  void normalizedTrafficFixturesConform() throws IOException {
    for (String fixture : new String[] {
      "normalized-known-test.fhir.json",
      "normalized-explicit-parts.fhir.json",
      "normalized-unknown-test.fhir.json",
      "normalized-unknown-value.fhir.json",
      "normalized-qc.fhir.json",
      "normalized-nonmatch.fhir.json",
      "normalized-none.fhir.json",
      "normalized-file.fhir.json",
      "normalized-sample-flag.fhir.json"
    }) {
      assertConforms("normalized-fhir-bundle.schema.json", fixture);
      Bundle bundle = FHIR.newJsonParser()
        .setParserErrorHandler(new StrictErrorHandler())
        .parseResource(Bundle.class, Files.readString(FIXTURE_ROOT.resolve(fixture)));
      assertNotNull(bundle);
      assertEquals(Bundle.BundleType.TRANSACTION, bundle.getType());

      JsonNode device = firstResource(fixture(fixture), "Device");
      assertTrue(hasExtension(device, CONTRACT_VERSION_EXTENSION));
      assertTrue(hasExtension(device, PROFILE_ID_EXTENSION));
      assertTrue(hasExtension(device, PROFILE_REVISION_EXTENSION));
      assertTrue(hasExtension(device, SOURCE_PROTOCOL_EXTENSION));

      JsonNode observation = firstObservation(fixture(fixture));
      assertTrue(hasExtension(observation, RESULT_CLASSIFICATION_EXTENSION));
      assertTrue(hasExtension(observation, CONTROL_RECOGNITION_EXTENSION));
    }
  }

  @Test
  @DisplayName("normalized traffic requires the exact durable Bridge connection identity")
  void normalizedTrafficRequiresBridgeConnectionIdentity() throws IOException {
    for (String fixtureName : new String[] {
      "normalized-known-test.fhir.json",
      "normalized-unknown-test.fhir.json",
      "normalized-unknown-value.fhir.json",
      "normalized-qc.fhir.json",
      "normalized-nonmatch.fhir.json",
      "normalized-none.fhir.json",
      "normalized-file.fhir.json",
      "normalized-sample-flag.fhir.json"
    }) {
      JsonNode fixture = fixture(fixtureName);
      JsonNode device = firstResource(fixture, "Device");
      assertTrue(hasIdentifier(device, CONNECTION_ID_SYSTEM, "bridge-connection-7f3c"));

      JsonNode duplicateIdentity = fixture.deepCopy();
      var identifiers = (com.fasterxml.jackson.databind.node.ArrayNode) firstResource(duplicateIdentity, "Device").path(
        "identifier"
      );
      var duplicate = identifiers.addObject().put("system", CONNECTION_ID_SYSTEM).put("value", "another-connection");
      assertFalse(validationMessages("normalized-fhir-bundle.schema.json", duplicateIdentity).isEmpty());
      duplicate.remove("value");
      assertFalse(validationMessages("normalized-fhir-bundle.schema.json", duplicateIdentity).isEmpty());

      com.fasterxml.jackson.databind.node.ObjectNode withoutConnectionId = fixture.deepCopy();
      removeIdentifier(firstResource(withoutConnectionId, "Device"), CONNECTION_ID_SYSTEM);
      assertFalse(validationMessages("normalized-fhir-bundle.schema.json", withoutConnectionId).isEmpty());
    }
  }

  @Test
  @DisplayName("known and unknown fixtures preserve raw identity without inventing a local binding")
  void normalizedIdentityCasesAreDistinct() throws IOException {
    JsonNode known = firstObservation(fixture("normalized-known-test.fhir.json"));
    assertTrue(hasCoding(known, RAW_CODE_SYSTEM, "WBC"));
    assertTrue(hasCoding(known, "http://loinc.org", "6690-2"));

    JsonNode unknownTest = firstObservation(fixture("normalized-unknown-test.fhir.json"));
    assertTrue(hasCoding(unknownTest, RAW_CODE_SYSTEM, "VENDOR-NEW-42"));
    assertFalse(hasCodingSystem(unknownTest, "http://loinc.org"));

    JsonNode unknownValue = firstObservation(fixture("normalized-unknown-value.fhir.json"));
    assertTrue(hasCoding(unknownValue, RAW_CODE_SYSTEM, "HIV-INTERP"));
    assertEquals("INDETERMINATE-VENDOR-X", unknownValue.path("valueString").asText());
  }

  @Test
  @DisplayName("normalized observations reject duplicate classification extensions")
  void duplicateClassificationsAreRejected() throws IOException {
    for (String fixtureName : new String[] { "normalized-known-test.fhir.json", "normalized-qc.fhir.json" }) {
      JsonNode bundle = fixture(fixtureName);
      var extensions = (com.fasterxml.jackson.databind.node.ArrayNode) firstObservation(bundle).path("extension");
      JsonNode classification = findExtension(firstObservation(bundle), RESULT_CLASSIFICATION_EXTENSION).deepCopy();
      extensions.add(classification);
      assertFalse(validationMessages("normalized-fhir-bundle.schema.json", bundle).isEmpty());
      ((com.fasterxml.jackson.databind.node.ObjectNode) classification).remove("valueCode");
      assertFalse(
        validationMessages("normalized-fhir-bundle.schema.json", bundle).isEmpty(),
        "a malformed duplicate must not evade classification cardinality"
      );
    }
  }

  @Test
  @DisplayName("QC and FILE fixtures carry their required routing context")
  void qcAndFileContextIsExplicit() throws IOException {
    JsonNode qc = firstObservation(fixture("normalized-qc.fhir.json"));
    assertTrue(
      StreamSupport.stream(qc.path("meta").path("tag").spliterator(), false).anyMatch(
        tag -> "QC".equals(tag.path("code").asText())
      )
    );
    assertEquals("CONTROL", extensionValueCode(qc, RESULT_CLASSIFICATION_EXTENSION));

    JsonNode nonmatch = firstObservation(fixture("normalized-nonmatch.fhir.json"));
    assertEquals("PATIENT", extensionValueCode(nonmatch, RESULT_CLASSIFICATION_EXTENSION));
    assertFalse(
      StreamSupport.stream(nonmatch.path("meta").path("tag").spliterator(), false).anyMatch(
        tag -> "QC".equals(tag.path("code").asText())
      )
    );

    JsonNode none = firstObservation(fixture("normalized-none.fhir.json"));
    assertEquals("PATIENT", extensionValueCode(none, RESULT_CLASSIFICATION_EXTENSION));

    JsonNode file = firstObservation(fixture("normalized-file.fhir.json"));
    assertTrue(
      StreamSupport.stream(file.path("extension").spliterator(), false).anyMatch(
        extension ->
          SOURCE_TRANSPORT_EXTENSION.equals(extension.path("url").asText()) &&
          "FILE".equals(extension.path("valueCode").asText())
      )
    );
  }

  @Test
  @DisplayName("connection contracts exclude OpenELIS binding and operational QC authority")
  void connectionContractsExcludeOpenElisAuthority() throws IOException {
    for (String foreignField : new String[] {
      "openelisTestId",
      "openelisResultOptionId",
      "labUnitId",
      "controlLots",
      "qcRules",
      "westgard",
      "operationalQc"
    }) {
      JsonNode invalid = fixture("connection-create.json").deepCopy();
      ((com.fasterxml.jackson.databind.node.ObjectNode) invalid).set(foreignField, JSON.createObjectNode());
      assertFalse(
        validationMessages("connection-create.schema.json", invalid).isEmpty(),
        () -> "connection create accepted foreign field " + foreignField
      );
    }
  }

  @Test
  @DisplayName("connection requests accept fields a newer OpenELIS adds")
  void connectionRequestsAcceptAddedFields() throws IOException {
    for (String[] pair : new String[][] {
      { "connection-create.schema.json", "connection-create.json" },
      { "connection-update.schema.json", "connection-update.json" },
      { "connection-probe-request.schema.json", "connection-probe-request.json" },
      { "connection-runtime-command.schema.json", "connection-activate.json" }
    }) {
      com.fasterxml.jackson.databind.node.ObjectNode request = (com.fasterxml.jackson.databind.node.ObjectNode) fixture(
        pair[1]
      ).deepCopy();
      request.put("addedByANewerOpenElis", true);
      if (request.path("profileRef").isObject()) {
        ((com.fasterxml.jackson.databind.node.ObjectNode) request.path("profileRef")).put("addedByANewerOpenElis", 1);
      }
      var messages = validationMessages(pair[0], request);
      assertTrue(messages.isEmpty(), () -> pair[0] + " refused an added field: " + messages);
    }
  }

  @Test
  @DisplayName("generic connection values reject foreign-authority aliases")
  void connectionValuesRejectForeignAuthorityAliases() throws IOException {
    for (String reservedKey : new String[] {
      "controlLot",
      "qcRule",
      "westgardEnabled",
      "classifierState",
      "openelisTestId",
      "labUnitId",
      "testCodeLoinc"
    }) {
      JsonNode invalid = fixture("connection-create.json").deepCopy();
      ((com.fasterxml.jackson.databind.node.ObjectNode) invalid.path("values")).put(
          reservedKey,
          "must-not-cross-boundary"
        );
      assertFalse(
        validationMessages("connection-create.schema.json", invalid).isEmpty(),
        () -> "connection values accepted reserved key " + reservedKey
      );
    }
  }

  @Test
  @DisplayName("secret values are masked and never returned as current values")
  void connectionResponseMasksSecrets() throws IOException {
    JsonNode connection = fixture("analyzer-connection.json");
    JsonNode secret = StreamSupport.stream(connection.path("fields").spliterator(), false)
      .filter(field -> "SECRET".equals(field.path("inputKind").asText()))
      .findFirst()
      .orElseThrow();
    assertTrue(secret.path("isSet").asBoolean());
    assertFalse(secret.path("maskedValue").asText().isBlank());
    assertFalse(secret.has("currentValue"));

    ((com.fasterxml.jackson.databind.node.ObjectNode) secret).put("currentValue", "exposed-secret");
    assertFalse(validationMessages("analyzer-connection.schema.json", connection).isEmpty());
  }

  @Test
  @DisplayName("the folders a field's value must lie under are absolute paths")
  void allowedRootsAreAbsolutePaths() throws IOException {
    JsonNode connection = fixture("analyzer-connection.json");
    var field = (com.fasterxml.jackson.databind.node.ObjectNode) connection.path("fields").get(0);

    field.putArray("allowedRoots").add("/data/analyzer-imports");
    assertTrue(validationMessages("analyzer-connection.schema.json", connection).isEmpty());

    field.putArray("allowedRoots").add("C:\\data\\imports");
    assertTrue(validationMessages("analyzer-connection.schema.json", connection).isEmpty());

    field.putArray("allowedRoots").add("C:/data/imports");
    assertTrue(validationMessages("analyzer-connection.schema.json", connection).isEmpty());

    field.putArray("allowedRoots").add("\\\\server\\share\\imports");
    assertTrue(validationMessages("analyzer-connection.schema.json", connection).isEmpty());

    field.putArray("allowedRoots").add("analyzer-imports");
    assertFalse(validationMessages("analyzer-connection.schema.json", connection).isEmpty());

    field.putArray("allowedRoots").add("C:data\\imports");
    assertFalse(validationMessages("analyzer-connection.schema.json", connection).isEmpty());
  }

  @Test
  @DisplayName("normalized traffic rejects loss of raw analyzer code or value")
  void normalizedTrafficRequiresRawContext() throws IOException {
    JsonNode withoutRawCode = fixture("normalized-known-test.fhir.json").deepCopy();
    JsonNode codings = firstObservation(withoutRawCode).path("code").path("coding");
    ((com.fasterxml.jackson.databind.node.ArrayNode) codings).remove(0);
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", withoutRawCode).isEmpty());

    JsonNode withoutRawValue = fixture("normalized-known-test.fhir.json").deepCopy();
    JsonNode extensions = firstObservation(withoutRawValue).path("extension");
    ((com.fasterxml.jackson.databind.node.ArrayNode) extensions).remove(0);
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", withoutRawValue).isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = { "analyzer-raw-value", "analyzer-source-transport" })
  @DisplayName("Observation provenance fields are singular even when a duplicate is malformed")
  void normalizedProvenanceRejectsDuplicates(String field) throws IOException {
    String url = "https://openelis-global.org/fhir/StructureDefinition/" + field;
    for (boolean malformed : new boolean[] { false, true }) {
      JsonNode invalid = fixture("normalized-known-test.fhir.json").deepCopy();
      JsonNode observation = firstObservation(invalid);
      com.fasterxml.jackson.databind.node.ObjectNode duplicate =
        (com.fasterxml.jackson.databind.node.ObjectNode) findExtension(observation, url).deepCopy();
      if (malformed) {
        duplicate.remove("valueString");
        duplicate.remove("valueCode");
      }
      ((com.fasterxml.jackson.databind.node.ArrayNode) observation.path("extension")).add(duplicate);
      assertFalse(
        validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty(),
        () -> "accepted duplicate " + field + " (malformed=" + malformed + ")"
      );
    }
  }

  @Test
  @DisplayName("normalized classification and recognition evidence cannot contradict each other")
  void normalizedClassificationAndRecognitionMustAgree() throws IOException {
    JsonNode controlAsPatient = fixture("normalized-qc.fhir.json").deepCopy();
    ((com.fasterxml.jackson.databind.node.ObjectNode) findExtension(
        firstObservation(controlAsPatient),
        RESULT_CLASSIFICATION_EXTENSION
      )).put("valueCode", "PATIENT");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", controlAsPatient).isEmpty());

    JsonNode nonmatchAsControl = fixture("normalized-nonmatch.fhir.json").deepCopy();
    ((com.fasterxml.jackson.databind.node.ObjectNode) findExtension(
        firstObservation(nonmatchAsControl),
        RESULT_CLASSIFICATION_EXTENSION
      )).put("valueCode", "CONTROL");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", nonmatchAsControl).isEmpty());
  }

  @Test
  @DisplayName("every Observation carries normalized analyzer provenance")
  void normalizedSchemaConstrainsEveryObservation() throws IOException {
    JsonNode invalid = fixture("normalized-known-test.fhir.json").deepCopy();
    com.fasterxml.jackson.databind.node.ArrayNode entries =
      (com.fasterxml.jackson.databind.node.ArrayNode) invalid.path("entry");
    com.fasterxml.jackson.databind.node.ObjectNode extraObservation = StreamSupport.stream(entries.spliterator(), false)
      .filter(entry -> "Observation".equals(entry.path("resource").path("resourceType").asText()))
      .map(JsonNode::deepCopy)
      .map(com.fasterxml.jackson.databind.node.ObjectNode.class::cast)
      .findFirst()
      .orElseThrow();
    ((com.fasterxml.jackson.databind.node.ObjectNode) extraObservation.path("resource")).remove("extension");
    entries.add(extraObservation);

    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
  }

  @Test
  @DisplayName("RULES outcomes agree with every rule evaluation")
  void rulesOutcomeRequiresConsistentEvaluationEvidence() throws IOException {
    JsonNode matchWithoutMatchedRule = fixture("normalized-qc.fhir.json").deepCopy();
    setFirstEvaluationMatched(firstObservation(matchWithoutMatchedRule), false);
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", matchWithoutMatchedRule).isEmpty());

    JsonNode noMatchWithMatchedRule = fixture("normalized-nonmatch.fhir.json").deepCopy();
    setFirstEvaluationMatched(firstObservation(noMatchWithMatchedRule), true);
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", noMatchWithMatchedRule).isEmpty());

    JsonNode rulesNotEvaluated = fixture("normalized-nonmatch.fhir.json").deepCopy();
    recognitionPart(firstObservation(rulesNotEvaluated), "outcome").put("valueCode", "NOT_EVALUATED");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", rulesNotEvaluated).isEmpty());
  }

  @Test
  @DisplayName("a matching recognition evaluation carries complete rule and source evidence")
  void matchedRecognitionEvaluationRequiresCompleteEvidence() throws IOException {
    JsonNode invalid = fixture("normalized-qc.fhir.json").deepCopy();
    setFirstEvaluationMatched(firstObservation(invalid), false);

    com.fasterxml.jackson.databind.node.ObjectNode incompleteMatch = JSON.createObjectNode();
    incompleteMatch.put("url", "evaluation");
    com.fasterxml.jackson.databind.node.ArrayNode parts = incompleteMatch.putArray("extension");
    parts.addObject().put("url", "matched").put("valueBoolean", true);
    ((com.fasterxml.jackson.databind.node.ArrayNode) findExtension(
        firstObservation(invalid),
        CONTROL_RECOGNITION_EXTENSION
      ).path("extension")).add(incompleteMatch);

    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
  }

  @Test
  @DisplayName("each Observation has exactly one control recognition extension")
  void controlRecognitionExtensionIsSingular() throws IOException {
    JsonNode invalid = fixture("normalized-qc.fhir.json").deepCopy();
    JsonNode observation = firstObservation(invalid);
    JsonNode duplicate = findExtension(observation, CONTROL_RECOGNITION_EXTENSION).deepCopy();
    ((com.fasterxml.jackson.databind.node.ArrayNode) observation.path("extension")).add(duplicate);

    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
    ((com.fasterxml.jackson.databind.node.ObjectNode) duplicate).remove("extension");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = { "mode", "outcome", "recognitionFingerprint" })
  void recognitionSummaryFieldsRejectMalformedDuplicates(String field) throws IOException {
    JsonNode invalid = fixture("normalized-qc.fhir.json");
    JsonNode recognition = findExtension(firstObservation(invalid), CONTROL_RECOGNITION_EXTENSION);
    var parts = (com.fasterxml.jackson.databind.node.ArrayNode) recognition.path("extension");
    JsonNode duplicate = findExtension(recognition, field).deepCopy();
    parts.add(duplicate);
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty(), field);
    ((com.fasterxml.jackson.databind.node.ObjectNode) duplicate).remove(java.util.List.of("valueCode", "valueString"));
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty(), field);
  }

  @Test
  void normalizedBundleRejectsMultipleDevicesIncludingMalformedDevices() throws IOException {
    JsonNode invalid = fixture("normalized-qc.fhir.json");
    var entries = (com.fasterxml.jackson.databind.node.ArrayNode) invalid.path("entry");
    JsonNode secondEntry = StreamSupport.stream(entries.spliterator(), false)
      .filter(entry -> "Device".equals(entry.path("resource").path("resourceType").asText()))
      .findFirst()
      .orElseThrow()
      .deepCopy();
    ((com.fasterxml.jackson.databind.node.ObjectNode) secondEntry).put("fullUrl", "urn:uuid:second-device");
    entries.add(secondEntry);
    var second = secondEntry.path("resource");
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
    ((com.fasterxml.jackson.databind.node.ObjectNode) second).remove(java.util.List.of("identifier", "extension"));
    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = { "ruleKey", "sourceField", "rawValue", "matched", "sourcePresent" })
  @DisplayName("recognition evaluation fields are singular")
  void recognitionEvaluationFieldsAreSingular(String field) throws IOException {
    JsonNode invalid = fixture("normalized-qc.fhir.json").deepCopy();
    JsonNode evaluation = recognitionPart(firstObservation(invalid), "evaluation");
    com.fasterxml.jackson.databind.node.ArrayNode parts =
      (com.fasterxml.jackson.databind.node.ArrayNode) evaluation.path("extension");
    JsonNode duplicate = findExtension(evaluation, field).deepCopy();
    parts.add(duplicate);

    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty(), field);

    ((com.fasterxml.jackson.databind.node.ObjectNode) duplicate).remove(
        java.util.List.of("valueString", "valueBoolean")
      );
    assertFalse(
      validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty(),
      "a malformed duplicate must not evade the " + field + " cardinality check"
    );
  }

  @Test
  @DisplayName("bulk full-state registration artifacts are absent")
  void fullStateRegistrationArtifactsAreAbsent() {
    for (String removed : new String[] {
      "registration-sync.schema.json",
      "registration-sync-result.schema.json",
      "fixtures/registration-initial.json",
      "fixtures/registration-next.json",
      "fixtures/registration-result.json"
    }) {
      assertFalse(Files.exists(CONTRACT_ROOT.resolve(removed)), removed);
    }
  }

  @Test
  @DisplayName("NONE recognition has exactly one NOT_EVALUATED outcome")
  void noneRecognitionRejectsAdditionalOutcome() throws IOException {
    JsonNode invalid = fixture("normalized-none.fhir.json").deepCopy();
    com.fasterxml.jackson.databind.node.ObjectNode extraOutcome = JSON.createObjectNode();
    extraOutcome.put("url", "outcome");
    extraOutcome.put("valueCode", "MATCH");
    ((com.fasterxml.jackson.databind.node.ArrayNode) findExtension(
        firstObservation(invalid),
        CONTROL_RECOGNITION_EXTENSION
      ).path("extension")).add(extraOutcome);

    assertFalse(validationMessages("normalized-fhir-bundle.schema.json", invalid).isEmpty());
  }

  private static void assertConforms(String schemaName, String fixtureName) throws IOException {
    Set<ValidationMessage> messages = validationMessages(schemaName, fixture(fixtureName));
    assertTrue(messages.isEmpty(), () -> fixtureName + " violates " + schemaName + ": " + messages);
  }

  private static Set<ValidationMessage> validationMessages(String schemaName, JsonNode instance) throws IOException {
    JsonSchema schema = SCHEMAS.getSchema(JSON.readTree(CONTRACT_ROOT.resolve(schemaName).toFile()));
    return schema.validate(instance);
  }

  private static JsonNode fixture(String name) throws IOException {
    return JSON.readTree(FIXTURE_ROOT.resolve(name).toFile());
  }

  private static JsonNode firstObservation(JsonNode bundle) {
    return firstResource(bundle, "Observation");
  }

  private static JsonNode firstResource(JsonNode bundle, String resourceType) {
    return StreamSupport.stream(bundle.path("entry").spliterator(), false)
      .map(entry -> entry.path("resource"))
      .filter(resource -> resourceType.equals(resource.path("resourceType").asText()))
      .findFirst()
      .orElseThrow();
  }

  private static boolean hasExtension(JsonNode resource, String url) {
    return StreamSupport.stream(resource.path("extension").spliterator(), false).anyMatch(
      extension -> url.equals(extension.path("url").asText())
    );
  }

  private static boolean hasIdentifier(JsonNode resource, String system, String value) {
    return StreamSupport.stream(resource.path("identifier").spliterator(), false).anyMatch(
      identifier -> system.equals(identifier.path("system").asText()) && value.equals(identifier.path("value").asText())
    );
  }

  private static void removeIdentifier(JsonNode resource, String system) {
    com.fasterxml.jackson.databind.node.ArrayNode identifiers =
      (com.fasterxml.jackson.databind.node.ArrayNode) resource.path("identifier");
    for (int index = identifiers.size() - 1; index >= 0; index--) {
      if (system.equals(identifiers.path(index).path("system").asText())) {
        identifiers.remove(index);
      }
    }
  }

  private static String extensionValueCode(JsonNode resource, String url) {
    return StreamSupport.stream(resource.path("extension").spliterator(), false)
      .filter(extension -> url.equals(extension.path("url").asText()))
      .map(extension -> extension.path("valueCode").asText())
      .findFirst()
      .orElse("");
  }

  private static JsonNode findExtension(JsonNode resource, String url) {
    return StreamSupport.stream(resource.path("extension").spliterator(), false)
      .filter(extension -> url.equals(extension.path("url").asText()))
      .findFirst()
      .orElseThrow();
  }

  private static com.fasterxml.jackson.databind.node.ObjectNode recognitionPart(JsonNode observation, String url) {
    JsonNode recognition = findExtension(observation, CONTROL_RECOGNITION_EXTENSION);
    return StreamSupport.stream(recognition.path("extension").spliterator(), false)
      .filter(extension -> url.equals(extension.path("url").asText()))
      .map(com.fasterxml.jackson.databind.node.ObjectNode.class::cast)
      .findFirst()
      .orElseThrow();
  }

  private static void setFirstEvaluationMatched(JsonNode observation, boolean matched) {
    JsonNode evaluation = recognitionPart(observation, "evaluation");
    StreamSupport.stream(evaluation.path("extension").spliterator(), false)
      .filter(part -> "matched".equals(part.path("url").asText()))
      .map(com.fasterxml.jackson.databind.node.ObjectNode.class::cast)
      .findFirst()
      .orElseThrow()
      .put("valueBoolean", matched);
  }

  private static boolean hasCoding(JsonNode observation, String system, String code) {
    return StreamSupport.stream(observation.path("code").path("coding").spliterator(), false).anyMatch(
      coding -> system.equals(coding.path("system").asText()) && code.equals(coding.path("code").asText())
    );
  }

  private static boolean hasCodingSystem(JsonNode observation, String system) {
    return StreamSupport.stream(observation.path("code").path("coding").spliterator(), false).anyMatch(
      coding -> system.equals(coding.path("system").asText())
    );
  }
}
