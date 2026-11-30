# cepheid-genexpert-hl7, revision 1: evidence

Every code, value and record the profile declares, with the document and section that defines
it. A row with no vendor document is listed under "Not verified" and is not in the profile.
Revision 1 is `src/main/resources/analyzer-profiles/cepheid-genexpert-hl7.json` (contract 2.0).
It is the HL7 v2.5 counterpart of `cepheid-genexpert-astm` and the first baseline revision of
this profile. It replaces the PNG distro's pre-2.0 `configs/analyzer-profiles/hl7/genexpert-hl7.json`,
which was not used as a source: its codes, transport (HTTP) and notes are not in any Cepheid
document. Jira OGC-336 summarises the interface; our own "HL7 v2.5 Integration Specification v1.0"
was not available, so the vendor documents are the source.

Confidence is HIGH: every declared code, value and field position comes from Cepheid's own LIS
documents. Read "Does not fit the profile model" before connecting an instrument: today the Bridge
cannot receive this interface as the vendor defines it.

## Documents

| Short name | Document                                                                                                         | Where                                                                                                                                        |
| ---------- | ---------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| 301-2002   | Cepheid GeneXpert System Software LIS Interface Protocol Specification, 301-2002 Rev. E, December 2014           | `openelis-work/assets/vendor-manuals/genexpert-lis-protocol-spec.pdf`                                                                        |
| 302-2261   | Cepheid GeneXpert LIS Interface Protocol Specification, 302-2261 Rev. C, September 2020                          | https://infomine.cepheid.com/sites/default/files/2021-10/LIS%20Protocol%20Specification%20302-2261%2C%20Rev.%20C.pdf                         |
| 303-0251   | Cepheid Xpert HIV-1 Viral Load XC, Laboratory Information System Guidance, 303-0251 Rev. A, February 2023        | https://infomine.cepheid.com/sites/default/files/2023-05/303-0251%20Rev.%20A%20LIS%20Guidance%20Xpert%20HIV-1%20VL%20XC%20v3.pdf             |
| 302-7279   | Cepheid Xpert Xpress CoV-2/Flu/RSV plus, Laboratory Information System Guidance, 302-7279 Rev. A, September 2021 | https://infomine.cepheid.com/sites/default/files/2021-10/LIS%20Guidance%20Bulletin%20CoV-2%20Flu%20RSV%20plus%20302-7279%20Rev.%20A.pdf      |
| 303-3083   | Cepheid Xpert Xpress CoV-2 plus (US-IVD), Laboratory Information System Guidance, 303-3083 Rev. A, January 2024  | https://cepheid.com/content/dam/www-cepheid-com/documents/documents/303-3083%20Rev%20A%20LIS%20Guidance%20Xpress%20CoV-2%20plus%20US-IVD.pdf |
| LIVD       | CDC LIVD SARS-CoV-2 test code mapping, published 2026-07-21, "LOINC Mapping" sheet                               | https://www.cdc.gov/laboratory-systems/php/livd-test-codemapping/index.html                                                                  |

Which document defines what:

- 301-2002 chapters 7 to 9 define the HL7 interface: the messages and triggers (7.2.1.1), the
  segments of each message, the OBX layout and the three result levels (9.3.4.1.8 and
  9.3.4.1.8.1), the specimen segment and its role (9.3.4.1.10), and the scenarios (9.2). It gives
  no assay codes or values: the codes are the "Assay Host Test Code" and "Result Test Code" set in
  the instrument's Define Test Code dialog (1.6.1, figures 7 and 9), one setting for both ASTM and
  HL7. 302-2261 is the later revision of the same specification.
- 303-0251, 302-7279 and 303-3083 are per-assay guidance. They suggest the host test and result
  codes, list the result values and their translations, and show example messages for both ASTM
  and HL7: 303-0251 section 2.1.2 "Example HL7 Upload Messages", 302-7279 section 6.1.2 "Example
  HL7 Messages" (the three-analyte panel only), 303-3083 section 3 "Example Messages", HL7.
