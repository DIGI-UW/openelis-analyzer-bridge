# mindray-bs-series, revision 1: evidence

Every record, field and rule the profile declares, with the section of the vendor document that
defines it. Revision 1 is `src/main/resources/analyzer-profiles/mindray-bs-series.json` (contract
2.0). It is the first baseline revision of this profile. It replaces the PNG distro's pre-2.0
profiles `mindray-bs200.json`, `mindray-bs300.json` and `mindray-bs360e.json`, and is not a later
revision of any of them (rule 6). Nothing was taken from those files.

The profile declares no tests. Mindray fixes no test codes: each site numbers its tests on the
analyzer. Every result reaches OpenELIS under the number the site set, and OpenELIS holds it until
the lab maps it (see "Tests").

## Documents

| Short name | Document | Where |
| ---------- | -------- | ----- |
| Mindray HIM | Mindray BS-120/BS-130/BS-180/BS-190/BS-200/BS-220/BS-200E/BS-220E/BS-330/BS-350/BS-330E/BS-350E Chemistry Analyzer Host Interface Manual, P/N BA20-20-75337 (5.0), issue date 2011-05 | `mindray-interface-specs-v5.pdf`, attached to OGC-326 (path in openelis-work to confirm) |
| BS FRS | Mindray BS-Series Clinical Chemistry Analyzers, Functional Requirements Specification v2.1, 2026-02-24 (OGC-326) | `openelis-work/designs/analyzer-integration/mindray-bs-series-frs-v2.1.md` |
| HL7 addendum | OpenELIS HL7 Analyzer Mapping Specification, Addendum v1.1, 2026-02-27 | `openelis-work/designs/analyzer-integration/hl7-analyzer-mapping-addendum.md` |

The Mindray HIM outranks the other two. It defines the HL7 v2.3.1 interface over TCP/IP: chapter 1
the MLLP framing (`<0B>` ... `<1C><0D>`), chapter 2 the five message types (ORU, ACK, QRY, QCK,
DSR) and the field tables of MSH, MSA, PID, OBR (three layouts, by MSH-16), OBX, QRD, QRF, ERR, QAK,
DSP and DSC, and chapter 3 example messages: a patient result (example 1), a QC result (example 2),
a single-sample query (example 3), a group query (example 4) and a query cancel (example 5).

### Which models the vendor document covers

The Mindray HIM covers 12 models: BS-120, BS-130, BS-180, BS-190, BS-200, BS-220, BS-200E, BS-220E,
BS-330, BS-350, BS-330E and BS-350E. The profile also names BS-360E, BS-480, BS-800, BS-800M and
BS-2000M, because the assignment and BS FRS section 1.1 do. For those five, the only source is BS
FRS section 1.2: "Mindray has maintained protocol consistency across the BS platform. Confirm
firmware version with Mindray service engineer for any model not listed in the manual." That is
not a vendor statement. The HL7 addendum's A.2 example for a BS-480 shows a different message (a
panel of mnemonic codes in one ORU, MSH-3 `BS-480`), which suggests the newer models may not follow
this manual.

### Confidence: MEDIUM

Every field the profile reads comes from the Mindray HIM, so for the 12 models above the profile
would be HIGH. It is MEDIUM because it also names five models that rest on the BS FRS alone, and a
lab that picks the profile for a BS-800 sees one confidence for the whole profile.

## Record kinds

What the instrument sends, by kind (OpenELIS analyzer spec, rule 11), and the section that
declares it:

| Kind | Records | Declared in |
| ---- | ------- | ----------- |
| result for an ordered test | one OBX in each ORU^R01 with MSH-16 `0`: a routine test, an ISE analyte, an off-system test or a calculated test (chapter 2.2, "ORU/ACK"; OBX table) | nothing: the test numbers are set per site (see "Tests"); `resultParts` reads every OBX |
| value on a control material | an ORU^R01 with MSH-16 `2`: MSH and OBR only, the QC values in OBR-13 to OBR-21 (OBR table "To transmit QC result"; example 2) | `controlResultRecognition` names MSH-16 `2`; the Bridge cannot read the message (see "Does not fit") |
| calibration | an ORU^R01 with MSH-16 `1`, MSH and OBR only | nothing: the HIM says these 12 models do not send calibration results (chapter 2.2 and the calibration OBR table) |
| warning about the sample | none as a record. OBR-18 carries the sample's characteristics (icterus, hemolysis, lipemia) in patient results, with no values defined | nothing |
| not received | none in a patient result message | `resultRecordSelection` ALL |
| query and download | QRY^Q02 from the analyzer, QCK^Q02 and DSR^Q03 from the LIS, ACK^Q03 back (chapter 2.2; examples 3 to 5) | nothing: results only (see "Order download") |

