package org.itech.ahb.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class ShippedProfileCatalogTest {

  private static final Map<String, String> BASELINE_FINGERPRINTS = Map.of(
    "cepheid-genexpert-astm",
    "sha256:50bb9d31d3552ebc99157fbd1800b5a56abb8858873b50a54c3f1b6d95296812",
    "hain-fluorocycler-xt",
    "sha256:27d00d032fb941f29eca70bb80164941e65bb0ca307736fd2a376675b4e97383",
    "hain-fluorocycler-xt-madagascar",
    "sha256:cb2efe3cb5e9971cb1ffe7e490e6c8bf6ea7ab8998e981227e817fce4a7b6794",
    "kh-medical-radione-rp033",
    "sha256:f9171dfb65f1d7ef9cf717af6fbe10001af022dd1625d9d9d9b46431a43c3501",
    "mindray-bc5380",
    "sha256:e5193f0892538450401c5b78f5d5de15612cf6501a9bc8407aaf70ce7bce89ef",
    "thermo-quantstudio",
    "sha256:020855ff57e9ea4372c5f0559f521693f03d1ec5f3091e2ce90fd033339fb881"
  );

  /** The systems a core-shipped profile cites; a distro's own profile may also cite its catalog's system. */
  private static final Set<String> STANDARD_SYSTEMS = Set.of(
    "http://loinc.org",
    "http://snomed.info/sct",
    "https://openconceptlab.org/orgs/CIEL/sources/CIEL"
  );

  @TempDir
  Path catalogDirectory;

  @Test
  void packagesAcceptedEstablishedProfilesThroughTheProductionCatalogPath() throws Exception {
    ProfileCatalogProperties properties = new ProfileCatalogProperties();
    Resource[] resources = new PathMatchingResourcePatternResolver().getResources(properties.getShippedPattern());

    assertThat(resources).isNotEmpty();

    ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    AnalyzerProfileValidator validator = new AnalyzerProfileValidator(objectMapper);
    // A shipped file is authored without fingerprints; the catalog derives them when it loads the file.
    // Tooling that checks a file against its schema before the Bridge loads it accepts it as written.
    assertSoftly(softly -> {
      for (Resource resource : resources) {
        try {
          ObjectNode profile = (ObjectNode) objectMapper.readTree(resource.getInputStream());
          String profileId = profile.path("profileMeta").path("id").asText();
          softly.assertThat(profile.path("catalog").has("recognitionFingerprint")).as(profileId).isFalse();
          softly.assertThat(profile.path("catalog").has("revisionFingerprint")).as(profileId).isFalse();
          softly.assertThat(validator.validationIssues(profile)).as(profileId + " as written").isEmpty();
        } catch (Exception exception) {
          throw new AssertionError("Cannot inspect " + resource.getDescription(), exception);
        }
      }
    });

    AnalyzerProfileCatalog catalog = new AnalyzerProfileCatalog(
      catalogDirectory,
      Arrays.stream(resources).toList(),
      objectMapper,
      Clock.systemUTC()
    );

    assertThat(catalog.latest())
      .extracting(revision -> revision.profile().path("profileMeta").path("id").asText())
      .containsExactly(
        "hain-fluorocycler-xt",
        "hain-fluorocycler-xt-madagascar",
        "bruker-maldi-biotyper",
        "cepheid-genexpert-astm",
        "kh-medical-radione-rp033",
        "mindray-bc5380",
        "sysmex-xn",
        "thermo-quantstudio"
      );
    assertThat(catalog.latest()).allSatisfy(revision -> {
      ObjectNode profile = revision.profile();
      assertThat(profile.path("catalog").path("source").asText()).isEqualTo("SHIPPED");
      assertThat(profile.path("catalog").path("revision").asInt()).isPositive();
      assertThat(profile.path("configDefaults").has("qcRules")).isFalse();
      // A baseline profile cites its source for every test (rule 19).
      assertThat(profile.path("default_test_mappings")).allSatisfy(mapping -> {
        assertThat(mapping.path("source").path("document").asText())
          .as(mapping.path("test_code").asText())
          .isNotBlank();
        assertThat(mapping.path("source").path("section").asText()).as(mapping.path("test_code").asText()).isNotBlank();
      });
      assertThat(profile.path("configDefaults").path("dataFlow").asText()).isEqualTo("RESULTS_ONLY");

      var dataFlowField = StreamSupport.stream(profile.path("connectionFields").spliterator(), false)
        .filter(field -> "dataFlow".equals(field.path("key").asText()))
        .findFirst();
      assertThat(dataFlowField).isPresent();
      var choices = StreamSupport.stream(dataFlowField.orElseThrow().path("choices").spliterator(), false)
        .map(choice -> choice.path("value").asText())
        .toList();
      assertThat(choices).contains("RESULTS_ONLY");
      if (profile.path("capabilities").path("outboundOrders").asBoolean()) {
        assertThat(choices).contains("TWO_WAY");
      } else {
        assertThat(choices).doesNotContain("TWO_WAY");
      }

      switch (profile.path("profileMeta").path("id").asText()) {
        case "hain-fluorocycler-xt" -> assertThat(profile.path("result_value_order"))
          .extracting(JsonNode::asText)
          .containsExactly("result", "interpretation");
        case "cepheid-genexpert-astm" -> {
          JsonNode extraction = profile.path("configDefaults").path("extractionOverrides");
          JsonNode selection = extraction.path("resultRecordSelection");
          // Every record is a result; the profile's result parts say what each one is.
          assertThat(selection.path("mode").asText()).isEqualTo("ALL");
          assertThat(extraction.path("resultParts").isObject()).isTrue();
          // The cartridge's internal controls are warnings raised on FAIL, never parts of a test.
          assertThat(profile.path("default_test_mappings").findValuesAsText("sub_identity"))
            .noneMatch(identity -> identity.matches("(SPC|IQS-H|IQS-L)(&.*)?"));
          assertThat(profile.path("sample_flags").path("raisedValue").asText()).isEqualTo("FAIL");
          assertThat(profile.path("sample_flags").path("codes"))
            .extracting(JsonNode::asText)
            .contains("SPC", "SPC&Ct", "IQS-H", "IQS-L&EndPt");
        }
        case "hain-fluorocycler-xt-madagascar" -> {
          assertThat(profile.path("result_value_order"))
            .extracting(JsonNode::asText)
            .containsExactly("result", "interpretation");
          // The site workbook names the channel, not the test: 1 is the target, 2 the internal control.
          assertThat(profile.path("column_mapping").path("Col").asText()).isEqualTo("testCode");
          assertThat(profile.path("test_code_values").path("1").asText()).isEqualTo("VIH-1");
          assertThat(profile.path("test_code_values").path("2").asText()).isEqualTo("IC");
          // The internal control's validity is a warning about the sample, never a result.
          assertThat(profile.path("default_test_mappings"))
            .extracting(mapping -> mapping.path("test_code").asText())
            .containsExactly("VIH-1");
          assertThat(profile.path("sample_flags").path("raisedValue").asText()).isEqualTo("Invalid");
          assertThat(profile.path("sample_flags").path("names").path("IC").asText()).isEqualTo("Internal control invalid");
        }
        case "kh-medical-radione-rp033" -> {
          assertThat(profile.path("supported_extensions")).extracting(JsonNode::asText).containsExactly(".zip");
          assertThat(profile.path("archive").path("run_record_entry").asText()).isEqualTo("PC");
          assertThat(profile.path("archive").path("sample_id_field").asText()).isEqualTo("sampleno");
          // Each well's internal control is a component of its own test, never a sample flag.
          assertThat(profile.path("test_code_values").path("WellA_CH4").path("test_code").asText()).isEqualTo("Ebola");
          assertThat(profile.path("test_code_values").path("WellB_CH4").path("test_code").asText()).isEqualTo("Marburg");
          assertThat(profile.has("sample_flags")).isFalse();
        }
        case "mindray-bc5380" -> {
          JsonNode extraction = profile.path("configDefaults").path("extractionOverrides");
          // The instrument's settings and histogram segments are not results; every other OBX is.
          assertThat(extraction.path("resultRecordSelection").path("mode").asText()).isEqualTo("EXCLUDE");
          assertThat(extraction.path("resultParts").isObject()).isTrue();
        }
        case "thermo-quantstudio" -> {
          assertThat(profile.path("result_value_order")).extracting(JsonNode::asText).containsExactly("result", "ctValue");
          // The IC row is a warning raised when its CT is Undetermined, never a result.
          assertThat(profile.path("default_test_mappings"))
            .extracting(mapping -> mapping.path("test_code").asText())
            .containsExactly("VIH-1");
          assertThat(profile.path("sample_flags").path("raisedValue").asText()).isEqualTo("Undetermined");
          assertThat(profile.path("sample_flags").path("names").path("IC").asText())
            .isEqualTo("Internal control not detected");
        }
        case "bruker-maldi-biotyper" -> {
          JsonNode extraction = profile.path("configDefaults").path("extractionOverrides");
          assertThat(extraction.path("resultRecordSelection").path("mode").asText()).isEqualTo("ALL");
          // Only the organism identification (ORG) is a test; the score records (PRO) carry no LOINC code.
          assertThat(profile.path("default_test_mappings"))
            .extracting(mapping -> mapping.path("test_code").asText())
            .containsExactly("ORG");
          assertThat(profile.path("capabilities").path("outboundOrders").asBoolean()).isFalse();
        }
        case "sysmex-xn" -> {
          JsonNode extraction = profile.path("configDefaults").path("extractionOverrides");
          assertThat(extraction.path("resultRecordSelection").path("mode").asText()).isEqualTo("ALL");
          assertThat(extraction.path("resultParts").isObject()).isTrue();
          assertThat(profile.path("default_test_mappings"))
            .extracting(mapping -> mapping.path("test_code").asText())
            .contains("WBC", "RBC", "HGB", "HCT", "PLT");
          assertThat(profile.path("default_test_mappings")).allSatisfy(mapping ->
            assertThat(mapping.path("result_type").asText()).isEqualTo("quantitative")
          );
        }
        default -> throw new AssertionError("Unexpected priority profile");
      }
    });

    // Each baseline revision 1 carries the fingerprint the catalog computes for it.
    BASELINE_FINGERPRINTS.forEach((profileId, fingerprint) -> {
      ObjectNode baseline = catalog.require(profileId, 1).profile();
      assertThat(baseline.path("catalog").path("revisionFingerprint").asText()).as(profileId).isEqualTo(fingerprint);
    });
    // The packaged set has one baseline per instrument. Site revisions are stored separately.
    BASELINE_FINGERPRINTS.keySet().forEach(profileId ->
      assertThat(catalog.history(profileId)).as(profileId).hasSize(1)
    );
  }

  @Test
  void aDistributionFolderReplacesTheImageSetAndCanIncludeAnUnchangedCoreProfile() throws Exception {
    ObjectMapper mapper = new ObjectMapper();
    Path folder = Files.createDirectories(catalogDirectory.resolve("distribution"));
    Path source = Path.of("src/main/resources/analyzer-profiles/cepheid-genexpert-astm.json");
    Files.copy(source, folder.resolve(source.getFileName()));
    ObjectNode local = (ObjectNode) mapper.readTree(source.toFile());
    local.withObject("profileMeta").put("id", "example.molecular").put("displayName", "Example Molecular");
    mapper.writeValue(folder.resolve("example.json").toFile(), local);

    ProfileCatalogProperties properties = new ProfileCatalogProperties();
    properties.setDirectory(catalogDirectory.resolve("site").toString());
    properties.setShippedPattern(folder.toUri() + "**/*.json");
    AnalyzerProfileCatalog catalog = new ProfileCatalogConfiguration().analyzerProfileCatalog(
      properties,
      new PathMatchingResourcePatternResolver(),
      mapper,
      Clock.systemUTC()
    );

    assertThat(catalog.issues()).isEmpty();
    assertThat(catalog.latest())
      .extracting(entry -> entry.profile().at("/profileMeta/id").asText())
      .containsExactlyInAnyOrder("cepheid-genexpert-astm", "example.molecular");
    assertThat(catalog.require("cepheid-genexpert-astm", 1).profile().at("/catalog/revisionFingerprint").asText())
      .isEqualTo(BASELINE_FINGERPRINTS.get("cepheid-genexpert-astm"));
  }

  @Test
  void theShippedProfilesCiteOnlyStandardSystems() throws Exception {
    ObjectMapper objectMapper = new ObjectMapper();
    Resource[] resources = new PathMatchingResourcePatternResolver()
      .getResources(new ProfileCatalogProperties().getShippedPattern());
    assertSoftly(softly -> {
      for (Resource resource : resources) {
        try {
          JsonNode tests = objectMapper.readTree(resource.getInputStream()).path("default_test_mappings");
          List<JsonNode> codings = new ArrayList<>();
          tests.findValues("codings").forEach(list -> list.forEach(codings::add));
          tests.findValues("value_codes").forEach(byValue -> byValue.forEach(list -> list.forEach(codings::add)));
          codings.forEach(coding ->
            softly.assertThat(STANDARD_SYSTEMS).as(resource.getFilename()).contains(coding.path("system").asText())
          );
        } catch (IOException exception) {
          throw new AssertionError("Cannot read " + resource.getDescription(), exception);
        }
      }
    });
  }
}
