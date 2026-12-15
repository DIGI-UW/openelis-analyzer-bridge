package org.itech.ahb.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.itech.ahb.fhir.ASTMResultParser;
import org.itech.ahb.fhir.FhirBundleBuilder.AnalyzerResult;
import org.itech.ahb.fhir.HL7ResultParser.ParsedResults;
import org.junit.jupiter.api.Test;

/**
 * The shipped GeneXpert baseline profile against every example message Cepheid documents for the
 * assays it declares: each record an instrument sends is a test, component and value the profile
 * declares, and each test, component and value the profile declares is one Cepheid shows.
 */
class GeneXpertBaselineProfileTest {

  private static final Path EXAMPLES = Path.of("src", "test", "resources", "cepheid-examples");
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void theProfileIsValidAndFingerprinted() throws Exception {
    ObjectNode profile = profile();
    assertThat(new AnalyzerProfileValidator(objectMapper).validationIssues(profile)).isEmpty();
    assertThat(profile.path("schemaVersion").asText()).isEqualTo("2.0");
    assertThat(profile.path("catalog").path("revision").asInt()).isEqualTo(1);
    assertThat(profile.path("profileMeta").path("id").asText()).isEqualTo("cepheid-genexpert-astm");
  }

  @Test
  void flusAndRsvCarryTheLivdCodesForThePlusAssayAndTheCartridgesControlsAreSampleFlags() throws Exception {
    ObjectNode profile = profile();
    java.util.Map<String, String> loincByCode = new java.util.HashMap<>();
    profile
      .path("default_test_mappings")
      .forEach(test -> loincByCode.put(test.path("test_code").asText(), test.path("loinc").asText()));
    assertThat(loincByCode)
      .containsEntry("SARSCOV2", "94500-6")
      .containsEntry("FLUA", "85477-8")
      .containsEntry("FLUB", "85478-6")
      .containsEntry("RSV", "85479-4");

    // The cartridge's internal controls are warnings about the sample, raised on FAIL, never parts of a test.
    for (JsonNode test : profile.path("default_test_mappings")) {
      for (JsonNode component : test.path("components")) {
        assertThat(component.path("code").asText())
          .as(test.path("test_code").asText())
          .doesNotStartWith("SPC")
          .doesNotStartWith("IQS-");
      }
    }
    JsonNode flags = profile.path("sample_flags");
    assertThat(flags.path("raisedValue").asText()).isEqualTo("FAIL");
    java.util.List<String> codes = new java.util.ArrayList<>();
    flags.path("codes").forEach(code -> codes.add(code.asText()));
    assertThat(codes).contains("SPC", "SPC&Ct", "SPC&EndPt", "IQS-H", "IQS-H&Ct", "IQS-L", "IQS-L&EndPt");
    assertThat(flags.path("names").path("SPC").asText()).isEqualTo("Sample processing control failed");
  }

  @Test
  void aRunThatFailedUnderTheLabsOwnCodeIsStillAFailedRun() throws Exception {
    ObjectNode values = objectMapper.createObjectNode();
    values.putObject("codeOverrides").put("HIVVL", "HIVU");
    ResultReading reading = ResultReading.fromProfile(profile(), values);
    String message = Files.readString(EXAMPLES.resolve("hivvl-error.astm"), StandardCharsets.UTF_8).replace(
      "^^^HIVVL^",
      "^^^HIVU^"
    );

    ParsedResults parsed = ASTMResultParser.parseRaw(
      message,
      ControlResultRecognition.none(),
      AstmResultRecordSelection.all(),
      reading
    );

    AnalyzerResult main = parsed
      .results()
      .stream()
      .filter(result -> result.parts().subIdentity().isEmpty())
      .findFirst()
      .orElseThrow();
    assertThat(main.testCode()).isEqualTo("HIVU");
    assertThat(main.parts().runFailed()).isTrue();
  }