- The ASTM profile cites 303-0251 and 302-7279 for its codes and values. The HL7 examples in the
  same documents send the same codes, the same values and the same analyte and complementary names,
  so this profile reuses them and cites the HL7 sections.

The HL7 examples were read from the vendor PDFs on 2026-11-30. They are not yet in
`src/test/resources/cepheid-examples/`, and no baseline test replays them (see "Not verified").

## Record kinds

What the instrument sends, by kind (OpenELIS analyzer spec, rule 11), and the section that
declares it:

| Kind                        | Records                                                                                                    | Declared in                                                   |
| --------------------------- | ---------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------- |
| result for an ordered test  | each OBX of an ORU^R01 (MSH-9 `ORU^R32^ORU_R30`) or ORF^R04: the main result, its analyte and complementary results | `default_test_mappings`, read by `resultParts`; `resultRecordSelection` ALL |
| value on a control material | the OBX of an order whose SPM-11 is `Q` (301-2002 9.3.4.1.10)                                               | `controlResultRecognition`                                    |
| warning about the sample    | the cartridge's internal controls, `SPC`, `IQS-H`, `IQS-L` and their `Ct` and `EndPt`, raised on `FAIL`    | `sample_flags` (not read today, see "Does not fit")           |
| not a result                | an order rejection (ORU^R01 with OBR-25 `X`, an NTE error and no OBX, 9.3.1.5 and 9.3.2.5), queries (QBP^Z01, QBP^Z03, QCN^J01), the ISID update (SSU^U03), acknowledgements | nothing: a message with no OBX has no result                  |

A failed run is a result value (`ERROR`, `NO RESULT`, `NO RESULT - REPEAT TEST`), not a flag:
`run_failure_values` on each test.

## Tests

The codes are Cepheid's suggested host test and result codes. They are user-defined on each
instrument (301-2002 1.6.1; 303-0251 section 1; 302-7279 section 2), so a connection may override
any of them with `values.codeOverrides`. They are not site numbers: each is the code the vendor
document suggests.

| Profile test | Assay                                            | Code and HL7 evidence                                                                                 | LOINC                                                             | Result type               |
| ------------ | ------------------------------------------------ | ----------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------- | ------------------------- |
| `HIVVL`      | Xpert HIV-1 Viral Load XC, ADF version 3         | 303-0251 section 1 (host test code); HL7 examples 303-0251 2.1.2 (`&HIVVL&Xpert HIV-1 Viral Load XC&3`) | 20447-9 (303-0251 gives none; LOINC database)                     | quantitative, with a call |
| `SARSCOV2`   | Xpress SARS-CoV-2_Flu_RSV plus                   | 302-7279 section 2 (result code); HL7 examples 302-7279 6.1.2.1 to 6.1.2.9                            | 94500-6 (302-7279 section 3)                                      | qualitative               |
| `FLUA`       | the same panel                                   | 302-7279 section 2; 6.1.2                                                                             | 85477-8 (LIVD, CoV-2/Flu/RSV plus)                                | qualitative               |
| `FLUB`       | the same panel                                   | 302-7279 section 2; 6.1.2                                                                             | 85478-6 (LIVD, CoV-2/Flu/RSV plus)                                | qualitative               |
| `RSV`        | the same panel                                   | 302-7279 section 2; 6.1.2                                                                             | 85479-4 (LIVD, CoV-2/Flu/RSV plus)                                | qualitative               |
| `SARSCOV2_3` | Xpress SARS-CoV-2 plus (single result)           | 302-7279 section 2; placed in OBX-3.1.2 as a single-result host test code by 301-2002 9.3.4.1.8; no HL7 example | 94500-6 (302-7279 section 3)                                      | qualitative               |
| `MTB`        | Xpert MTB/RIF, panel `MTBRIF`                    | 302-2261 appendix A (result code); placed in OBX-3.1.2 as a multi-result result code by 301-2002 9.3.4.1.8 | 85362-2 (LOINC database)                                          | text                      |
| `RIF`        | Xpert MTB/RIF, panel `MTBRIF`                    | 302-2261 appendix A; as `MTB`                                                                         | 89372-7 (LOINC database)                                          | text                      |