## Tests

The profile declares no tests.

The Mindray HIM defines no test numbers. OBX-3 is "Observation identifier, used as test ID" (OBX
table), an integer (OBX comments). The DSP section says how the number is set: "The analyzer
recognizes a test with its Test Number. For the same test, if the test number in the analyzer and
that in the LIS server are not the same, you can open the ItemID.ini file in the folder where the
executive file of operating software locates and configure the test number. Only if test
correspondence is set, the test results can be transmitted and sample information be downloaded."
Example 1 annotates OBX-3 as "Test No., a string, has been converted for use on the server". The
numbers in the examples (`2`, `3`, `102` for test2, test3 and calctest1; `1` for test1 in the QC
example) are illustrations with made-up names.

So the code in OBX-3 is whatever the site's ItemID.ini maps the analyzer's test to. No number is
fixed by Mindray, and none is declared here as if it were.

The BS FRS section 4 table (1 = GLU to 37 = PCT-I, plus `ISE-1` to `ISE-4` for Na, K, Cl, Li) is
not from Mindray. The FRS itself says the numbers "are configured on the analyzer and may vary
between installations" (section 4, risk 2), and its own section 1.3 calls them "site-configurable".
It is left out.

How a site's numbers reach OpenELIS today: every OBX is a result (`resultRecordSelection` ALL), so
each number arrives as an undeclared code and OpenELIS holds it for review until the lab maps it to
a test (learn from traffic). `values.codeOverrides` on a connection cannot help: the Bridge accepts
an override only for a test the profile declares (`BridgeAnalyzerConnectionRuntime.codeOverrides`),
and this profile declares none.

OBX-2 says what the result is: `NM` for a quantitative test, `ST` for a qualitative one (OBX
table). OBX-5 is the concentration, or for a qualitative test a value such as `-` (negative), `+`
(positive) or `+-` (weak positive), "etc." The list is open and tied to no test number, so no
`values` can be declared.

## Ready to declare once codings are optional (OGC-1685 item 6)

None. The Mindray HIM documents no test code, so there is nothing to paste into the profile when
codings become optional. The same will hold after OGC-1685: a test number is a site's choice, not
an instrument fact.

If a distro wants shipped test entries, the route is a numbering convention that each site loads into
ItemID.ini (for example the BS FRS section 4 list), published as a distro profile with the distro
catalog's codes, not as vendor codes in this one. Rows for such a profile would take this shape,
from the HIM:

| test_code | result_type | unit | values | components / sub_identity | run_failure_values | source section |
| --------- | ----------- | ---- | ------ | ------------------------- | ------------------ | -------------- |
| the site's ItemID.ini number | `quantitative` when OBX-2 is `NM` | OBX-6 as the analyzer is set | none | none | none documented | HIM chapter 2.2, OBX table; DSP section, ItemID.ini note |
| the site's ItemID.ini number | `qualitative` when OBX-2 is `ST` | none | the site's qualitative values (`-`, `+`, `+-` given as examples) | none | none documented | HIM chapter 2.2, OBX table, OBX-2 and OBX-5 |

## Where each part sits

| Part | Field | Defined as |
| ---- | ----- | ---------- |
| test code | OBX-3.1 | OBX table: observation identifier, the test number |
| value | OBX-5 | OBX table: concentration, or `-`, `+`, `+-` and so on; OBX-2 `NM` or `ST` says which |
| unit | OBX-6.1 | OBX table: unit of the result (`g/ml` in example 1) |
| range | OBX-7 | OBX table: reference range; a qualitative reference for a qualitative test (`-` in example 1) |
| flag | OBX-8 | OBX table: abnormal flag, defined by the user in the analyzer's data dictionary |
| status | OBX-11 | OBX table: `F`, final |
| completed | OBX-14 | OBX table: testing date/time |
| operator | OBX-16 | OBX table: responsible observer, the tester |
| patient | PID-2, PID-5 | PID table: PID-2 patient admission number, PID-5 patient name; example 1 sends the patient number in PID-2 and leaves PID-3 empty |
| specimen descriptor | OBR-15 | OBR table (MSH-16 `0`): sample source, the sample type (`serum` in example 1) |
| specimen ID | OBR-2 | OBR table (MSH-16 `0`): placer order number, the sample bar code; OBR-3 is the analyzer's internal sample ID, which example 1 says "must not be analyzed by the server" |
| sender | MSH-3 | MSH table: sending application, "Manufacturer"; MSH-4 is "Model" |
| result type | MSH-16 | MSH table: `0` sample result, `1` calibration result, `2` QC result |

