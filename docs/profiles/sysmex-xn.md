# sysmex-xn, revision 1: evidence

`src/main/resources/analyzer-profiles/sysmex-xn.json` (contract 2.0), the first baseline revision
of this profile. It replaces the PNG distro's pre-baseline `sysmex-xn` profile, which the Bridge
does not ship, and is not a later revision of it (rule 6). It covers the XN-L series (XN-330, XN-350,
XN-430, XN-450, XN-530, XN-550). The pre-baseline profile also named the XN-1000; the spec does not
cover it, so this profile does not either.

Read "Does not fit the profile model" before a site goes live: as the Bridge reads ASTM today, it
takes the sample number from O.3, and the XN-L sends it in O.4, so no result reaches OpenELIS
until that is fixed.

## Documents

| Short name | Document                                                                                                                                                | Where                                                                      |
| ---------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------- |
| XN-L spec  | Sysmex XN-L Series ASTM Field Mapping & Integration Specification v0.1 (Draft), 2026-03-04                                                              | `openelis-work/designs/analyzer-integration/sysmex-xn-field-mapping-v0.1.md` |
| 1273-MKT   | Sysmex XN-L LIS Interface Implementation Guide, 1273-MKT Rev 3, May 2020, which the spec is built from                                                 | not in `openelis-work`; not read for this profile                          |
| LOINC      | LOINC database, checked through findacode.com and the LOINC check digit on 2026-11-20 (the NLM service was not reachable from the authoring session) | https://www.findacode.com/loinc                                            |

The spec says it was built from 1273-MKT and has not been checked against a real instrument
capture. Confidence is LOW for that reason: the spec is unvalidated, its own tables and examples
disagree in places (see "Discrepancies"), and four of its LOINC codes are wrong.

## Record kinds

What the instrument sends, by kind (OpenELIS analyzer spec, rule 11), and the section that
declares it:

| Kind                            | Records                                                                                                       | Declared in                                     |
| ------------------------------- | ------------------------------------------------------------------------------------------------------------- | ----------------------------------------------- |
| result for an ordered test      | the CBC, differential and reticulocyte parameters (spec 3.1, 3.2, 3.4), one R record each                     | `default_test_mappings`, read by `resultParts`  |
| value on a control material     | a sample whose ID starts `QC-`, and the X-bar M chart files `XbarM1` to `XbarM3` (spec 9, 10.1)                | `controlResultRecognition`                      |
| warning about the sample        | the IP messages, action messages and judgments (spec 7)                                                       | nothing: see "Does not fit the profile model"   |
| not received                    | none can be declared: ASTM record selection is ALL or FIELD_NON_BLANK, with no exclusion list                 |                                                 |
| declared by the instrument only | body fluid parameters, RET-HE, the image records (spec 3.5, 3.4, 8): OpenELIS holds them until a lab maps them | nothing; no defensible LOINC code (see below)   |

## Tests

Every test is quantitative and carries the run failure `----` (spec 2.5: "Dashes = analysis error";
spec 12.1 and section 13 `undetermined_values`). The test code is the Sysmex parameter code the R
record carries in R.3.5. The unit is the one the spec gives; it is an instrument setting (spec 11.1,
"Units ... Match OpenELIS expected units"), so a site whose XN-L sends other units overrides them.

