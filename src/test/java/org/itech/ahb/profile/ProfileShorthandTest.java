package org.itech.ahb.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

/** A profile file may state an answer, its citation and a standard connection field once. */
class ProfileShorthandTest {

  private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
  private static final Path SHIPPED = Path.of("src", "main", "resources", "analyzer-profiles");
  private static final Path TEMPLATES = Path.of("templates");
  private static final Path STANDARD_FIELDS = Path.of("contracts", "analyzer", "v1", "standard-connection-fields.json");
  private static final JsonSchema SCHEMA = schema();

  private final ProfileShorthand shorthand = new ProfileShorthand(JSON);
  private final AnalyzerProfileValidator validator = new AnalyzerProfileValidator(JSON);

  @TempDir
  Path catalogDirectory;

  static Stream<Path> shippedProfiles() throws IOException {
    return jsonFiles(SHIPPED);
  }

  static Stream<Path> templates() throws IOException {
    return jsonFiles(TEMPLATES);
  }

  @ParameterizedTest
  @MethodSource("shippedProfiles")
  void aShippedProfileWrittenOnceIsTheSameRevisionAsWrittenOut(Path file) throws Exception {
    ObjectNode written = expanded(read(file));
    ObjectNode shortened = shorten(written);

    assertThat(expanded(shortened)).isEqualTo(written);
    assertThat(validator.validationIssues(shortened)).as("as written").isEmpty();
    assertThat(SCHEMA.validate(shortened)).as("against the schema file, as written").isEmpty();
    assertThat(served(shortened, "shortened.json")).isEqualTo(served(written, "written.json"));
  }

  @ParameterizedTest
  @MethodSource("templates")
  void aTemplateWrittenOnceIsTheSameDraftAsWrittenOut(Path file) throws Exception {
    ObjectNode written = expanded(read(file));
    ObjectNode shortened = shorten(written);

    assertThat(expanded(shortened)).isEqualTo(written);
    assertThat(validator.draftIssues(shortened)).isEqualTo(validator.draftIssues(written));

    AnalyzerProfileCatalog catalog = new AnalyzerProfileCatalog(
      catalogDirectory,
      List.of(),
      JSON,
      Clock.systemUTC(),
      UUID::randomUUID
    );
    var draft = catalog.createDraft("Written once from " + file.getFileName(), "author");
    var edited = catalog.updateDraft(draft.draftId(), shortened, "author");
    assertThat(edited.validationIssues()).isEmpty();
    assertThat(edited.profile().has("value_codes")).isFalse();
    assertThat(edited.profile().path("connectionFields")).isEqualTo(written.path("connectionFields"));
  }

  @Test
  void aSharedAnswerFillsEveryTestAndPartThatListsTheValue() throws Exception {
    ObjectNode profile = profile(
      """
      {
        "value_codes": { "POS": [{ "system": "http://snomed.info/sct", "code": "10828004" }] },
        "translations": { "POS": ["POSITIF"], "ERROR": ["ERREUR"] },
        "default_test_mappings": [
          {
            "test_code": "A",
            "values": ["POS", "NEG"],
            "run_failure_values": ["ERROR"],
            "components": [{ "code": "part", "values": ["POS"] }]
          },
          { "test_code": "B", "values": ["NEG"] }
        ]
      }
      """
    );

    assertThat(shorthand.expand(profile)).isTrue();

    assertThat(profile).isEqualTo(
      profile(
        """
        {
          "default_test_mappings": [
            {
              "test_code": "A",
              "values": ["POS", "NEG"],
              "run_failure_values": ["ERROR"],
              "value_codes": { "POS": [{ "system": "http://snomed.info/sct", "code": "10828004" }] },
              "translations": { "POS": ["POSITIF"], "ERROR": ["ERREUR"] },
              "components": [
                {
                  "code": "part",
                  "values": ["POS"],
                  "value_codes": { "POS": [{ "system": "http://snomed.info/sct", "code": "10828004" }] },
                  "translations": { "POS": ["POSITIF"] }
                }
              ]
            },
            { "test_code": "B", "values": ["NEG"] }
          ]
        }
        """
      )
    );
  }

