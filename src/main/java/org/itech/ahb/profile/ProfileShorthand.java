package org.itech.ahb.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a profile file may state once: an answer's codes and translations, the vendor citation, and a
 * connection field the contract holds a standard for. Expanding a file gives the profile it stands
 * for written out, which is the profile the Bridge fingerprints, validates and serves.
 */
final class ProfileShorthand {

  static final String STANDARD_FIELDS_RESOURCE = "contracts/analyzer/v1/standard-connection-fields.json";

  private static final String VALUE_CODES = "value_codes";
  private static final String TRANSLATIONS = "translations";
  private static final String SOURCE = "source";

  private final Map<String, JsonNode> standardFields;

  ProfileShorthand(ObjectMapper objectMapper) {
    try (InputStream input = ProfileShorthand.class.getClassLoader().getResourceAsStream(STANDARD_FIELDS_RESOURCE)) {
      if (input == null) {
        throw new ProfileCatalogException("Standard connection fields are not available: " + STANDARD_FIELDS_RESOURCE);
      }
      Map<String, JsonNode> fields = new LinkedHashMap<>();
      objectMapper.readTree(input).forEach(field -> fields.put(field.path("key").asText(), field));
      standardFields = Map.copyOf(fields);
    } catch (IOException exception) {
      throw new ProfileCatalogException("Cannot load standard connection fields", exception);
    }
  }

  /** What the file states that expanding it cannot place. */
  List<String> issues(JsonNode profile) {
    List<String> issues = new ArrayList<>();
    Set<String> declared = new HashSet<>();
    Set<String> translatable = new HashSet<>();
    for (JsonNode owner : owners(profile)) {
      owner.path("values").forEach(value -> declared.add(value.asText()));
      translatable.addAll(textsOf(owner.path("values")));
      translatable.addAll(textsOf(owner.path("run_failure_values")));
    }
    profile
      .path(VALUE_CODES)
      .fieldNames()
      .forEachRemaining(value -> {
        if (!declared.contains(value)) {
          issues.add("$.value_codes names a value no test or part declares: " + value);
        }
      });
    profile
      .path(TRANSLATIONS)
      .fieldNames()
      .forEachRemaining(value -> {
        if (!translatable.contains(value)) {
          issues.add("$.translations names a value no test or part declares: " + value);
        }
      });
    JsonNode tests = profile.path("default_test_mappings");
    for (int index = 0; index < tests.size(); index++) {
      JsonNode source = tests.get(index).path(SOURCE);
      for (String field : List.of("document", "section")) {
        if (source.isObject() && !source.has(field) && !profile.has(SOURCE)) {
          issues.add(
            "$.default_test_mappings[" + index + "].source has no " + field + " and the profile states no source"
          );
        }
      }
    }
    JsonNode fields = profile.path("connectionFields");
    for (int index = 0; index < fields.size(); index++) {
      String key = fields.get(index).path("key").asText();
      if (namesOnlyKey(fields.get(index)) && !standardFields.containsKey(key)) {
        issues.add("$.connectionFields[" + index + "] names a key with no standard field: " + key);
      }
    }
    return issues;
  }

  /** Writes the profile out in full, in place. True when the file used a form. */
  boolean expand(ObjectNode profile) {
    boolean changed = false;
    JsonNode valueCodes = profile.remove(VALUE_CODES);
    JsonNode translations = profile.remove(TRANSLATIONS);
    JsonNode source = profile.remove(SOURCE);
    changed |= valueCodes != null || translations != null || source != null;
    for (JsonNode node : owners(profile)) {
      if (!(node instanceof ObjectNode owner)) {
        continue;
      }
      fill(owner, VALUE_CODES, valueCodes, textsOf(owner.path("values")));
      List<String> translatable = new ArrayList<>(textsOf(owner.path("values")));
      translatable.addAll(textsOf(owner.path("run_failure_values")));
      fill(owner, TRANSLATIONS, translations, translatable);
    }
    if (source instanceof ObjectNode citation) {
      for (JsonNode node : profile.path("default_test_mappings")) {
        if (node instanceof ObjectNode test) {
          cite(test, citation);
        }
      }
    }
    if (profile.path("connectionFields") instanceof ArrayNode fields) {
      for (int index = 0; index < fields.size(); index++) {
        JsonNode standard = standardFields.get(fields.get(index).path("key").asText());
        if (namesOnlyKey(fields.get(index)) && standard != null) {
          fields.set(index, standard.deepCopy());
          changed = true;
        }
      }
    }
    return changed;
  }

  /** Each value the owner lists and gives no entry of its own takes the profile's entry. */
  private static void fill(ObjectNode owner, String field, JsonNode shared, List<String> values) {
    if (shared == null) {
      return;
    }
    for (String value : values) {
      JsonNode entry = shared.get(value);
      if (entry != null && !owner.path(field).has(value)) {
        owner.withObject(field).set(value, entry.deepCopy());
      }
    }
  }

  private static void cite(ObjectNode test, ObjectNode citation) {
    if (!test.has(SOURCE)) {
      test.set(SOURCE, citation.deepCopy());
      return;
    }
    if (test.get(SOURCE) instanceof ObjectNode own) {
      citation
        .fields()
        .forEachRemaining(field -> {
          if (!own.has(field.getKey())) {
            own.set(field.getKey(), field.getValue().deepCopy());
          }
        });
    }
  }

  private static boolean namesOnlyKey(JsonNode field) {
    return field.isObject() && field.size() == 1 && field.has("key");
  }

  /** Every test and every part of a test: the owners of declared values. */
  private static List<JsonNode> owners(JsonNode profile) {
    List<JsonNode> owners = new ArrayList<>();
    for (JsonNode test : profile.path("default_test_mappings")) {
      owners.add(test);
      test.path("components").forEach(owners::add);
    }
    return owners;
  }

  private static List<String> textsOf(JsonNode values) {
    List<String> texts = new ArrayList<>();
    values.forEach(value -> texts.add(value.asText()));
    return texts;
  }
}