The LOINC codes are the ones the shipped ASTM profile checked against the NLM LOINC service on
2026-10-06; its note gives the reasoning for 85477-8, 85478-6 and 85479-4 (LIVD codes for the
"plus" assay, not the older 92142-9, 92141-1 and 92131-2).

Components, as the HL7 examples show them:

- `HIVVL`: the call on the main OBX (OBX-5.1), the `&LOG` record, the analyte `HIV-1` (`POS`,
  `NEG`, `INVALID`, `NO RESULT`) and its `HIV-1&Ct`, `HIV-1&EndPt` and `HIV-1&Delta Ct`
  (303-0251 2.1.2, all six examples).
- `SARSCOV2`, `FLUA`, `FLUB`, `RSV`: the analytes `SARS-CoV-2`, `Flu A 1`, `Flu A 2`, `Flu B`,
  `RSV` and their `Ct` and `EndPt` (302-7279 6.1.2.1). Cepheid writes these with an empty trailing
  subcomponent (`SARS-CoV-2&`); the profile uses the vendor sub-ID notation without it, as the ASTM
  profile does.
- `SARSCOV2_3`: no components. Its analyte records are shown only in ASTM (302-7279 6.3), so they
  are under "Not verified" for HL7.

## Values

| Value                                                     | Where the HL7 interface sends it                                                     | Standard codings                                                                                                    |
| --------------------------------------------------------- | ------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------- |
| `DETECTED`, `NOT DETECTED`, `INVALID` (HIV-1 main result) | 303-0251 section 1; 2.1.2 examples, OBX-5.1 of OBX 1                                 | as the ASTM profile: LOINC LA11882-0, LA11883-8, LA15841-2; SNOMED 260373001, 260415000; CIEL 1301, 1302, 163611     |
| `POSITIVE`, `NEGATIVE`, `INVALID` (panel main results)    | 302-7279 section 7; 6.1.2 examples, OBX-5.1 of each main OBX                         | LOINC LA6576-8, LA6577-6, LA15841-2; SNOMED 10828004, 260385009; CIEL 703, 664, 163611                               |
| `POS`, `NEG`, `INVALID` (analyte calls)                   | 303-0251 2.1.2; 302-7279 6.1.2                                                       | as `POSITIVE`, `NEGATIVE`, `INVALID`                                                                                |
| `PASS`, `FAIL`, `NA` (internal controls)                  | 303-0251 2.1.2 (`PASS`, `FAIL`, `NO RESULT`); 302-7279 6.1.2 (`PASS`, `NO RESULT`); 303-3083 section 3 HL7 (`PASS`, `NA`, `FAIL`) | not declared as values: the controls are `sample_flags`, raised on `FAIL`                                           |
| `ERROR`, `NO RESULT`                                      | 303-0251 2.1.2 ("ERROR" example, with an NTE `Error^...`); 303-3083 section 3 HL7    | run failures, not answers                                                                                           |
| `NO RESULT - REPEAT TEST`                                 | 302-7279 6.1.2.9                                                                     | run failure                                                                                                         |

The codings are the ASTM profile's, unchanged; its note gives the answer lists they were read
from. `MTB` and `RIF` declare no values, as in the ASTM profile.

## Translations

303-0251 section 3 and 302-7279 section 7 give each value in nine languages. The tables do not
name a protocol, and the HL7 result value is the same text the ASTM record carries, so the profile
keeps the ASTM profile's translations unchanged, with the same exclusion (the Ukrainian
`НЕДІЙСНИЙ`, given for both Error and Invalid).

## Where each part sits

Defined in 301-2002 9.3.4.1.2 to 9.3.4.1.10 (ORU^R01) and 9.3.5.2 (ORF^R04, the same segments).
The "Bridge today" column says what the HL7 parser does with it (`HL7ResultParser`).