  @Test
  void everyRecordCepheidShowsIsDeclaredAndEveryDeclaredRowIsShownOnce() throws Exception {
    ObjectNode profile = profile();
    // Cepheid's single-result SARS-CoV-2 plus examples are written with the host test code COVPLUS;
    // a lab that uses it says so, as any connection can.
    ObjectNode values = objectMapper.createObjectNode();
    values.putObject("codeOverrides").put("SARSCOV2_3", "COVPLUS");
    ResultReading reading = ResultReading.fromProfile(profile, values);

    Set<String> declaredRecords = new LinkedHashSet<>();
    Set<String> declaredValues = new LinkedHashSet<>();
    for (JsonNode test : profile.path("default_test_mappings")) {
      String code = test.path("test_code").asText();
      if (!test.has("components") && "text".equals(test.path("result_type").asText())) {
        continue; // MTB and RIF are declared without vendor-documented values or records
      }
      declaredRecords.add(code + "|");
      test.path("values").forEach(value -> declaredValues.add(code + "||" + value.asText()));
      for (JsonNode component : test.path("components")) {
        if (!component.has("sub_identity")) {
          continue;
        }
        String sub = component.path("sub_identity").asText();
        declaredRecords.add(code + "|" + sub);
        component.path("values").forEach(value -> declaredValues.add(code + "|" + sub + "|" + value.asText()));
      }
    }

    Set<String> seenRecords = new LinkedHashSet<>();
    Set<String> seenValues = new LinkedHashSet<>();
    List<String> undeclared = new ArrayList<>();
    for (Path example : examples()) {
      ParsedResults parsed = ASTMResultParser.parseRaw(
        Files.readString(example, StandardCharsets.UTF_8),
        ControlResultRecognition.none(),
        AstmResultRecordSelection.all(),
        reading
      );
      assertThat(parsed).as(example.getFileName().toString()).isNotNull();
      for (AnalyzerResult result : parsed.results()) {
        String code = reading.profileCode(result.testCode());
        String sub = result.parts().subIdentity();
        String record = code + "|" + sub;
        if (!declaredRecords.contains(record)) {
          undeclared.add(example.getFileName() + " " + record);
          continue;
        }
        seenRecords.add(record);
        String call = result.parts().call();
        if (call != null) {
          String value = code + "|" + sub + "|" + call;
          if (declaredValues.contains(value)) {
            seenValues.add(value);
            if (code.equals("SARSCOV2")) {
              // 302-7279 prints its single-result error and invalid examples under the two-assay
              // panel's code (6.3.1.3 and 6.3.1.4), so the same values are shown there only.
              seenValues.add(value.replaceFirst("^SARSCOV2\\|", "SARSCOV2_3|"));
            }
          } else if (!result.parts().runFailed()) {
            undeclared.add(example.getFileName() + " value " + value);
          }
        }
      }
    }

    assertThat(undeclared).as("records and values the profile does not declare").isEmpty();
    Set<String> unseenRecords = new LinkedHashSet<>(declaredRecords);
    unseenRecords.removeAll(seenRecords);
    assertThat(unseenRecords).as("declared records no Cepheid example shows").isEmpty();
    Set<String> unseenValues = new LinkedHashSet<>(declaredValues);
    unseenValues.removeAll(seenValues);
    assertThat(unseenValues).as("declared values no Cepheid example shows").isEmpty();
  }

  @Test
  void revisionTwoKeepsThePanelAndSeparatesTargetsEvenWhenTheirReadingsAgree() throws Exception {
    ObjectNode updated = PackagedProfiles.load(objectMapper, "cepheid-genexpert-astm-v2", "cepheid-genexpert-astm");
    JsonNode assay = java.util.stream.StreamSupport.stream(updated.path("default_test_mappings").spliterator(), false)
      .filter(test -> "SARSCOV2".equals(test.path("test_code").asText()))
      .findFirst()
      .orElseThrow();
    assertThat(assay.path("components").findValuesAsText("sub_identity")).containsExactlyInAnyOrder(
      "SARS-CoV-2",
      "SARS-CoV-2&Ct",
      "SARS-CoV-2&EndPt",
      "E",
      "E&Ct",
      "E&EndPt",
      "N2",
      "N2&Ct",
      "N2&EndPt"
    );
    assertThat(assay.at("/value_codes/PRESUMPTIVE POS/0/code").asText()).isEqualTo("LA31317-3");
    assertThat(assay.at("/value_codes/POSITIVE/0/code").asText()).isEqualTo("LA6576-8");

    ResultReading reading = ResultReading.fromProfile(updated, objectMapper.createObjectNode());
    String message = String.join(
      "\r",
      "H|@^\\|||GeneXpert|||||LIS||P|1394-97",
      "P|1",
      "O|1|DEMO-1||^^^SARSCOV2|R",
      "R|1|^^^SARSCOV2^Xpert Xpress SARS-CoV-2^1^^|NEGATIVE^",
      "R|2|^^^SARSCOV2^^^E^|NEG^",
      "R|3|^^^SARSCOV2^^^E^Ct|^0.0",
      "R|4|^^^SARSCOV2^^^E^EndPt|^2.0",
      "R|5|^^^SARSCOV2^^^N2^|NEG^",
      "R|6|^^^SARSCOV2^^^N2^Ct|^0.0",
      "R|7|^^^SARSCOV2^^^N2^EndPt|^-5.0",
      "R|8|^^^SARSCOV2^^^SPC^|PASS^",
      "L|1|N",
      ""
    );
    ParsedResults parsed = ASTMResultParser.parseRaw(
      message,
      ControlResultRecognition.none(),
      AstmResultRecordSelection.all(),
      reading
    );
    assertThat(parsed.results()).extracting(AnalyzerResult::testCode).containsOnly("SARSCOV2");
    assertThat(parsed.results())
      .extracting(result -> result.parts().subIdentity())
      .containsExactly("", "E", "E&Ct", "E&EndPt", "N2", "N2&Ct", "N2&EndPt");
    assertThat(parsed.results())
      .extracting(result -> result.parts().call() == null ? result.parts().number() : result.parts().call())
      .containsExactly("NEGATIVE", "NEG", "0.0", "2.0", "NEG", "0.0", "-5.0");
  }

  private static List<Path> examples() throws IOException {
    try (Stream<Path> files = Files.list(EXAMPLES)) {
      return files.filter(path -> path.toString().endsWith(".astm")).sorted().toList();
    }
  }

  private ObjectNode profile() throws Exception {
    return PackagedProfiles.load(objectMapper, "cepheid-genexpert-astm");
  }
}
