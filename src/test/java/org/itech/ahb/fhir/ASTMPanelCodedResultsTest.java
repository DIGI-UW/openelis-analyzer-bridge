package org.itech.ahb.fhir;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.itech.ahb.fhir.FhirBundleBuilder.AnalyzerResult;
import org.itech.ahb.fhir.HL7ResultParser.ParsedResults;
import org.itech.ahb.profile.AstmResultRecordSelection;
import org.itech.ahb.profile.ControlResultRecognition;
import org.itech.ahb.profile.PackagedProfiles;
import org.itech.ahb.profile.ResultReading;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * Xpert MTB/RIF Ultra, Xpert MTB/XDR and Xpert HIV-1 Qual XC send each main result with R.3.4 empty,
 * the panel's code in R.3.2 and the result's name in R.3.7, beside detail lines coded in R.3.4
 * (OGC-1791, field messages from the CPHL GeneXpert). Read with the shipped GeneXpert profile, every
 * main result arrives coded by its name, apart from the detail lines, which are read as before.
 */
class ASTMPanelCodedResultsTest {

  private static ResultReading reading;

  @BeforeAll
  static void readTheShippedProfile() {
    reading = ResultReading.fromProfile(PackagedProfiles.load(new ObjectMapper(), "cepheid-genexpert-astm"));
  }

  @Test
  void anMtbRifUltraRunDeliversEachMainCallUnderItsOwnName() {
    ParsedResults parsed = parse(
      order("TB-1791-1") +
      "R|1|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|2|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB Trace^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|3|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^RIF Resistance^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|4|^^^MTB-RIF_ULTRA^^^IS1081-IS6110^|POS^|||\r" +
      "R|5|^^^MTB-RIF_ULTRA^^^IS1081-IS6110^Ct|^27.1|||\r" +
      "R|6|^^^MTB-RIF_ULTRA^^^rpoB4 melt^PkHgt|^58.6|||\r" +
      "L|1|N\r"
    );

    assertThat(identities(parsed)).containsExactly(
      "MTB|",
      "MTB Trace|",
      "RIF Resistance|",
      "MTB-RIF_ULTRA|IS1081-IS6110",
      "MTB-RIF_ULTRA|IS1081-IS6110&Ct",
      "MTB-RIF_ULTRA|rpoB4 melt&PkHgt"
    );
    RecordParts mtb = parsed.results().get(0).parts();
    assertThat(mtb.call()).isEqualTo("DETECTED LOW");
    assertThat(mtb.assayName()).isEqualTo("Xpert MTB-RIF Ultra");
    assertThat(mtb.assayVersion()).isEqualTo("4");
    assertThat(mtb.instrument()).isEqualTo("GX-CPHL");
    assertThat(parsed.results().get(1).parts().call()).isEqualTo("NOT DETECTED");
    assertThat(parsed.results().get(2).parts().call()).isEqualTo("NOT DETECTED");
    assertThat(parsed.results().get(5).parts().number()).isEqualTo("58.6");
  }

  @Test
  void anMtbXdrRunDeliversEachResistanceCallUnderItsOwnName() {
    ParsedResults parsed = parse(
      order("TB-1791-2") +
      "R|1|^MTB-XDR^^^Xpert MTB-XDR^1^INH Resistance^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|2|^MTB-XDR^^^Xpert MTB-XDR^1^FLQ Resistance^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|3|^MTB-XDR^^^Xpert MTB-XDR^1^CAP Resistance^|DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|4|^^^MTB-XDR^^^katG^|POS^|||\r" +
      "R|5|^^^MTB-XDR^^^inhA^Tm|^62.4|||\r" +
      "L|1|N\r"
    );

    assertThat(identities(parsed)).containsExactly(
      "INH Resistance|",
      "FLQ Resistance|",
      "CAP Resistance|",
      "MTB-XDR|katG",
      "MTB-XDR|inhA&Tm"
    );
    assertThat(parsed.results().get(2).parts().call()).isEqualTo("DETECTED");
  }