| Part                     | Field                     | Defined as                                                                                                            | Bridge today                                     |
| ------------------------ | ------------------------- | --------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------ |
| panel ID                 | OBX-3.1.1                 | multi-result test: the assay host test code (panel); empty for a single-result test                                    | not read                                          |
| test code                | OBX-3.1.2                 | single-result: assay host test code; multi-result: result test code                                                  | `testCode` OBX.3.1.2                              |
| assay name, version      | OBX-3.1.3, OBX-3.1.4      | only on the main result; marks it as the main result (9.3.4.1.8.1)                                                    | no HL7 part exists                                |
| sub-identity             | OBX-4                     | analyte or result name `&` complementary name (`Ct`, `EndPt`, `Delta Ct`, `LOG`); empty on a single-result main result | `subIdentity` OBX.4, read as sent                 |
| call                     | OBX-5.1                   | qualitative result                                                                                                    | `value` OBX.5.1                                   |
| number                   | OBX-5.2                   | quantitative result; OBX-2 is `ST` on every record                                                                    | not read (see "Does not fit")                     |
| unit                     | OBX-6                     | `copies/mL`, `IU/mL`, `%` and others; on the main result                                                              | `unit` OBX.6.1                                    |
| range                    | OBX-7                     | "lower-upper", "< upper" or "> lower"; main quantitative result only                                                  | `range` OBX.7                                     |
| flag                     | OBX-8                     | `L`, `H`, `LL`, `HH`, `<`, `>`, `N`, `A` and others; `<` and `>` are off the instrument's scale                       | `flag` OBX.8                                      |
| status                   | OBX-11                    | `F`, `X` (cannot be done; OBX-5 then holds the error), `C`                                                            | `status` OBX.11                                   |
| operator                 | OBX-16.2                  | responsible observer, family name only; `<None>` means none                                                           | `operator` OBX.16.2                               |
| instrument               | OBX-18                    | six repetitions, most particular first: reagent expiry, reagent lot, cartridge S/N, module S/N, system S/N, computer name | `instrument` OBX.18, the whole field              |
| note                     | NTE-3                     | `Notes` or `Error`, code, description, details, time; after the OBR (order) or after an OBX                           | `note` NTE.3                                      |
| started, completed       | TQ1-7, TQ1-8              | test start and end time                                                                                               | not read: result parts cannot name TQ1           |
| patient identifier, name | PID-3, PID-5              | PID-3 "Patient ID 1"; PID-2 is "Patient ID 2"                                                                         | `patientId` PID.3.1, `patientName` PID.5          |
| specimen ID              | SPM-2.1                   | the host's specimen ID; SPM-2.2 is the Instrument Specimen ID (ISID) when Use ISID is on                              | not read: the accession comes from OBR-3 or OBR-2 |
| specimen type            | SPM-4                     | always `ORH`                                                                                                          | not declared (says nothing)                       |
| specimen role            | SPM-11                    | `Q` quality control, `P` patient                                                                                      | control recognition                               |
| order status             | OBR-25                    | `F` final, `X` cannot be done or cancelled, `I` pending                                                               | not read                                          |
| sender                   | MSH-3                     | system name `^` `GeneXpert` `^` software version                                                                      | `identifier_pattern` `GENEXPERT`                  |

Each OBX has three levels (9.3.4.1.8.1): the main result (OBX-3.1.3 holds the assay name), its
analyte results (OBX-4 an analyte name), and their complementary results (OBX-4 analyte and
complementary name). A quantitative assay sends two main results: the number in copies/mL and the
same identified by `&LOG` (9.3.4.1). The record is identified by its code and its sub-identity in
the vendor's sub-ID notation (`HIV-1&Ct`, `&LOG`, empty for the main result), the same notation as
the ASTM profile.

## The cartridge's internal controls

As in the ASTM profile, the sample processing control (`SPC`, on each respiratory test) and the
internal quantitation standards (`IQS-H` and `IQS-L`, on HIV-1 viral load), each with its `Ct` and
`EndPt`, are warnings about the sample, declared under `sample_flags` and raised on `FAIL`. The HL7
examples send them as analyte records of their test: `&HIVVL|IQS-H|PASS^` (303-0251 2.1.2),
`COVFLURSVPLUS&SARSCOV2&&|SPC&|PASS^` (302-7279 6.1.2.1), `&SARSCOV2&&|SPC&|FAIL^` (303-3083
section 3). The Bridge does not read them as flags today (see "Does not fit").