  @Test
  void aLocalEntryReplacesTheSharedOneForThatValueOnly() throws Exception {
    ObjectNode profile = profile(
      """
      {
        "translations": { "INVALID": ["ERRO"], "POS": ["POSITIF"] },
        "default_test_mappings": [
          { "test_code": "A", "values": ["INVALID", "POS"], "translations": { "INVALID": ["INVALIDO"] } }
        ]
      }
      """
    );

    shorthand.expand(profile);

    assertThat(profile.path("default_test_mappings").get(0).path("translations")).isEqualTo(
      profile(
        """
        { "INVALID": ["INVALIDO"], "POS": ["POSITIF"] }
        """
      )
    );
  }

  @Test
  void aTestTakesTheProfilesCitationOrTheFieldItLeavesOut() throws Exception {
    ObjectNode profile = profile(
      """
      {
        "source": { "document": "Manual 4.0", "section": "C.5" },
        "default_test_mappings": [
          { "test_code": "A" },
          { "test_code": "B", "source": { "section": "C.5, microscope" } },
          { "test_code": "C", "source": { "document": "Insert", "section": "2" } }
        ]
      }
      """
    );

    shorthand.expand(profile);

    assertThat(profile).isEqualTo(
      profile(
        """
        {
          "default_test_mappings": [
            { "test_code": "A", "source": { "document": "Manual 4.0", "section": "C.5" } },
            { "test_code": "B", "source": { "document": "Manual 4.0", "section": "C.5, microscope" } },
            { "test_code": "C", "source": { "document": "Insert", "section": "2" } }
          ]
        }
        """
      )
    );
  }

  @Test
  void aConnectionFieldNamedOnlyByKeyIsTheStandardFieldInItsPlace() throws Exception {
    JsonNode standard = JSON.readTree(STANDARD_FIELDS.toFile());
    ObjectNode own = profile(
      """
      { "key": "transport", "labelKey": "analyzer.connection.field.transport", "inputKind": "SELECT",
        "required": true, "choices": [{ "value": "TCP/IP", "labelKey": "analyzer.connection.transport.TCP/IP" }] }
      """
    );
    ObjectNode profile = JSON.createObjectNode();
    ArrayNode fields = profile.putArray("connectionFields");
    fields.addObject().put("key", "host");
    fields.add(own.deepCopy());
    fields.addObject().put("key", "port");

    shorthand.expand(profile);

    assertThat(profile.path("connectionFields")).containsExactly(
      standardField(standard, "host"),
      own,
      standardField(standard, "port")
    );
  }

  @Test
  void aProfileThatUsesNoFormIsLeftAsItIs() throws Exception {
    ObjectNode written = expanded(read(SHIPPED.resolve("cepheid-genexpert-astm.json")));
    ObjectNode copy = written.deepCopy();

    assertThat(shorthand.issues(copy)).isEmpty();
    assertThat(shorthand.expand(copy)).isFalse();
    assertThat(copy).isEqualTo(written);
  }

  @Test
  void whatTheWrittenFormCannotMeanIsNamed() throws Exception {
    ObjectNode profile = profile(
      """
      {
        "value_codes": { "MAYBE": [{ "system": "http://snomed.info/sct", "code": "1" }] },
        "translations": { "LATER": ["PLUS TARD"] },
        "default_test_mappings": [
          { "test_code": "A", "values": ["POS"], "run_failure_values": ["MAYBE"], "source": { "section": "2" } }
        ],
        "connectionFields": [{ "key": "colour" }]
      }
      """
    );

    assertThat(shorthand.issues(profile)).containsExactlyInAnyOrder(
      "$.value_codes names a value no test or part declares: MAYBE",
      "$.translations names a value no test or part declares: LATER",
      "$.default_test_mappings[0].source has no document and the profile states no source",
      "$.connectionFields[0] names a key with no standard field: colour"
    );
    assertThat(validator.validationIssues(profile)).contains(
      "$.connectionFields[0] names a key with no standard field: colour"
    );
  }

  private ObjectNode expanded(ObjectNode shortened) {
    ObjectNode copy = shortened.deepCopy();
    assertThat(shorthand.issues(copy)).isEmpty();
    shorthand.expand(copy);
    return copy;
  }

  private ObjectNode served(ObjectNode file, String filename) {
    byte[] content;
    try {
      content = JSON.writeValueAsBytes(file);
    } catch (IOException exception) {
      throw new IllegalStateException(exception);
    }
    Resource resource = new ByteArrayResource(content) {
      @Override
      public String getFilename() {
        return filename;
      }
    };
    AnalyzerProfileCatalog catalog = new AnalyzerProfileCatalog(
      catalogDirectory.resolve(filename),
      List.of(resource),
      JSON,
      Clock.systemUTC()
    );
    assertThat(catalog.issues()).isEmpty();
    return catalog.latest().get(0).profile();
  }

