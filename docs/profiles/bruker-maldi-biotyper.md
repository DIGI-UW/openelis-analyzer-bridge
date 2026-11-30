# bruker-maldi-biotyper, revision 1: evidence

`src/main/resources/analyzer-profiles/bruker-maldi-biotyper.json` (contract 2.0), the first
baseline revision of this profile. No earlier Bridge or PNG distro profile exists for this
instrument.

The MALDI Biotyper (MBT Compass) identifies bacteria and fungi from cultured isolates by MALDI-TOF
mass spectrometry. It sends an organism and a score; it sends no AST. The profile declares the
ASTM result connection, the organism result (`ORG`), where its parts sit, and the BTS calibrant as
a control. The probability hit list (`PRO`), the queries and the CSV mode do not fit the profile
model; see the last section.

## Documents

| Short name   | Document                                                                                                         | Where                                                                                       |
| ------------ | ---------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| MBT ASTM 4.5 | MALDI Biotyper ASTM Communication Interface Specification, Version 4.5, Bruker, 2023-07-10                       | `maldi-biotyper-astm-spec.pdf`, supplied for OGC-323; location in `openelis-work` to confirm |
| MALDI spec   | Bruker MALDI Biotyper Microbial Identification Analyzer Integration Spec v1.1, 2026-06-08 (Jira OGC-323)         | `openelis-work/designs/analyzer-integration/bruker-maldi-biotyper-integration-spec-v1.1.md`  |
| Setup guide  | Bruker MALDI Biotyper (MBT Compass IVD) Analyzer Setup Guide v1.0, 2026-06-08                                    | `openelis-work/designs/analyzer-integration/bruker-maldi-biotyper-companion-setup-guide-v1.0.md` |
| LOINC        | LOINC 76346-6, checked 2026-11-20 on CISMeF (LNC_CT_76346-6) and findacode                                       | https://www.cismef.org/page/detail/en/LNC_CT_76346-6                                         |

MBT ASTM 4.5 is the vendor's own LIS document and outranks the MALDI spec. The spec was written
before it was in hand (it asks for v4.3, section "Source documents"), so most of its field
positions are superseded; see "Discrepancies". Section numbers below are MBT ASTM 4.5's unless
marked.

The example result message in 3.1.1.3 is the one to replay in a baseline test. It is not yet in
`src/test/resources/`.

## Confidence: HIGH

Built from the vendor's LIS document: the record layout, the `ORG` code, the parts and the BTS
rule are all from MBT ASTM 4.5. Two limits: the export payload is composed by Bruker's
`project2lims.xsl`, which a site can change (MALDI spec section 1), and no production capture
exists yet.

## Record kinds

| Kind                        | Records                                                                                    | Declared in                                                        |
| --------------------------- | ------------------------------------------------------------------------------------------ | ------------------------------------------------------------------ |
| result for an ordered test  | `ORG`, the organism of each isolation (3.1.1.2)                                             | `default_test_mappings`, read by `resultParts`; selection ALL      |
| result, not declared        | `PRO`, one per hit in the probability list (3.1.1.2)                                        | nothing; reaches OpenELIS as code `PRO`, held until mapped or excluded |
| value on a control material | the BTS calibrant spot (3.1.1.3, 3.3.2.2)                                                   | `controlResultRecognition`                                         |
| warning about the sample    | none                                                                                       |                                                                    |
| query from the instrument   | patient query (3.2), measuring task query (3.3), measuring task list query (3.4)           | not results; the Bridge answers "no information"                   |

## Tests

| Profile test | Record                                  | Defined in                         | LOINC                                                                                                      | Result type |
| ------------ | --------------------------------------- | ---------------------------------- | ---------------------------------------------------------------------------------------------------------- | ----------- |
| `ORG`        | Isolation ORG result, R.3 `^^^ORG^` plus isolation number | 3.1.1.2 (ORG result), 3.1.1.3      | 76346-6 "Microorganism identified in Isolate by MS.MALDI-TOF" (Microorganism:Prid:Pt:Isolate:Nom:MS.MALDI-TOF) | text        |

Neither the vendor document nor the spec gives a LOINC code. 76346-6 matches the ORG record on
every axis for an isolate: component (microorganism, bacteria or fungi), property (identity),
system (isolate), scale (nominal) and method (MALDI-TOF). See "Not verified" for Sepsityper runs.

