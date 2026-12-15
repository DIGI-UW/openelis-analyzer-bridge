package org.itech.ahb.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import org.itech.ahb.fhir.FileResultParser;
import org.junit.jupiter.api.Test;

class StandaloneWorkbookTest {

  @Test
  void exampleProducesTheDocumentedSetupSample() throws Exception {
    var profile = new ObjectMapper().readTree(
      Path.of("src/main/resources/analyzer-profiles/thermo-quantstudio.json").toFile()
    );
    var columns = new LinkedHashMap<String, String>();
    profile.path("column_mapping").fields().forEachRemaining(e -> columns.put(e.getKey(), e.getValue().asText()));
    try (var input = Files.newInputStream(Path.of("examples/quantstudio-demo.xlsx"))) {
      var parsed = FileResultParser.parse(
        input, columns, null, ControlResultRecognition.fromProfile(profile.path("controlResultRecognition")),
        null, TabularResultValueSelection.fromProfile(profile)
      );
      assertThat(parsed).hasSize(1);
      var sample = parsed.get(0).withFileSampleFlags(SampleFlags.fromProfile(profile));
      assertThat(sample.accessionNumber()).isEqualTo("BRIDGE-DEMO-001");
      assertThat(sample.sampleFlags()).isEmpty();
      assertThat(sample.results()).hasSize(1);
      assertThat(sample.results().get(0).testCode()).isEqualTo("VIH-1");
      assertThat(sample.results().get(0).value()).isEqualTo("1009.64");
      assertThat(sample.results().get(0).units()).isNullOrEmpty();
      assertThat(profile.path("default_test_mappings").elements()).toIterable().anySatisfy(mapping -> {
        assertThat(mapping.path("test_code").asText()).isEqualTo("VIH-1");
        assertThat(mapping.path("unit").asText()).isEqualTo("copies/mL");
      });
    }
  }
}
