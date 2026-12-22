package org.itech.ahb.fhir;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.itech.ahb.fhir.FhirBundleBuilder.AnalyzerResult;
import org.itech.ahb.profile.AstmResultRecordSelection;
import org.itech.ahb.profile.ControlResultRecognition;
import org.junit.jupiter.api.Test;

/** The ASTM template reads the value field of a result record as LIS2-A2 sends it: one value. */
class AstmTemplateValueFieldTest {

  @Test
  void aNumberInTheValueFieldIsTheNumberAndNotAlsoACall() {
    AnalyzerResult result = read("7.5");

    assertThat(result.isNumeric()).isTrue();
    assertThat(result.value()).isEqualTo("7.5");
    assertThat(result.units()).isEqualTo("10*3/uL");
    assertThat(result.parts().number()).isEqualTo("7.5");
    assertThat(result.parts().call()).isNull();
  }

  @Test
  void aWordInTheValueFieldIsTheCall() {
    AnalyzerResult result = read("POSITIVE");

    assertThat(result.isNumeric()).isFalse();
    assertThat(result.value()).isEqualTo("POSITIVE");
    assertThat(result.parts().call()).isEqualTo("POSITIVE");
    assertThat(result.parts().number()).isNull();
  }

  private static AnalyzerResult read(String value) {
    return ASTMResultParser.parse(
      List.of("H|\\^&|||Instrument", "O|1|SAMPLE-1", "R|1|^^^WBC|" + value + "|10*3/uL", "L|1|N"),
      ControlResultRecognition.none(),
      AstmResultRecordSelection.all(),
      TestReadings.astm()
    )
      .results()
      .get(0);
  }
}