| Profile test | Parameter                                 | Section           | LOINC                                         | Unit    |
| ------------ | ----------------------------------------- | ----------------- | --------------------------------------------- | ------- |
| `WBC`        | White blood cell count                    | 3.1, 3.3          | 6690-2                                        | 10\*3/uL |
| `RBC`        | Red blood cell count                      | 3.1               | 789-8                                         | 10\*6/uL |
| `HGB`        | Hemoglobin                                | 3.1               | 718-7                                         | g/dL    |
| `HCT`        | Hematocrit                                | 3.1               | 4544-3                                        | %       |
| `MCV`        | Mean red blood cell volume                | 3.1               | 787-2                                         | fL      |
| `MCH`        | Mean corpuscular hemoglobin               | 3.1               | 785-6                                         | pg      |
| `MCHC`       | Mean corpuscular hemoglobin concentration | 3.1               | 786-4                                         | g/dL    |
| `PLT`        | Platelet count                            | 3.1               | 777-3                                         | 10\*3/uL |
| `RDW-SD`     | RBC distribution width, SD                | 3.1               | 21000-5 (see `mindray-bc5380.md` on its status) | fL    |
| `RDW-CV`     | RBC distribution width, CV                | 3.1               | 788-0                                         | %       |
| `MPV`        | Mean platelet volume                      | 3.1               | 32623-1                                       | fL      |
| `NEUT%`      | Neutrophil %                              | 3.2, 3.3          | 770-8                                         | %       |
| `LYMPH%`     | Lymphocyte %                              | 3.2               | 736-9                                         | %       |
| `MONO%`      | Monocyte %                                | 3.2               | 5905-5                                        | %       |
| `EO%`        | Eosinophil %                              | 3.2               | 713-8                                         | %       |
| `BASO%`      | Basophil %                                | 3.2               | 706-2                                         | %       |
| `NEUT#`      | Neutrophil #                              | 3.2, 3.3          | 751-8                                         | 10\*3/uL |
| `LYMPH#`     | Lymphocyte #                              | 3.2               | 731-0                                         | 10\*3/uL |
| `MONO#`      | Monocyte #                                | 3.2               | 742-7                                         | 10\*3/uL |
| `EO#`        | Eosinophil #                              | 3.2               | 711-2                                         | 10\*3/uL |
| `BASO#`      | Basophil #                                | 3.2               | 704-7                                         | 10\*3/uL |
| `IG%`        | Immature granulocyte %                    | 3.2, 4            | 71695-1                                       | %       |
| `IG#`        | Immature granulocyte #                    | 3.2, 4            | 53115-2                                       | 10\*3/uL |
| `RET%`       | Reticulocyte %                            | 3.4               | 17849-1 (spec gives 4679-7; see below)        | %       |
| `RET#`       | Reticulocyte #                            | 3.4               | 60474-4                                       | 10\*6/uL |
| `IRF`        | Immature reticulocyte fraction            | 3.4               | 33516-6 (spec gives 42758-0, not a LOINC code) | %      |

### LOINC check

The spec says its LOINC codes were "added from standard hematology mappings", not taken from
Sysmex (spec 16; "LOINC code mapping ... not included in XN-L ASTM transactions"). Each one was
checked for what the XN-L reports: the component, the property (count per volume, or fraction of
leukocytes or erythrocytes), whole blood, quantitative, and the automated-count method where LOINC
has one. The CBC and differential codes are the same ones `mindray-bc5380` ships for the same
parameters, plus IG% and IG#.

- 71695-1 is "Immature granulocytes/Leukocytes in Blood by Automated count"; 53115-2 is
  "Immature granulocytes [#/volume] in Blood by Automated count". Both kept.
- 60474-4 is "Reticulocytes [#/volume] in Blood by Automated count". Kept.
- RET%: the spec gives 4679-7, "Reticulocytes/100 erythrocytes in Blood", which has no method. The
  profile uses 17849-1, the same component "by Automated count", as every other parameter here
  does. 4679-7 is not wrong, only less exact; Casey decides which a lab should bind.
- IRF: the spec's 42758-0 fails the LOINC check digit, so it is not a LOINC code. The profile uses
  33516-6, "Reticulocytes.immature/Reticulocytes.total" (NFr, Bld, Qn, no method), which LOINC
  lists as active and is exactly the fraction the XN-L reports.
- The distro's pre-baseline profile coded `NEUT`, `LYMPH`, `MONO`, `EOS` and `BASO` with absolute
  count codes (751-8, 742-7, 711-2, 704-7) next to a `%` unit, and the lymphocyte with a percent
  code (736-9). The XN-L sends `%` and `#` as separate parameters, so the profile declares both,
  each with its own code.

## Where each part sits