The value is the organism code, R.4.1, which MBT ASTM 4.5 calls a "lab specific look-up"; the
3.1.1.3 example uses the NCBI taxonomy ID (`562` is E. coli, `1639` is L. monocytogenes). The
codes are open-ended, so `ORG` is a text result with no declared values. Each lab maps its codes to
its organism list.

## Where each part sits

MBT ASTM 4.5 writes positions as field.repeat.component (`R.4.1.3`); the Bridge writes
field.component (`R.4.3`).

| Part      | Field | Defined as                                                                                           |
| --------- | ----- | ---------------------------------------------------------------------------------------------------- |
| test code | R.3.4 | `ORG` or `PRO` (3.1.1.2: `^^^ORG^`, `^^^PRO^`)                                                       |
| call      | R.4.1 | organism code, on both ORG and PRO (3.1.1.2, R.4.1.1)                                                |
| flag      | R.4.3 | ORG: consistency `A`, `B`, `C` (high, low, unknown); PRO: qualitative probability `+++`, `++`, `+`, `-` (3.1.1.2, R.4.1.3) |

Both record kinds put their confidence category at R.4.3, so it travels as a flag as sent. No
other part is declared, because the same position means different things on ORG and PRO:

- R.4.2 is empty on ORG and the organism name on PRO.
- R.4.4 is the mixed-culture species name on ORG and the score on PRO. Declaring `number` at R.4.4
  would read a species name as a number on a mixed-culture ORG record.

The P record carries no patient: P.3 is the run UUID and the sample UUID (3.1.1.2). The O record
carries the accession at O.3.1, which the Bridge reads, and the measurement time, instrument,
target plate and position in O.3.4 to O.3.8, which no result part can read.

## Control recognition

| Rule                                                   | Defined in                                                                                                                         |
| ------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------- |
| accession containing `BTS` is a control (`bts-accession`, SPECIMEN_ID_PATTERN `.*BTS.*`) | 3.3.2.2 R.4.1.1: sample type defaults to QC "if R.3.1.1 is containing BTS"; 3.1.1.3: accession `BTS` sends ORG sample type `QC` |

The Bridge matches the pattern ignoring case, so an accession containing `bts` in any case is a
control. The MBT's own rule is "containing BTS"; whether it ignores case is not stated.

Left out of the profile:

- `QC-` and `CTRL-` prefixes and the regex `^(QC|CTRL|BTS|ATCC).*`. The spec calls these the CPHL
  convention (spec section 5). They are site rules for the connection.
- ORG sample type `QC` at R.4.6. It is the vendor's own QC marker, but recognition rules read only
  the accession and the O record (see "Does not fit").

## Site-specific, not in the profile

- The TCP port. MBT ASTM 4.5 fixes none; the site sets it in the MBT ASTM import tool and the
  export URI (spec section 1, setup guide section 2).
- The `project2lims.xsl` configuration and the export trigger (setup guide section 2).

## Aggregation

`BY_SPECIMEN` with a 10 second window, from spec section 6 (5 to 10 seconds). MBT ASTM 4.5 says
nothing about it. The current Bridge does not act on `aggregationMode`.

## Discrepancies between the spec, Jira and the vendor document

