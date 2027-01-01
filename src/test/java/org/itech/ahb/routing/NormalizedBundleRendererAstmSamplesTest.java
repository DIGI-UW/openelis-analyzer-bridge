package org.itech.ahb.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.itech.ahb.connection.AnalyzerRuntimeRegistry;
import org.itech.ahb.connection.AnalyzerRuntimeRegistry.AnalyzerEntry;
import org.itech.ahb.fhir.TestReadings;
import org.itech.ahb.model.Protocol;
import org.itech.ahb.model.Transport;
import org.itech.ahb.normalizer.MessageEnvelope;
import org.itech.ahb.outbox.DeliveryIdentity;
import org.itech.ahb.outbox.RenderedDelivery;
import org.itech.ahb.profile.AstmResultRecordSelection;
import org.itech.ahb.profile.ControlResultRecognition;
import org.itech.ahb.profile.PackagedProfiles;
import org.itech.ahb.profile.ResultReading;
import org.junit.jupiter.api.Test;

/**
 * An ASTM message that carries several samples delivers each under its own specimen ID, and a
 * profile can say where an instrument sends that ID (OGC-1685).
 */
class NormalizedBundleRendererAstmSamplesTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void theMaldiBiotypersSevenSampleMessageDeliversEachSampleUnderItsOwnAccession() throws Exception {
    List<RenderedDelivery> deliveries = deliveries(render(bruker(), null));

    assertThat(deliveries).extracting(RenderedDelivery::accession).containsExactly("1", "5", "6", "7", "8", "9", "BTS");
    assertThat(deliveries).extracting(RenderedDelivery::deliveryId).doesNotHaveDuplicates();
  }

  @Test
  void aMessageWithOneSampleIsDeliveredAsBefore() throws Exception {
    String message =
      "H|\\^&\rP|1|PATIENT-1\rO|1|12345\rR|1|^^^WBC|7.5|10*3/uL\rR|2|^^^RBC|4.5|10*6/uL\rL|1|N\r";

    List<RenderedDelivery> deliveries = deliveries(render(message, null));

    assertThat(deliveries).hasSize(1);
    assertThat(deliveries.get(0).accession()).isEqualTo("12345");
    assertThat(deliveries.get(0).deliveryId()).isEqualTo(
      DeliveryIdentity.forAccession(Protocol.ASTM, "bridge-connection-astm", DeliveryIdentity.contentHash(message), "12345")
    );
  }

  @Test
  void consecutiveOrderRecordsOfOneSpecimenStayOneSample() throws Exception {
    String message =
      "H|\\^&\rP|1|PATIENT-1\rO|1|12345\rR|1|^^^WBC|7.5|10*3/uL\rO|2|12345\rR|1|^^^RBC|4.5|10*6/uL\rL|1|N\r";

    List<RenderedDelivery> deliveries = deliveries(render(message, null));

    assertThat(deliveries).extracting(RenderedDelivery::accession).containsExactly("12345");
  }

  @Test
  void aCommentOnTheNextPatientIsNotFiledOnThePreviousSamplesResult() throws Exception {
    String message =
      "H|\\^&\r" +
      "P|1\rO|1|SAMPLE-A\rR|1|^^^WBC|7.5|10*3/uL\rC|1|I|NOTE-FOR-A|G\r" +
      "P|2\rC|1|I|NOTE-FOR-PATIENT-B|G\rO|1|SAMPLE-B\rR|1|^^^WBC|6.1|10*3/uL\r" +
      "L|1|N\r";

    List<RenderedDelivery> deliveries = deliveries(render(message, null));

    assertThat(deliveries).extracting(RenderedDelivery::accession).containsExactly("SAMPLE-A", "SAMPLE-B");
    assertThat(deliveries.get(0).fhirJson()).contains("NOTE-FOR-A").doesNotContain("NOTE-FOR-PATIENT-B");
  }

  @Test
  void aCommentAfterAnOrderRecordIsNotFiledOnTheResultBeforeIt() throws Exception {
    String message =
      "H|\\^&\rP|1|PATIENT-1\rO|1|12345\rR|1|^^^WBC|7.5|10*3/uL\rC|1|I|NOTE-FOR-WBC|G\r" +
      "O|2|12345\rC|1|I|NOTE-FOR-THE-ORDER|G\rR|1|^^^RBC|4.5|10*6/uL\rL|1|N\r";

    List<RenderedDelivery> deliveries = deliveries(render(message, null));

    assertThat(deliveries).hasSize(1);
    assertThat(deliveries.get(0).fhirJson()).contains("NOTE-FOR-WBC").doesNotContain("NOTE-FOR-THE-ORDER");
  }

  @Test
  void aProfileReadsTheSpecimenIdWhereItsInstrumentSendsIt() throws Exception {
    ObjectNode profile = PackagedProfiles.load(objectMapper, "cepheid-genexpert-astm");
    ((ObjectNode) profile.path("configDefaults").path("extractionOverrides").path("resultParts")).put(
      "specimenId",
      "O.4.3"
    );
    String message =
      "H|\\^&|||XN-350^00-22^11001^^^^12345678||||||||E1394-97\r" +
      "P|1\r" +
      "O|1||2^2^4155^B|^^^^WBC\\^^^^RBC|||||||N||||||||||||||F\r" +
      "R|1|^^^HIVVL^Xpert HIV-1 Viral Load XC^3^^|^1009.64|copies/mL|40.00 to 10000000.00|N||F||<None>|20221115071014|20221115084008|GX\r" +
      "L|1|N\r";

    List<RenderedDelivery> deliveries = deliveries(render(message, profile));

    assertThat(deliveries).extracting(RenderedDelivery::accession).containsExactly("4155");
  }

  private static List<RenderedDelivery> deliveries(NormalizedBundleRenderer.Outcome outcome) {
    assertThat(outcome).isInstanceOf(NormalizedBundleRenderer.Outcome.Rendered.class);
    return ((NormalizedBundleRenderer.Outcome.Rendered) outcome).deliveries();
  }

  private static String bruker() throws Exception {
    return Files.readString(
      Path.of("src", "test", "resources", "bruker-examples", "maldi-biotyper-3.1.1.3.astm"),
      StandardCharsets.UTF_8
    );
  }

  private NormalizedBundleRenderer.Outcome render(String message, ObjectNode profile) {
    AnalyzerRuntimeRegistry registry = new AnalyzerRuntimeRegistry();
    AnalyzerEntry entry = new AnalyzerEntry();
    entry.setId("analyzer-1");
    entry.setBridgeConnectionId("bridge-connection-astm");
    entry.setProfileId(profile == null ? "site.astm" : profile.path("profileMeta").path("id").asText());
    entry.setProfileRevision(1);
    entry.setExpectedProtocol("ASTM");
    entry.setInboundTransport("TCP");
    entry.setControlResultRecognition(ControlResultRecognition.none());
    entry.setAstmResultRecordSelection(AstmResultRecordSelection.all());
    entry.setRecognitionFingerprint("sha256:" + "0".repeat(64));
    entry.setResultReading(profile == null ? TestReadings.astm() : ResultReading.fromProfile(profile));
    registry.register("10.0.0.9", entry);
    return new NormalizedBundleRenderer(registry).render(
      MessageEnvelope.builder()
        .protocol(Protocol.ASTM)
        .transport(Transport.TCP)
        .sourceId("10.0.0.9")
        .resolvedAnalyzerId("analyzer-1")
        .rawMessage(message)
        .build(),
      "http://localhost/analyzer"
    );
  }
}
