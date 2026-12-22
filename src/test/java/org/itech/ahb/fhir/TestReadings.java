package org.itech.ahb.fhir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.itech.ahb.fhir.HL7ResultParser.ParsedResults;
import org.itech.ahb.profile.ControlResultRecognition;
import org.itech.ahb.profile.Hl7ResultRecordSelection;
import org.itech.ahb.profile.Hl7SpecimenPosition;
import org.itech.ahb.profile.PackagedProfiles;
import org.itech.ahb.profile.ResultReading;

/** The readings the profile templates and the shipped profiles declare, for tests that read a message. */
public final class TestReadings {

  private static final ObjectMapper JSON = new ObjectMapper();

  private TestReadings() {}

  /** How {@code templates/astm.json} reads a result. */
  public static ResultReading astm() {
    return template("astm");
  }

  /** The ASTM template's reading for an instrument whose value field holds a number alone. */
  public static ResultReading astmWithANumberAsTheWholeValue() {
    ObjectNode profile = (ObjectNode) templateProfile("astm");
    ObjectNode parts = profile.withObject("configDefaults").withObject("extractionOverrides").withObject("resultParts");
    parts.remove("call");
    parts.put("number", "R.4");
    return ResultReading.fromProfile(profile);
  }

  /** How {@code templates/hl7.json} reads a result. */
  public static ResultReading hl7() {
    return template("hl7");
  }

  /** How a shipped profile reads a result. */
  public static ResultReading shipped(String profileId) {
    return ResultReading.fromProfile(PackagedProfiles.load(JSON, profileId));
  }

  /** Gives a profile the record selection and result parts {@code templates/hl7.json} declares. */
  public static void declareHl7Parts(ObjectNode profile) {
    profile
      .withObject("configDefaults")
      .set("extractionOverrides", templateProfile("hl7").path("configDefaults").path("extractionOverrides"));
  }

  /** A reading that declares no record parts, tests, flags or codes, as a bare tabular profile's does. */
  public static ResultReading tabular() {
    return new ResultReading(null, null, '.', Map.of(), Map.of(), null);
  }

  /** An HL7 message read as the HL7 template declares: every OBX a result, its specimen before it. */
  public static ParsedResults parseHl7(String message, ControlResultRecognition recognition) {
    return HL7ResultParser.parseRaw(
      message,
      recognition,
      Hl7SpecimenPosition.PRECEDING,
      Hl7ResultRecordSelection.all(),
      hl7()
    );
  }

  /** HL7 segments read as the HL7 template declares: every OBX a result, its specimen before it. */
  public static ParsedResults parseHl7(List<String> segments, ControlResultRecognition recognition) {
    return parseHl7(segments, recognition, Hl7SpecimenPosition.PRECEDING);
  }

  /** HL7 segments read as the HL7 template declares, with every OBX a result. */
  public static ParsedResults parseHl7(
    List<String> segments,
    ControlResultRecognition recognition,
    Hl7SpecimenPosition specimenPosition
  ) {
    return HL7ResultParser.parse(segments, recognition, specimenPosition, Hl7ResultRecordSelection.all(), hl7());
  }

  private static ResultReading template(String protocol) {
    return ResultReading.fromProfile(templateProfile(protocol));
  }

  private static JsonNode templateProfile(String protocol) {
    try {
      return JSON.readTree(Path.of("templates", protocol + ".json").toFile());
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }
}