## Control recognition

301-2002 9.3.4.1.10 defines SPM-11 "Specimen Role", `Q` for quality control and `P` for a patient
sample, in every result upload. The ASTM profile reads the same fact from O.12 = `Q`. The profile
declares the rule `hl7-specimen-role-qc`: FIELD_EQUALS on `SPM.11` with operand `Q`. A
FIELD_EQUALS rule may target any `SEG.field` path in an HL7 profile (the schema pattern
`^[A-Z0-9]{3}\.[1-9][0-9]*...`), and `ControlResultRecognitionEvaluator` reads the SPM fields the
parser captured. Cepheid sends the SPM after the order's OBX segments, so the profile sets
`specimenPosition` to `FOLLOWING_OBX`. MSH-11 is always `P` (production), so it cannot mark QC.
The rule only partly works today (see "Does not fit").

## Orders and queries

`capabilities.outboundOrders` is false and the only data flow is `RESULTS_ONLY`.

- GeneXpert does not accept unsolicited orders. An OML^O21 from the host is rejected with an ACK
  or ORL^O22 `AR` (301-2002 9.2.5, 9.3.6; 302-2261 1.8.5 and 1.9.5, "This feature is not
  available").
- Orders reach the instrument only as RSP^Z02 replies to its own QBP^Z01 "query all" or QBP^Z03
  host query (9.3.1, 9.3.2), after which the instrument may return the ISID in SSU^U03 (9.3.3) or
  reject an order in ORU^R01 with OBR-25 `X` (9.3.1.5, 9.3.2.5).
- The Bridge's outbound path (`OrderBuilder`, `OutboundOrderController`) pushes an unsolicited
  HL7 ORM^O01 v2.3.1. GeneXpert does not take ORM, and does not take any order it did not ask for.
  The Bridge has no HL7 query responder: `AstmHostQuery` answers an ASTM query with "no
  information", but nothing answers QBP^Z01 or QBP^Z03. The instrument then waits 60 seconds and
  cancels with QCN^J01 (9.3.1.4).
- The host can ask for results with QRY^R02 and get ORF^R04 (9.3.5). The Bridge does not send
  QRY^R02. An ORF^R04 carries the same OBX segments and would be read the same way.

So a query reply is not "orders" the Bridge can send. Two-way work needs a QBP^Z01/Z03 responder
that builds RSP^Z02 from OpenELIS orders.

## Order rejections are not results

The rejection message (9.3.1.5.10 example) has PID, ORC `OC`, OBR with OBR-25 `X`, an NTE
`Error^invalidSpecimenData^...`, TQ1 and SPM, and no OBX. `HL7ResultParser` makes results only
from OBX segments, so the message has none; the renderer fails it with `PARSE_NO_RESULTS` and the
outbox holds it in the dead-message queue. It never reaches OpenELIS as a result. The error codes
Cepheid lists (`InvalidSpecimenData`, `DuplicatedTest`, `InvalidTestData`, `InvalidPatientData`,
`InvalidTransmissionInformation`, 9.3.1.5.6) are not surfaced anywhere.

## Discrepancies in the vendor documents

- 301-2002 headings name the result upload ORU^R01, but its MSH-9 tables and every example send
  `ORU^R32^ORU_R30`. 302-2261 1.8.3 says ORU^R01. The 2021 to 2024 guidance examples send
  `ORU^R32^ORU_R30`.
- 301-2002 9.3.4.1 says analyte, Ct, EndPt and Delta Ct records are not uploaded, and only the
  instrument S/N goes in OBX-18. The 2021 to 2024 HL7 examples send the analyte and complementary
  records and all six OBX-18 repetitions. The profile follows the examples; an older instrument
  sends fewer records.
- 301-2002 9.3.4.1.8 says a test error puts `X` in OBX-11 and the error text in OBX-5. The later
  examples send `ERROR^` with OBX-11 `F` and the error in an NTE.
- Main result OBX-4: 303-0251 leaves it empty (single-result), 303-3083 sends `&`, 302-7279 sends
  the result name with an empty complement (`SARS-CoV-2&`).
- 303-3083 suggests the host test code `COV2PLUS` but its examples send `SARSCOV2`, which is also
  the panel's result code in 302-7279.
- 303-0251's HL7 download example uses the code `HIVXC`, its cancel example `HIVVL`.
- OGC-336 says HL7 over MLLP. 301-2002 (1.2, section 3) and 302-2261 (1.9.1, section 3) say both
  ASTM and HL7 use the ASTM E1381-02 low-level protocol. No Cepheid document found mentions MLLP.

## Does not fit the profile model

What the Bridge would need, by class. Until items 1 and 2 land, this profile cannot deliver a
result to the right sample.

1. **Lower layer.** Cepheid frames HL7 with ASTM E1381-02 (ENQ, STX frames, checksums) over TCP.
   The Bridge receives HL7 only through its MLLP listener (`HapiMLLPListener`);
   `AnalyzerInboundTransport.matches` requires MLLP for a saved HL7 connection, and the E1381
   listeners (`ManagedAstmConnectionListeners`) stamp every message as ASTM. Needed: HL7 content
   accepted from the LIS01-A listener, or confirmation that a site's GeneXpert can speak MLLP.
2. **Specimen ID in SPM-2.1.** `HL7ResultParser.parseAccessionFromOBR` reads OBR-3, then OBR-2.
   GeneXpert leaves both empty, so every result's accession is `HL7-UNKNOWN`. Needed: a
   `specimenId` result part that can name SPM-2.1 (the HL7 twin of gap B2 for ASTM O.3), read per
   order, since one PID group may hold several orders each with its own SPM.
3. **Numbers in OBX-5.2 with OBX-2 `ST`.** `HL7ResultParser.readObservation` treats a value as a
   number only when OBX-2 is `NM` or `SN`, and reads one `value` path. GeneXpert sends every OBX as
   `ST`, with the call in OBX-5.1 and the number in OBX-5.2. With `value` OBX.5.1, a quantified
   viral load (`^1009.64`), its log, and every Ct, EndPt and Delta Ct have no call and are
   skipped. With `value` OBX.5, the calls arrive as `NEGATIVE^` and match no declared value. Needed:
   separate `call` and `number` HL7 parts, as ASTM has (R.4.1, R.4.2), with the number read as a
   number whatever OBX-2 says, and the ASTM off-scale rule (call plus `<` or `>` flag plus range
   gives the limit with a comparator). Today `DETECTED` with flag `<` arrives as the call
   `DETECTED` and the flag `<`.
4. **Main result of a multi-result test.** OBX-4 of a panel's main result holds the result name
   (`SARS-CoV-2&`), the same text as its analyte record. `HL7ResultParser` has no `assayName` part
   and no main-result rule; `ASTMResultParser` reads a record that names its assay as the main
   result. It also keeps the empty trailing subcomponent. Today the panel main results and analyte
   records arrive with the sub-identity `SARS-CoV-2&`, which the profile does not declare, and
   OpenELIS holds them for review. Needed: an `assayName` part (OBX-3.1.3) with the ASTM rule, and
   an empty complement dropped. The HIV-1 records (`HIV-1`, `HIV-1&Ct`, `&LOG`) already match.
5. **Internal controls as sample flags.** `HL7ResultParser` looks a flag up by the test code
   (OBX-3), while `ASTMResultParser` looks it up by the sub-identity. Cepheid names the control in
   OBX-4 (`IQS-H`, `SPC&`) under the assay's code, so the declared `sample_flags` never match today
   and the control records arrive as undeclared components of their test. Needed: HL7 flag lookup
   by sub-identity, as ASTM.
6. **QC across several OBX.** With `FOLLOWING_OBX`, the parser binds the SPM only to the last OBX
   before it; each earlier OBX is completed at the next OBX without the SPM
   (`HL7FollowingSpecimenTest` shows this). The main result is the first OBX of an order, so a QC
   run's main result is not recognised as a control; on HIV-1 the last OBX (`IQS-L&Delta Ct`) is
   empty and is no result at all. `PRECEDING` would be worse: it would mark the next order with the
   previous order's SPM. Needed: an SPM that applies to every OBX of its OBR group.
7. **Run times in TQ1.** TQ1-7 and TQ1-8 hold the start and end; result parts may name only OBX,
   OBR, PID, NTE and SPM, and GeneXpert sends no OBX-14. No result carries a time today.
8. **Query and response flows.** QBP^Z01, QBP^Z03, QCN^J01 and SSU^U03 have no HL7 handler; they
   are acknowledged by the MLLP listener and then held as `PARSE_NO_RESULTS`. See "Orders and
   queries".

## Not verified, and not in the profile

- Whether any GeneXpert software version frames HL7 with MLLP (OGC-336) rather than E1381-02.
  Check on a site's instrument before any build work.
- The acknowledgement the Bridge returns. Cepheid expects an accept acknowledgement `CA` to
  MSH-15 `AL` within 60 seconds, resent at most 3 times (8.1.1 to 8.1.3); the HAPI listener's ACK
  code and whether HAPI parses `ORU^R32^ORU_R30` and `QBP^Z01` were not tested.
- `SARSCOV2_3` analyte and complementary records in HL7 (the ASTM profile's `SARS-CoV-2`, `Ct`,
  `EndPt` come from the ASTM examples in 302-7279 6.3). No HL7 example of this assay was found.
- Xpert MTB/RIF in HL7: no HL7 example; values not documented (as for ASTM). Appendix A of
  302-2261 was taken from the ASTM profile's note and not re-read here.
- The GX Edge values in 303-0251 section 1 (`INSTRUMENT ERROR`, `NO RESULT` with `REPEAT TEST`):
  GX Edge is not a host-interface system in 301-2002, so they are not declared.
- An ORU result group with OBR-25 `X` that also has OBX segments (allowed by 9.3.4.1.5): it would be
  read as results. No example shows one.
- Which patient identifier a site fills: the profile reads PID-3 ("Patient ID 1"), as the ASTM
  profile reads P.5.
- The 301-2002 example codes `GBS TC`, `FIIFV TC`, `FII TC`, `FV TC`, `QUANT1`, `MRSA TC` and
  `MRSA IUO`: demonstration codes set on Cepheid's test systems, not suggested codes, so they are
  not declared.
- The HL7 examples of 303-0251 2.1.2, 302-7279 6.1.2 and 303-3083 section 3 should be added to
  `src/test/resources/cepheid-examples/` with a baseline test once gaps 1 to 4 are fixed.

## Ready to declare once codings are optional (OGC-1685 item 6)

Codes the vendor documents give with no coding this profile can defend today:

| test_code  | result_type | unit | values                                  | components / sub_identity                                                                 | run_failure_values      | source                                                        |
| ---------- | ----------- | ---- | --------------------------------------- | ----------------------------------------------------------------------------------------- | ----------------------- | ------------------------------------------------------------- |
| `COV2PLUS` | qualitative |      | `POSITIVE`, `NEGATIVE`, `INVALID`       | `E`, `E&Ct`, `E&EndPt`, `N2`, `N2&Ct`, `N2&EndPt`, `RdRP`, `RdRP&Ct`, `RdRP&EndPt` (calls `POS`, `NEG`, `NO RESULT`); `SPC` as a sample flag | `ERROR`, `NO RESULT`    | 303-3083 section 2 (code, values), section 3 HL7 examples     |
| `INV`      | text        |      | not documented                          | none                                                                                      | none                    | 302-2261 appendix A (Xpert MTB/RIF panel `MTBRIF`)            |
| `QC`       | text        |      | not documented                          | none                                                                                      | none                    | 302-2261 appendix A (Xpert MTB/RIF panel `MTBRIF`)            |

`COV2PLUS` would take 94500-6, the code 302-7279 gives the single-result Xpress SARS-CoV-2 plus.
It is held back because the 303-3083 LOINC suggestion was not read, and because its examples send
`SARSCOV2`, which collides with the panel's `SARSCOV2` result code: a site would set its code with
`values.codeOverrides`. `INV` and `QC` are not declared for the same reasons as in the ASTM note.