Not read: OBX-4 (the test name; example 1: "Test name functions as a note and must not be
analyzed"), OBX-13 ("used as original result"), OBR-5 (STAT), OBR-13 (clinical diagnosis), OBR-16
(sender), OBR-18 (sample characteristics), OBR-20 and OBR-21 (attending doctor, department), PID-7
to PID-9 (birth date, sex, blood type in PID-9).

The profile reads the specimen ID nowhere: the HL7 result parts have no specimen ID part, and the
Bridge takes OBR-3 first (see "Does not fit").

`identifier_pattern` is `Mindray`: MSH-3 is the manufacturer's name. The HIM writes it as the
placeholder "Manufacturer" and says it is "assigned with corresponding values of each product"
(Preface); OBR-4 in example 1 is `Mindray^BS-200`. The exact MSH-3 string is not verified.

`connectionRole` is `SERVER`: the HIM does not say which side opens the TCP connection. The BS FRS
(sections 2.3 and 10.2) says the analyzer is the client.

## Control recognition

| Rule | Defined in |
| ---- | ---------- |
| MSH-16 `2` is a control | HIM chapter 2.2, MSH table: "Type of application response, used as result type. 0- Sample result; 1- Calibration result; 2- QC result"; example 2 |

The rule is right, but today it never fires. A QC message has no OBX (HIM, ORU structure for
calibration and QC: MSH and OBR only), so the Bridge reads no result from it for the rule to mark
(see "Does not fit"). It is declared so that the profile is correct when the Bridge can read a QC
message.

The HL7 addendum (FR-24.2) and the distro's pre-2.0 profiles recognise BS-series QC by OBR-2
starting with `QC`. The HIM contradicts this: in a QC message OBR-2 is the test number. That rule
is not used.

## Order download

The analyzer takes sample information from the LIS only by asking for it: it sends QRY^Q02 with a
bar code in QRD-8 (one sample) or a time range in QRF-2 and QRF-3 (a group), and the LIS answers
QCK^Q02 and then one DSR^Q03 per sample, whose DSP-29 onward lists the test numbers to run (HIM, QRD,
QRF, DSP and DSC tables; examples 3 to 5). The DSR does carry orders, but only as a reply on the
analyzer's own connection, keyed by the site's ItemID.ini numbers.

`capabilities.outboundOrders` is false and `dataFlow` offers only `RESULTS_ONLY`, because the
Bridge cannot answer this flow:

- `OutboundOrderController` (POST `/api/orders`) opens a new connection to the analyzer's outbound
  endpoint and pushes an ORM^O01 built by `OrderBuilder.buildHl7Orm`. The BS-series accepts no
  ORM, and has no listening port for one in the HIM.
- The inbound listener (`HapiReceivingApplication`) accepts every message type and answers with
  HAPI's generic ACK. It builds no QCK^Q02 or DSR^Q03. The Bridge has an ASTM host-query path
  (`AstmHostQuery`) but no HL7 one.
- A QRY^Q02 has no OBX, so it reaches the renderer as "HL7 parsing produced no results"
  (`FailureReason.PARSE_NO_RESULTS`).

## Discrepancies in the source documents

- MSH-3: the HIM gives the manufacturer (MSH-3) and the model (MSH-4). The BS FRS agrees (MSH-3
  `Mindray`, MSH-4 the model). The HL7 addendum says MSH-3 is `BS-480` or `BS-800`, and its A.2
  example has MSH-3 `BS-480` and MSH-4 empty.
- Message shape: the HIM sends one test per ORU^R01 (chapter 2.2; OBX section: "all test results of
  a patient are transmitted separately"). The HL7 addendum A.2 example sends a six-test panel with
  mnemonic codes (`GLU^Glucose^L`), an `SN` value and an NTE. Chapter 3 item 1 of the HIM also says
  "all tests of a sample are transferred via one message", then shows one message per test; the
  field tables and the three examples are followed here.
- PID: the BS FRS section 3.4 table puts the blood type in PID-10; the HIM puts it in PID-9 (Patient
  Alias), and the FRS's own example does too. The FRS table omits PID-3.
- OBX-8: the BS FRS lists `N`, `L`, `H`, `LL`, `HH`. The HIM says the user defines the flags in the
  analyzer's data dictionary. The flags arrive as sent.
- Over-linearity: the BS FRS (sections 8.1 and 9.5) has `>500` sent as `ST`. The HIM says nothing
  about `>` or `<` values.
- Serum indices: the BS FRS section 7 describes `H-Index`, `L-Index` and `I-Index` result records.
  The HIM has no such records; it has OBR-18, the sample characteristics, with no values defined.
- Calibration: the BS FRS (section 5.1) plans to log and discard MSH-16 `1`. The HIM says these 12
  models do not send calibration results.
- ISE codes: the BS FRS uses `ISE-1` to `ISE-4`. The HIM says OBX-3 is an integer and treats ISE
  analytes as tests like any other.
- The BS FRS section 4 LOINC list has codes to check before any site uses it: 2710-2 is given for
  cholinesterase (to confirm against LOINC; 2098-2 is the cholinesterase activity code we would
  expect), and 13969-1 (a CK-MB mass concentration code, to confirm) is paired with the unit U/L.

## Does not fit the profile model

These are Bridge gaps, not profile choices. Together they mean the profile cannot deliver usable
results today.

1. **Specimen ID in OBR-2.** `HL7ResultParser.parseAccessionFromOBR` takes OBR-3 (filler order
   number) when it is present and falls back to OBR-2. The BS-series sends its internal sample ID
   in OBR-3 (example 1: `2`, "for internal use and must not be analyzed by the server") and the bar
   code in OBR-2. Every result would be filed under the analyzer's sample number, not the
   accession, and OpenELIS would not match it to the order. `hl7ResultParts` has no specimen ID part
   to point elsewhere. Needed: a `specimenId` result part for HL7 (the ASTM parser has the same gap
   with its fixed O.3), set here to `OBR.2`.
2. **QC data in OBR with no OBX.** A QC message is MSH and OBR only, with the control name, lot,
   expiry, level, mean, SD, result and unit in OBR-13 to OBR-21 and the test number in OBR-2.
   `HL7ResultParser.parse` reads results from OBX only, returns null for a message with none, and
   `NormalizedBundleRenderer.renderSegments` fails it as `PARSE_NO_RESULTS`, so every QC run lands
   in the dead-message queue. Needed: an HL7 reading of a result from OBR fields (test code OBR-2,
   value OBR-20, unit OBR-21, with OBR-13, OBR-14, OBR-17, OBR-18 and OBR-19 as control material
   details), selected by MSH-16 `2`, and an OpenELIS QC intake that accepts the mean and SD.
3. **One test per message.** Each ORU^R01 carries one OBX. The Bridge renders each message as its
   own bundle for its accession, so a sample with ten tests arrives as ten bundles. This works once
   gap 1 is fixed, if OpenELIS gathers several bundles for one accession on its import page (not
   verified). `aggregationMode` `BY_SPECIMEN` exists in the schema, but no Bridge code reads
   `aggregationMode`, so the profile uses `PER_MESSAGE`.
4. **Host query.** See "Order download": no HL7 QRY^Q02 / QCK^Q02 / DSR^Q03 responder. Needed: an
   HL7 host-query responder on the inbound connection, the counterpart of `AstmHostQuery`, that
   turns the LIS order into the site's ItemID.ini test numbers.
5. **Telling two analyzers apart.** `AnalyzerRuntimeRegistry.resolve` matches a connection's
   `senderId` against MSH-3, which for the BS-series is the manufacturer, the same on every BS (and
   different from the BC-5380, whose MSH-3 is its model). The model is in MSH-4. Two BS analyzers
   on one shared listener need distinct `host` values or ports.
6. **Off-scale values.** If the analyzer sends `>500` or `<5`, the Bridge passes it on as text
   with no comparator: an `ST` value is always a call, and an `NM` value that is not a number is
   read as text. Only an `SN` value becomes a quantity with a comparator. Needed if Mindray confirms
   such values: a value transform for `NM`/`ST` text with a leading `<` or `>`.

## Not verified, and not in the profile

- Any test number. Each site sets its own in ItemID.ini (see "Tests").
- That BS-360E, BS-480, BS-800, BS-800M and BS-2000M follow this manual. Mindray's host interface
  document for those models is needed.
- The exact MSH-3 and MSH-4 strings each model sends (`Mindray`, `BS-200` or `BS200`). A connection
  can set `senderId` once a capture shows the value.
- Which side opens the TCP connection, and the port. The HIM does not say; the port is a site
  setting.
- Whether the analyzer accepts HAPI's generic ACK. The HIM's ACK^R01 carries MSA-3 "Message
  accepted" and MSA-6 `0`, and echoes MSH-16; the Bridge's ACK is not checked against it.
- The qualitative values a site's tests send beyond the examples `-`, `+` and `+-`.
- Whether `>` or `<` values are sent at all, and with which OBX-2.
- The abnormal flag values: user-defined per site.
- Run failures: the HIM documents no error or "no result" value.
- How OpenELIS shows several single-test bundles for one accession.
- The HIM's ORU example has PID-3, a required field, empty; whether real messages fill it.