| Part          | Field  | Defined in                                                                                    |
| ------------- | ------ | --------------------------------------------------------------------------------------------- |
| test code     | R.3.5  | spec 2.5: R.3 is `^^^^CODE^DILUTION^^^^EXTENDED`, so the code is component 5                  |
| number        | R.4    | spec 2.5: numeric, or `----` for an analysis error                                            |
| unit          | R.5    | spec 2.5                                                                                      |
| range         | R.6    | spec 2.5: "Not typically sent"                                                                |
| status        | R.9    | spec 2.5 and 6: `F`, `N` or `P` (rerun or reflex pending)                                     |
| operator      | R.11   | spec 2.5                                                                                      |
| started       | R.12   | the spec's R example carries its only timestamp here (see "Discrepancies")                    |
| completed     | R.13   | spec 2.5: `YYYYMMDDHHMMSS`                                                                    |
| sender        | H.5    | spec 2.1: `Model^Config^SerialNo^^^^InstrumentID`; `identifier_pattern` reads the model       |

The extended-order form of WBC, NEUT% and NEUT# (`^^^^WBC^1^^^^W`, spec 3.3) puts the `W` in R.3.10,
so it reads as the same test code with no change. The dilution (R.3.6, `1` or `5`) is not read.

The flag (R.7) is not read; see "Does not fit". The patient (P record) is not read because the
spec's table and its example disagree on the fields.

## Control recognition

| Rule                                         | Defined in                                                                                                     |
| -------------------------------------------- | -------------------------------------------------------------------------------------------------------------- |
| sample ID starting `QC-` is a control        | spec 9 and 10.1: real-time QC uses the barcode label `QC-XXXXXXXXXXXX`                                          |
| sample ID `XbarM1`, `XbarM2`, `XbarM3`       | spec 9: X-bar M chart data (CBC, DIFF, RET); a moving average, not a patient result                           |

Not declared: the QC file numbers `1` to `96` (spec 9). A rule for them would also catch patient
samples numbered 1 to 96, which spec 10.1 allows (`4155`). The sample type `^A` in O.4 (QC material,
spec 2.4) is not used: a control rule matches a whole field, and "contains `^A`" would also match a
sample number that starts with `A`. Both rules read the sample number, so they work only once the
Bridge reads it from O.4 (below).

## Orders and host query

The XN-L asks the LIS for each sample's orders after it reads the barcode (spec 1.3, 2.4) and takes
the test list the LIS returns. That is an order download, but only as a reply to the instrument's
query; the spec documents no download the LIS starts. The Bridge answers every host query with "no
information" (`AstmHostQuery`) and sends orders only when the LIS starts them. So the profile is
results only: `outboundOrders` false, no `TWO_WAY` choice, `ANALYZER_INITIATED`. A site must set a
default order on the XN-L (spec 2.4, O.26 `Y`, "Analyze with default order"), because the XN-L sends
only the parameters it was ordered (spec 4).

## Connection

TCP/IP with the XN-L as client and the Bridge as server (spec 1.1), or RS-232 at 9600 baud, 8 data
bits, 1 stop bit, no parity (spec 1.2). The pre-baseline profile said 19200 baud; the spec says 9600.
The port is site-specific (spec 1.1, "e.g., 9994") and is not a default. Protocol E1394-97 over
ASTM E1381-02, which CLSI LIS01-A replaced, so `lowerLayerVersion` is `LIS01_A`.

## Discrepancies in the spec

- The R record example (spec 2.5) `R|1|^^^^WBC^1|6.16|10*3/uL||N|N||||20160315161511` puts its
  timestamp in R.12 and leaves R.9 empty; the table says R.13 is the completion time and R.9 the
  status. The profile reads both R.12 and R.13 for the time.
- The P record example puts the patient ID in P.5 and the name in P.6; the table says P.4 and P.5.
- The O record table says O.3 is `Rack^Position` and O.4 is `SampleID^SampleType`; the example has
  O.3 empty and O.4 `2^2^4155^B` (rack, position, sample number, type).
- The test tables write units as `10^3/uL`; the R record example sends `10*3/uL`. The profile uses
  the example's form for every count.
- RET-HE is listed with LOINC 70182-1, which is not a hematology code (findacode lists it as a
  PROMIS survey item). The body fluid codes are wrong (next section).

## Not verified, and not in the profile

- RET-HE (reticulocyte hemoglobin equivalent, pg; spec 3.4). The spec's 70182-1 is wrong. A US lab
  catalog binds RET-He to 71694-4, but its name and scale were not confirmed, so it is left out.
  Proposed: 71694-4, once checked against LOINC.
