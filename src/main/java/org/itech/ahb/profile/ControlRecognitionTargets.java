package org.itech.ahb.profile;

import java.util.regex.Pattern;

/**
 * The fields a control rule can name: what each protocol's parser hands the evaluator beside the
 * specimen ID. A file row gives its control task column, an ASTM message the whole fields of the
 * order record, and an HL7 message every field, component and subcomponent of its segments.
 */
final class ControlRecognitionTargets {

  static final String FILE_CONTROL_TASK = "QC_TASK";

  private static final Pattern ASTM_ORDER_FIELD = Pattern.compile("^O\\.[1-9][0-9]*$");
  private static final Pattern HL7_PATH = Pattern.compile("^[A-Z0-9]{3}\\.[1-9][0-9]*(?:\\.[1-9][0-9]*){0,2}$");

  private ControlRecognitionTargets() {}

  static boolean compared(String protocol, String targetField) {
    if (protocol == null || targetField == null) {
      return false;
    }
    return switch (protocol) {
      case "FILE" -> FILE_CONTROL_TASK.equals(targetField);
      case "ASTM" -> ASTM_ORDER_FIELD.matcher(targetField).matches();
      case "HL7" -> HL7_PATH.matcher(targetField).matches();
      default -> false;
    };
  }

  /** What a rule of the protocol reads, for the author whose rule names something else. */
  static String reads(String protocol) {
    return switch (protocol == null ? "" : protocol) {
      case "FILE" -> "a rule on a file reads the control task column (QC_TASK) only";
      case "ASTM" -> "a rule on an ASTM message reads a whole field of the order record, such as O.12";
      case "HL7" -> "a rule on an HL7 message reads a field, component or subcomponent of a segment," +
      " such as MSH.11 or OBX.3.1";
      default -> "this protocol has no fields a rule can read";
    };
  }
}