  @Test
  void anHivQualRunDeliversItsCallApartFromTheDetailLineOfTheSameName() {
    for (String assay : List.of("Xpert HIV-1 Qual XC", "Xpert HIV-1 Qual XC DBS")) {
      ParsedResults parsed = parse(
        order("HIVQ-1791") +
        "R|1|^HIV-1_QUAL^^^" + assay + "^1^HIV-1^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
        "R|2|^^^HIV-1_QUAL^^^HIV-1^|NEG^|||\r" +
        "R|3|^^^HIV-1_QUAL^^^HIV-1^Ct|^0.0|||\r" +
        "L|1|N\r"
      );

      assertThat(identities(parsed)).as(assay).containsExactly("HIV-1|", "HIV-1_QUAL|HIV-1", "HIV-1_QUAL|HIV-1&Ct");
      assertThat(parsed.results().get(0).parts().call()).isEqualTo("NOT DETECTED");
      assertThat(parsed.results().get(0).parts().assayName()).isEqualTo(assay);
      assertThat(parsed.results().get(1).parts().call()).isEqualTo("NEG");
    }
  }

  @Test
  void aMainResultWithNoResultNameIsCodedByItsPanel() {
    ParsedResults parsed = parse(
      order("HIVQ-1791-2") +
      "R|1|^HIV-1_QUAL^^^Xpert HIV-1 Qual XC^1^^|INVALID^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|2|^HIV-1_QUAL^^^^^HIV-1^Ct|^0.0|||\r" +
      "L|1|N\r"
    );

    assertThat(identities(parsed)).containsExactly("HIV-1_QUAL|", "HIV-1_QUAL|HIV-1&Ct");
  }

  @Test
  void aRecordCodedInItsUsualPlaceKeepsTheIdentityItAlwaysHad() {
    ParsedResults parsed = parse(
      order("HIV-1 1E3cp") +
      "R|1|^^^HIVVL^Xpert HIV-1 Viral Load XC^3^^|^1009.64|copies/mL|40.00 to 10000000.00|N||F||<None>|20221115071014|20221115084008|GX\r" +
      "R|2|^COVFLURSVPLUS^^SARSCOV2^Xpress SARS-CoV-2_Flu_RSV plus^1^SARS-CoV-2^|NEGATIVE^|||||F||<None>|20221115071014|20221115084008|GX\r" +
      "R|3|^COVFLURSVPLUS^^SARSCOV2^^^SARS-CoV-2^|NEG^|||\r" +
      "L|1|N\r"
    );

    assertThat(identities(parsed)).containsExactly("HIVVL|", "SARSCOV2|", "SARSCOV2|SARS-CoV-2");
  }

  @Test
  void aRecordWithNoReadableTestCodeStillArrivesSoTheLabSeesIt() {
    ParsedResults parsed = parse(
      order("TB-1791-3") +
      "R|1|^^^^Xpert MTB-RIF Ultra^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "L|1|N\r"
    );

    assertThat(parsed.results()).hasSize(1);
    AnalyzerResult unread = parsed.results().get(0);
    assertThat(unread.testCode()).isEqualTo("^^^^Xpert MTB-RIF Ultra^4^MTB^");
    assertThat(unread.parts().call()).isEqualTo("DETECTED LOW");
  }

  @Test
  void aRecordDeliveredUnderItsWholeTestFieldKeepsToTheLengthOfACode() {
    String longName = "X".repeat(300);
    ParsedResults parsed = parse(
      order("TB-1791-4") +
      "R|1|^^^^" + longName + "^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "L|1|N\r"
    );

    assertThat(parsed.results().get(0).testCode()).hasSize(255).startsWith("^^^^XXX");
  }