  /**
   * The file an author would write: each answer and the citation most tests share stated once, and
   * every connection field the contract holds a standard for named by its key.
   */
  private static ObjectNode shorten(ObjectNode written) throws IOException {
    ObjectNode profile = written.deepCopy();
    List<ObjectNode> owners = new ArrayList<>();
    for (JsonNode test : profile.path("default_test_mappings")) {
      owners.add((ObjectNode) test);
      test.path("components").forEach(component -> owners.add((ObjectNode) component));
    }
    share(profile, owners, "value_codes", List.of("values"));
    share(profile, owners, "translations", List.of("values", "run_failure_values"));
    shareSource(profile);

    JsonNode standard = JSON.readTree(STANDARD_FIELDS.toFile());
    ArrayNode fields = (ArrayNode) profile.path("connectionFields");
    for (int index = 0; index < fields.size(); index++) {
      String key = fields.get(index).path("key").asText();
      if (fields.get(index).equals(standardField(standard, key))) {
        fields.set(index, JSON.createObjectNode().put("key", key));
      }
    }
    return profile;
  }

  /** States a value's entry once when every owner that declares the value carries it, the common one shared. */
  private static void share(ObjectNode profile, List<ObjectNode> owners, String field, List<String> declaring) {
    Map<String, Map<JsonNode, Integer>> counts = new LinkedHashMap<>();
    Map<String, Boolean> everyOwnerHasOne = new HashMap<>();
    for (ObjectNode owner : owners) {
      for (String list : declaring) {
        for (JsonNode value : owner.path(list)) {
          JsonNode entry = owner.path(field).get(value.asText());
          if (entry == null) {
            everyOwnerHasOne.put(value.asText(), false);
          } else {
            everyOwnerHasOne.putIfAbsent(value.asText(), true);
            counts.computeIfAbsent(value.asText(), ignored -> new LinkedHashMap<>()).merge(entry, 1, Integer::sum);
          }
        }
      }
    }
    ObjectNode shared = JSON.createObjectNode();
    counts.forEach((value, entries) -> {
      if (everyOwnerHasOne.get(value)) {
        shared.set(value, entries.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey());
      }
    });
    if (shared.isEmpty()) {
      return;
    }
    for (ObjectNode owner : owners) {
      if (owner.path(field) instanceof ObjectNode entries) {
        shared
          .fields()
          .forEachRemaining(sharedEntry -> {
            if (sharedEntry.getValue().equals(entries.get(sharedEntry.getKey()))) {
              entries.remove(sharedEntry.getKey());
            }
          });
        if (entries.isEmpty()) {
          owner.remove(field);
        }
      }
    }
    profile.set(field, shared);
  }

  private static void shareSource(ObjectNode profile) {
    Map<JsonNode, Integer> counts = new LinkedHashMap<>();
    for (JsonNode test : profile.path("default_test_mappings")) {
      if (!test.has("source")) {
        return;
      }
      counts.merge(test.get("source"), 1, Integer::sum);
    }
    if (counts.isEmpty()) {
      return;
    }
    JsonNode common = counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
    for (JsonNode node : profile.path("default_test_mappings")) {
      ObjectNode test = (ObjectNode) node;
      ObjectNode source = (ObjectNode) test.get("source");
      if (source.equals(common)) {
        test.remove("source");
      } else if (source.path("document").equals(common.path("document"))) {
        source.remove("document");
      }
    }
    profile.set("source", common.deepCopy());
  }

  private static JsonNode standardField(JsonNode standard, String key) {
    for (JsonNode field : standard) {
      if (key.equals(field.path("key").asText())) {
        return field;
      }
    }
    return null;
  }

  private static JsonSchema schema() {
    try {
      return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(
        JSON.readTree(Path.of("contracts", "analyzer", "v1", "analyzer-profile.schema.json").toFile())
      );
    } catch (IOException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static ObjectNode read(Path file) throws IOException {
    return (ObjectNode) JSON.readTree(file.toFile());
  }

  private static ObjectNode profile(String json) throws IOException {
    return (ObjectNode) JSON.readTree(json);
  }

  private static Stream<Path> jsonFiles(Path folder) throws IOException {
    try (Stream<Path> files = Files.list(folder)) {
      return files.filter(file -> file.toString().endsWith(".json")).sorted().toList().stream();
    }
  }
}
