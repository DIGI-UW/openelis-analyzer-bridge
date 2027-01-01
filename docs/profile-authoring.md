# Writing an analyzer profile

A profile describes an instrument model and nothing about a site: its codes, the values it
declares, its result types, units and components, how it recognises control results, and its
connection defaults. It names no OpenELIS test, answer label, specimen or lab unit. The contract is
`contracts/analyzer/v1/analyzer-profile.schema.json`. Every profile sets `"schemaVersion": "2.0"`
and is held to the rules below; no earlier version is read.
Core currently ships one baseline per profile. A distribution can select its
[own complete set](../README.md#a-distros-profile-set). Keep every revision
needed by its saved connections. See [Ship a profile](#ship-a-profile) for
when to update the baseline or introduce a new revision.

## Start from a template

Copy `templates/astm.json`, `templates/hl7.json` or `templates/file.json`, replace the
placeholders with the instrument's facts, and delete what the instrument does not send. A profile
written from a template validates with no other edits (`ProfileTemplatesTest`).

The Bridge serves the same files at `GET /api/profiles/templates/{protocol}`, for `ASTM`, `HL7`
and `FILE`, so an editor can start a new type from them.

## Cite your sources

Each test names the vendor document and section that defines it in `source`, or takes the
profile's ([State a thing once](#state-a-thing-once)). Sources, in order of
authority: the vendor's own LIS or host-interface document, then an integration spec, then code.
A real capture checks a site's setup; it is never a source. Write what you could not verify in
`docs/profiles/<profile-id>.md` under "Not verified" and leave it out of the profile. One note per
profile lists every code, value and record type with its section, where each result part sits, and
the value translations.

## Tests

| Field                | Rule                                                                                                                                                  |
| -------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------- |
| `test_code`          | the code the vendor suggests; a connection may override it                                                                                            |
| `loinc`              | the standard LOINC code of the test; shorthand for a `http://loinc.org` entry in `codings`                                                            |
| `codings`            | the codes that name the OpenELIS test, as `{system, code, display}`, in any system; at most one LOINC code in all |
| `result_type`        | `quantitative`, `qualitative` or `text`; required                                                                                                     |
| `unit`               | the unit the instrument sends                                                                                                                         |
| `values`             | the raw values of a categorical test, exactly as the instrument sends them                                                                            |
| `value_codes`        | for each value, every coding the vendor gives it, as `{system, code, display}`                                                                        |
| `translations`       | for each value, the vendor's translations, all bound to that value; one text may belong to only one value                                             |
| `default`            | `EXCLUDED`: a new analyzer starts with this test or component off, for a code a lab normally does not receive                                         |
| `value_defaults`     | for each value a new analyzer should start without, `EXCLUDED`; a mapping suggestion, never part of how a result is read                              |
| `run_failure_values` | raw values that say the run produced no result (`ERROR`, `NO RESULT`); never answers, so a lab never maps them; may have translations                 |
| `call_component`     | on a quantitative test with a call, the component that takes the main record's call                                                                   |
| `components`         | the other records the instrument reports for the test                                                                                                 |
| `assay`              | `{name, version}` as the instrument reports them                                                                                                      |
| `source`             | `{document, section}`                                                                                                                                 |

A categorical test has `values`. A quantitative test may have `values` only when it names a `call_component`.

A coding's `system` is a standard system's URI (LOINC `http://loinc.org`, SNOMED CT
`http://snomed.info/sct`, CIEL `https://openconceptlab.org/orgs/CIEL/sources/CIEL`) or the
identifier a distro catalog names its own concepts by. A profile shipped with the Bridge cites
standard systems only; a distro's own profile may also cite its catalog's system. OpenELIS binds a
coding to the test or answer that carries the same `(system, code)`.

A test needs no coding. Test catalogs differ between laboratories, so a profile ships every code
its instrument documents. A test that has a real standard code carries it, and OpenELIS then
suggests the match. A test without one is listed for the laboratory to map when it verifies the
analyzer.

### A quantitative result with a call

HIV viral load is the worked case. The number goes on the test; the call (Detected, Not detected,
Invalid) goes on a call component of the same test. Not detected fills only the call, never `0`.
An off-scale result sent as the call with a `<` or `>` flag arrives as a quantity of the range's
limit with that comparator.

### Components

A component is a record the instrument reports for a test: an analyte call, a Ct, an end point,
an internal control, a log value. `{code, label, result_type, unit, values, value_codes,
translations, run_failure_values, sub_identity}`. The `code` is the stable code a local component
carries; defaults bind a record to the local component whose code equals it. `sub_identity` is the
record the component receives, in the vendor's HL7 sub-ID notation: the analyte and complementary
names (`HIV-1&Ct`, `&LOG`). The component with no `sub_identity` takes the main record's call. A
qualitative component that has a `sub_identity` declares its `values`.

## State a thing once

A file may state three things once instead of on every test. The Bridge writes them out as it
loads the file, before it computes fingerprints, validates or serves the profile, so a file
written this way and the same profile written out in full are the same revision.

**Answers.** `value_codes` and `translations` may sit at the top of the profile, keyed by value. A
test or component that declares a value and gives it no entry of its own takes the profile's:
codes for each value in `values`, translations for each value in `values` or
`run_failure_values`. An entry on the test or component replaces the profile's for that value
only.

```json
"translations": { "INVALID": ["NON VALIDE", "UNGÜLTIG", "ERRO"] },
"default_test_mappings": [
  {
    "test_code": "HIVVL",
    "values": ["DETECTED", "NOT DETECTED", "INVALID"],
    "translations": { "INVALID": ["NON VALIDE", "UNGÜLTIG", "INVALIDO"] }
  }
]
```

The one-text-one-value rule applies within each test and component, after the profile's entries
are written onto it: two values on different tests may share a translated text.

**Citation.** `source` may sit at the top of the profile. A test without a `source` takes it; a
test's `source` may state only `document` or only `section`, and takes the other from the
profile.

**Connection fields.** `contracts/analyzer/v1/standard-connection-fields.json` holds one field for
each common key. An entry in `connectionFields` that is only `{"key": "host"}` takes that field, in
its place in the list; write out any field that differs, such as a narrower set of `choices`.

A value at the top that no test or component declares, a test's partial `source` with no
`source` at the top, or a key with no standard field fails validation. Profiles authored in
OpenELIS are always written out.

## A file's test-code column

A tabular file names each row's test in the column `column_mapping` marks `testCode`, or, when
no column does, every row takes the connection's file-wide test code. When that column carries
something other than a test code, `test_code_values` says what each value means. The Madagascar
FluoroCycler workbook numbers its detection channels:

```json
"column_mapping": { "Sample ID": "sampleId", "Col": "testCode", "Calc. Conc.": "result", "Result": "interpretation" },
"test_code_values": { "1": "VIH-1", "2": "IC" }
```

Every translated code must be a declared test. A value the map does not name is kept as the file
carries it, so OpenELIS holds the row as a code nobody has mapped rather than guessing.

A value may instead name a component's record of a test, as a `test_code` and the `sub_identity`
of a component that test declares. The RADIONE RP033 export names each row by well and channel, and
channel 4 of each well is that well's internal control:

```json
"test_code_values": {
  "WellA_CH1": "Ebola",
  "WellA_CH4": { "test_code": "Ebola", "sub_identity": "IC" }
}
```

## A run exported as a ZIP

Some instruments export each run as one ZIP whose result table has no sample column. `archive`
says where the parts of the export are:

```json
"supported_extensions": [".zip"],
"archive": {
  "results_entry": "data.xlsx",
  "run_record_entry": "PC",
  "sample_id_field": "sampleno",
  "export_name_pattern": "^RadioOne data Export_(?<sampleId>.+)_RP033_(?<runTime>[0-9]{4}(-[0-9]{2}){5}_[0-9]+)_(?<serial>[0-9]{4})$",
  "name_cells": { "serial": "B1", "runTime": "B2" }
}
```

The Bridge reads the `results_entry` workbook with the profile's `column_mapping` and
`sheet_detection`, and every row belongs to the sample number in the `sample_id_field` of the JSON
`run_record_entry`. The export's name is the folder that holds those entries. It must match
`export_name_pattern`, whose `sampleId` group must equal the run record's sample number; each group
named in `name_cells` must end that cell of the result sheet, which ties the sheet to the run and the
instrument the name gives. A ZIP whose parts disagree, that lacks an entry or holds two runs, or whose name the
pattern does not match (another kit) is held in the dead-message queue for review, and nothing from
it is delivered. A row with no result value, such as an unused well, sends nothing.

## Where each part of a result sits

Every ASTM and HL7 profile declares `configDefaults.extractionOverrides.resultParts`, which gives
the field that holds each part. The Bridge refuses a profile of either protocol without it. An ASTM
profile must say where `testCode` sits, an HL7 profile where `testCode` and `value` sit; every other
part is declared when the instrument sends it. ASTM names fields as `R.3.4` (record, field,
component):

```json
"resultParts": {
  "testCode": "R.3.4", "assayName": "R.3.5", "assayVersion": "R.3.6",
  "analyte": "R.3.7", "complement": "R.3.8",
  "call": "R.4.1", "number": "R.4.2", "unit": "R.5", "range": "R.6", "flag": "R.7",
  "status": "R.9", "operator": "R.11", "started": "R.12", "completed": "R.13",
  "instrument": "R.14", "note": "C.4", "patientId": "P.5", "patientName": "P.6",
  "specimenDescriptor": "O.16"
}
```

That is the GeneXpert's layout, with a call and a number in two components of R.4. An instrument
that sends one value in R.4 names it as both: `"call": "R.4", "number": "R.4"`. A value that is a
number is then the number, and any other value is the call. `templates/astm.json` starts that way.

Under `resultRecordSelection` `ALL` every R record is a result, and a record
with neither a call, a number nor an off-scale limit is skipped. A record with only an off-scale
flag and a range (a below-range log line: no value, `<`, `1.60 to 7.00`) is that limit, `<1.60`. A record that names its assay is the main result, so
its analyte field is read as a result name and not as a sub-identity.

The specimen ID is read from O.3 up to its first component. An instrument that sends it elsewhere
needs `specimenId`: the Sysmex XN-L sends the sample number in `O.4.3`. A `specimenId` that names a
whole field is read up to its first component, as O.3 is.

Some assays leave the `testCode` component empty and put the panel's code in component 2 of the
same field (GeneXpert MTB/RIF Ultra, MTB/XDR and HIV-1 Qual XC). When the profile declares
`assayName` and `analyte`, such a record is read as follows:
- A main result that names its result is coded by that name, so each main result keeps an identity
  of its own, apart from the panel's detail lines.
- Any other such record is coded by the panel's code.

Without those two parts, or when component 2 is empty as well, the record has no code. A record
with no code is logged and delivered under its whole test field, which OpenELIS holds unless a
mapping names that text. A test field longer than a code (255 characters) is cut to its first
characters and a digest of the whole field, so two fields that differ only past the cut keep codes
of their own and a replay gives the same code. The Bridge emits one
Observation per record, with the number in `valueQuantity`, an off-scale flag as
`Quantity.comparator`, a call beside a number as an interpretation, the flags as sent, the assay
as `method`, the operator as `performer`, comments as `note`, and a run failure as
`dataAbsentReason` with no value.

HL7 names fields by the paths control recognition reads, `SEG.field[.component[.subcomponent]]`.
Observation parts are OBX paths; `completed` and `operator` may also name the OBR before the
observation, `patientId` and `patientName` the PID, `specimenDescriptor` the OBR or SPM, and
`note` the NTE that follows it:

```json
"resultParts": {
  "testCode": "OBX.3.1", "subIdentity": "OBX.4", "value": "OBX.5", "unit": "OBX.6.1",
  "range": "OBX.7", "flag": "OBX.8", "status": "OBX.11", "completed": "OBX.14",
  "operator": "OBX.16", "instrument": "OBX.18", "note": "NTE.3",
  "patientId": "PID.3.1", "patientName": "PID.5", "specimenDescriptor": "SPM.4"
}
```

OBX-2 decides whether `value` is a number (`NM`, `SN`) or a call, and each repetition of the flag
field (`H~A`) is a flag. An HL7 `resultRecordSelection` is `ALL`, or `EXCLUDE` with a
`targetField` and the `values` that mark an OBX as something other than a result, such as an
instrument's settings, histogram images or discriminators. Everything else is a result, so a code
the profile does not declare still reaches OpenELIS, which holds it for review.

## Warnings about the sample

Some instruments send yes or no warnings about the sample as records of their own: a hematology
analyzer's alarms (Anemia, Platelet Clump?), a PCR run's internal-control validity. `sample_flags`
names them: the codes, the value that means raised, and a name per code where the record carries
none. A record carrying one of these codes is never a result. A raised one goes in the bundle as
an Observation classified `SAMPLE_FLAG`, and OpenELIS shows it with the sample's results and keeps
it as a note on the analysis once accepted; one not raised is dropped. The record's code and value
are read where a result's are, whatever the protocol; the instrument's name for the code, when it
sends one, sits beside the code (OBX-3.2, R.3.5):

```json
"sample_flags": { "raisedValue": "T", "codes": ["12014", "15180-3"] }
```

A file carries no name, so a FILE profile names each flag:

```json
"sample_flags": { "raisedValue": "Invalid", "codes": ["IC"], "names": { "IC": "Internal control invalid" } }
```

A profile without `sample_flags` has no record that is a warning.

## Number format

`configDefaults.numberFormat` is the decimal separator the instrument writes, `.` or `,`. A saved
connection may replace it (`values.numberFormat`), because an instrument runs in the locale its lab
set. The Bridge turns the number into a FHIR decimal and keeps the raw text.

## Per-connection codes

A saved connection may set the code its instrument uses for an assay: `values.codeOverrides` maps
profile test codes to instrument codes. Results arrive under the profile's code, and outbound
orders use the connection's code. Each key must be a test the profile declares, and no two assays
may share a code.

## Ship a profile

A shipped profile is one file per revision. Beside the authored content it carries
`profileMeta.id`, a stable name in `[a-z0-9][a-z0-9._-]+` that is not a `site.` id, and a
`catalog` block:

```json
"catalog": {
  "revision": 1,
  "source": "SHIPPED",
  "status": "ACTIVE",
  "publishedAt": "2026-10-20T00:00:00Z",
  "publishedBy": "distribution"
}
```

Write no fingerprints: the Bridge computes `revisionFingerprint` and `recognitionFingerprint`
from the file's content when it loads it and replaces any the file carries. A file can be edited
under its revision: after a restart its connections keep running on the edited content, and
OpenELIS holds only the results whose reading changed (a code's unit, result type, parts,
values or translations, or how the type reads every result) until a person confirms the change.
A name, hint, coding or new assay holds nothing. Publish the next revision, in a new file with
`revision` one higher, for a change each lab should adopt through OpenELIS's review screen, such
as a renamed or split code; keep the earlier file so connections pinned to it keep restoring.

To take a profile authored in the Bridge UI into a shipped set, copy the `profile` object out
of its revision file in the profile catalog directory
(`<bridge-data>/profile-catalog/<profileId>/<revision>.json`), give it the stable id, replace
its `catalog` block with the one above, and drop the two fingerprint fields. The copy is a new
profile at revision 1; the site's `site.` profile and its connections are untouched.

## Checks

`mvn test` validates every shipped profile against the schema and checks that each baseline test
cites a source. A shipped baseline profile also replays the vendor's example messages
(`GeneXpertBaselineProfileTest`, `MindrayBc5380BaselineProfileTest`,
`RadioneRp033BaselineProfileTest`): every record is a declared test, component and value, and every
declared one is shown by an example.