| Topic                    | Spec v1.1 or Jira OGC-323                                    | MBT ASTM 4.5                                                                                     |
| ------------------------ | ------------------------------------------------------------ | ------------------------------------------------------------------------------------------------ |
| version                  | spec: needs v4.3; setup guide: v4.5                          | v4.5, 2023-07-10                                                                                 |
| test codes               | spec: `ORGANISM`, `SCORE`, `MALDI_ID`                        | `ORG` and `PRO` (3.1.1.2); `MALDI_ID` and `SCORE` do not exist                                   |
| organism                 | spec: R.3 organism name                                      | ORG R.4.1 organism code; the name is on PRO R.4.2                                                |
| score                    | spec: R.3 of a `SCORE` record; Jira: PRO R.4.2               | PRO R.4.4 (`R.4.1.4`), 0 to 3.0, negative scores rounded to 0                                    |
| qualitative probability  | Jira: PRO R.4.1                                              | PRO R.4.3 (`R.4.1.3`)                                                                            |
| consistency              | Jira: ORG R.7                                                | ORG R.4.3 (`R.4.1.3`)                                                                            |
| sample type              | Jira: O.16 STD/QC/BC/MYC/FUNGI; spec: O.16 `MycobacteriaSample` | ORG R.4.6 in the result message. O.16 is the specimen type only in the LIMS's patient query answer (3.2.2.2). `MycobacteriaSample` and `Bts` are CSV worklist values (spec, CSV mode) |
| QC                       | Jira: O.16 `QC`, BTS, E. coli DH5alpha, score >= 2.000       | ORG R.4.6 `QC`; accession containing `BTS`. DH5alpha and the 2.000 cut-off are not in the document |
| header                   | spec: H.5 sender `MBT Compass IVD^Bruker`                    | H.4 user and host, H.5 run name, H.6 run description; no instrument name (3.1.1.2)               |
| patient                  | spec: P.3 patient ID                                         | P.3 run UUID ^ sample UUID; no patient data (3.1)                                                |
| comments                 | spec: C record with runner-up candidates                     | no C record in the result message; runner-ups are further PRO records                            |

Because the header names no instrument, `identifier_pattern` is `.*`: it never rules the MBT out,
and the connection's `senderId` field is left out, since H.5 is the run name.

## Not verified, and not in the profile

- **`PRO` (score and hit list).** No LOINC code for a MALDI-TOF identification score was found;
  none proposed. Left undeclared, so OpenELIS holds it.
- **Sepsityper runs.** On sample type `BC` the identification comes from a positive blood culture,
  not an isolate, so LOINC 76346-6's system (Isolate) does not strictly hold. The Bridge cannot
  tell these runs apart (R.4.6 is not readable). If the lab runs Sepsityper, a second code is
  needed; none is proposed here.
- **Score thresholds** (>= 2.00 secure species, 1.70 to 1.99 genus, < 1.70 no reliable ID; spec
  section 4). Not in MBT ASTM 4.5, which gives only the `+++` to `-` categories with colours.
- **Organism code system.** "Lab specific look-up"; NCBI taxonomy only in the example. Confirm what
  the CPHL transform emits (spec open items).
- **CSV results export.** Its columns are set by `project2lims.xsl` with `outputType=CSV` and are
  not documented (spec, CSV mode). No FILE profile is written.

## Does not fit the profile model

- **Several samples in one message.** The 3.1.1.3 example sends seven P and O blocks in one
  message. The Bridge reads an ASTM message as one sample, under the accession of its last O
  record, so every result would land on the last accession. Needed: split an ASTM message per P
  (or per O) before parsing, as the HL7 path splits per PID. This blocks live use.
- **Isolates.** One accession can have several isolations (R.3.5, isolation sequence number).
  Their ORG records share code and sub-identity, so they cannot be told apart. Needed: a Bridge
  isolate key part, and the OpenELIS AMR isolate model (OGC-782) to attach the organism to.
- **Hit list.** PRO records repeat per match (R.3.6, match number) with organism name, score and
  qualitative probability. The Bridge cannot read the match number, so the hits are
  indistinguishable, and the score cannot be read as a number (see "Where each part sits").
  Needed: per-record-type result parts, or a sub-identity drawn from R.3.6.
- **ORG detail fields.** Mixed-culture species (R.4.4), project type `RUO` or `IVD` (R.4.5; RUO is
  assumed when absent), sample type (R.4.6), MBT validation flag (R.4.7) and subtyping (R.4.8,
  R.4.9; the typed result "may supersede the species") have no result part and are dropped.
- **QC by sample type.** Recognition rules see only the accession and the O record's fields, not
  R.4.6. Needed: a rule that reads the result record.
- **Queries.** The MBT asks the LIMS for patient data (3.2, display only, never stored), for a
  measuring task, the target plate layout of accessions by position (3.3), and for a task list
  (3.4). The Bridge answers every query with "no information" (`AstmHostQuery`), and OpenELIS has
  no MALDI target plate model. The MBT always connects as client (section 2) and never accepts a
  connection from the LIMS, so no order can be pushed to it; the measuring task answer is the only
  way to give it work. `outboundOrders` is false. Needed: a Bridge query responder backed by an
  OpenELIS plate or worklist model.