- The body fluid parameters (spec 3.5): `WBC-BF`, `RBC-BF`, `MN#`, `MN%`, `PMN#`, `PMN%`, `TC-BF#`.
  Every code the spec gives is wrong for the parameter: 26464-8 and 26453-1 are blood counts, 26465-5
  is a CSF count, 71690-2 is "Nucleated cells [#/volume] in Body fluid by Automated count" (given for
  MN%), 71689-4 is "Mononuclear cells [#/volume] in Body fluid by Automated count" (given for PMN%),
  and 35050-1 and 35039-4 fail the check digit. Proposed, after a LOINC check: `TC-BF#` 71690-2 and
  `MN#` 71689-4; the others need the "Body fld" codes looked up. The XN-L does not say which fluid
  (CSF, serous, synovial), so a lab may want fluid-specific codes instead.
- The IP messages, judgments and action messages (spec 7): what R.4 carries for the abnormal
  messages ("no numeric data value"), and the Q-flag threshold for the suspect ones.
- The image records `DIST_RBC`, `DIST_PLT`, `SCAT_WDF`, `SCAT_RET`, `SCAT_WDF-CBC`, `SCAT_WDF-E` (spec 8).
- `++++` (display limit exceeded, spec 5): the spec gives its R.7 flag but not what R.4 carries.
- Whether a pre-diluted result (dilution `5`) is already corrected for the dilution.
- The barcode error samples `ERR000000000005` (spec 10.1): they arrive as patient samples whose
  number OpenELIS will not match, which holds them as unmatched; that is the intended behavior.
- Any real XN-L capture. The spec has none, and the Bridge has no replay test for this profile.

## Does not fit the profile model

1. **Sample number in O.4.** The Bridge reads the sample number from O.3, component 1
   (`ASTMResultParser.extractAccessionNumber`), and drops R records with no sample number. The XN-L
   sends O.3 empty and the sample number in O.4 (component 3 in the spec's example). `resultParts`
   has no part for the specimen ID. Needed: an ASTM `specimenId` result part (for example `O.4.3`)
   that the parser and control recognition read. Until then this profile delivers nothing.
2. **IP messages as sample flags.** `sample_flags` raises a flag when the record's value equals one
   `raisedValue`. The XN-L's abnormal IP messages are raised by being sent, with no data value, and
   a record with no call and no number is skipped; the suspect ones carry a Q-flag number that is
   raised only above a threshold set on the instrument (spec 7.2). Neither form fits, so
   `sample_flags` is not declared. Undeclared, the abnormal messages are skipped and the suspect
   ones reach OpenELIS as unmapped numeric results held for review. Needed: a `sample_flags` mode
   raised by the record's presence (or by R.7 `A`), and one raised above a threshold.
3. **The `>` flag.** The Bridge reads `<` and `>` in the flag field as an off-scale comparator on the
   number (Cepheid's meaning). The XN-L sends `>` for "out of assured linearity" beside a measured
   value (spec 5). Read that way, a WBC of 6.16 flagged `>` would reach OpenELIS as "> 6.16". The
   profile therefore does not read R.7, and the `L`, `H`, `LL`, `HH`, `A` and `W` flags are lost
   too. Needed: a profile setting that says which flag values are comparators (or none), so the
   flags can be read as interpretations.
4. **Text in the number field.** With result parts, ASTM puts R.4 in `valueQuantity` without first
   checking it is a decimal (HL7 checks OBX-2). An image record's file path, or any undeclared code
   sending `----`, would fail when the bundle is built. Needed: the HL7 rule for ASTM, so a
   non-decimal value is sent as text.
5. **Records that are not results.** ASTM has no EXCLUDE record selection like HL7's, so the image
   records cannot be dropped by code. Needed: an ASTM `EXCLUDE` on R.3.5.
6. **Result status `N`.** The XN-L sends `N` for a normal final result (spec 6). The Bridge maps
   ASTM `F` and `P` to FHIR final and preliminary and anything else to unknown, keeping the raw code
   in an extension. `N` results arrive as status unknown.