  @Test
  void twoTestFieldsThatDifferOnlyPastTheLengthOfACodeArriveUnderCodesOfTheirOwn() {
    String longName = "X".repeat(300);
    String message =
      order("TB-1791-6") +
      "R|1|^^^^" + longName + "A^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|2|^^^^" + longName + "B^4^MTB^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "L|1|N\r";

    List<String> codes = parse(message).results().stream().map(AnalyzerResult::testCode).toList();
    List<String> replayed = parse(message).results().stream().map(AnalyzerResult::testCode).toList();

    assertThat(codes).hasSize(2).doesNotHaveDuplicates().allSatisfy(code -> assertThat(code).hasSize(255));
    assertThat(codes).allSatisfy(code -> assertThat(code).startsWith("^^^^XXX"));
    assertThat(replayed).isEqualTo(codes);
  }

  @Test
  void aTestFieldOfWideCharactersIsCutWithoutSplittingOne() {
    String wide = "𝒳".repeat(300);
    ParsedResults parsed = parse(
      order("TB-1791-7") +
      "R|1|^^^^" + wide + "^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "L|1|N\r"
    );

    String code = parsed.results().get(0).testCode();
    assertThat(code.codePointCount(0, code.length())).isEqualTo(255);
    assertThat(code.codePoints().filter(point -> point >= 0xD800 && point <= 0xDFFF)).isEmpty();
  }

  @Test
  void aProfileThatDoesNotLocateTheAssayOrTheNameStillKeepsMainResultsApart() {
    ObjectNode profile = PackagedProfiles.load(new ObjectMapper(), "cepheid-genexpert-astm");
    ObjectNode resultParts = (ObjectNode) profile.path("configDefaults").path("extractionOverrides").path("resultParts");
    resultParts.remove("assayName");
    resultParts.remove("analyte");
    ParsedResults parsed = ASTMResultParser.parseRaw(
      order("TB-1791-5") +
      "R|1|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|2|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB Trace^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "R|3|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^RIF Resistance^|NOT DETECTED^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
      "L|1|N\r",
      ControlResultRecognition.none(),
      AstmResultRecordSelection.all(),
      ResultReading.fromProfile(profile)
    );

    assertThat(parsed.results()).extracting(AnalyzerResult::testCode).containsExactly(
      "^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB^",
      "^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB Trace^",
      "^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^RIF Resistance^"
    );
  }

  @Test
  void aValueBeforeAnyOrderRecordIsLoggedRatherThanLostSilently() {
    Logger logger = (Logger) LoggerFactory.getLogger(ASTMResultParser.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      ParsedResults parsed = ASTMResultParser.parseRaw(
        "H|@^\\|URM-1791||GeneXpert PC^GeneXpert^6.5|||||GX||P|1394-97|20261209114500\r" +
        "R|1|^MTB-RIF_ULTRA^^^Xpert MTB-RIF Ultra^4^MTB^|DETECTED LOW^|||||F||<None>|20261209101500|20261209114000|GX-CPHL\r" +
        "L|1|N\r",
        ControlResultRecognition.none(),
        AstmResultRecordSelection.all(),
        reading
      );

      assertThat(parsed).isNull();
      assertThat(appender.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .anyMatch(message -> message.contains("no order record with a specimen ID"));
    } finally {
      logger.detachAppender(appender);
    }
  }

  private static String order(String specimen) {
    return (
      "H|@^\\|URM-1791||GeneXpert PC^GeneXpert^6.5|||||GX||P|1394-97|20261209114500\r" +
      "P|1||||^^^^|||||||||||||||||||||\r" +
      "O|1|" + specimen + "||^^^MTB-RIF_ULTRA|R|20261209101500|||||||||ORH||||||||||F\r"
    );
  }

  private static ParsedResults parse(String message) {
    ParsedResults parsed = ASTMResultParser.parseRaw(
      message,
      ControlResultRecognition.none(),
      AstmResultRecordSelection.all(),
      reading
    );
    assertThat(parsed).isNotNull();
    return parsed;
  }

  private static List<String> identities(ParsedResults parsed) {
    return parsed.results().stream().map(result -> result.testCode() + "|" + result.parts().subIdentity()).toList();
  }
}
