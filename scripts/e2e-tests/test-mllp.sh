#!/bin/bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-support.sh"

connection_id="${MINDRAY_CONNECTION_ID:?MINDRAY_CONNECTION_ID is required}"

# The deployment owns the shared MLLP port. The saved analyzer has no incoming-port setting.
bridge_api "${BRIDGE_API_URL}/connections/${connection_id}" | jq --exit-status '
    .actualRuntimeState == "ACTIVE"
    and .activeRuntimeRef.configRevision == .configRevision
    and all(.fields[]; .key != "port")' >/dev/null

echo "Replaying Mindray's BC-5380 analysis result message through analyzer-mock..."
# The mock sends one MLLP frame and counts the message as pushed when the Bridge acknowledges it.
# The acknowledgement follows durable receipt, not delivery, so delivery is asserted on the
# OpenELIS stub below.
curl --silent --show-error --fail-with-body \
    --request POST \
    --header 'Content-Type: application/json' \
    --data '{"destination":"mllp://openelis-analyzer-bridge:2575","sample_id":"DEV01260000000000201"}' \
    "${ANALYZER_MOCK_URL}/simulate/fixture/mindray_bc5380_hl7/cbc/analysis-result" \
    | jq --exit-status '.pushed == 1' >/dev/null

assert_normalized_capture "${connection_id}" "mindray-bc5380" "6690-2" "MLLP"
echo "Mindray HL7 result reached the normalized OpenELIS contract."

body="$(wait_for_normalized_capture "${connection_id}" | jq --raw-output '.request.body')"
jq --exit-status '
    [.entry[].resource | select(.resourceType == "Observation")] as $count
    | any($count[];
        any(.code.coding[]?; .code == "6690-2")
        and .valueQuantity.value == 9.81 and .valueQuantity.unit == "10*9/L"
        and .referenceRange[0].low.value == 4 and .referenceRange[0].high.value == 10)
      and all($count[]; all(.code.coding[]?; .code != "08001" and .code != "15001"))
' <<<"${body}" >/dev/null
echo "Mindray count delivered the white cell count with its unit and range, and no instrument setting or histogram line as a result."
