#!/bin/bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "${SCRIPT_DIR}/test-support.sh"

connection_id="${GENEXPERT_CONNECTION_ID:?GENEXPERT_CONNECTION_ID is required}"

echo "Replaying Cepheid's HIV-1 viral load message through analyzer-mock..."
# Cepheid's message reports a test completed in November 2022, long before it is sent, so the
# delivered time cannot be mistaken for the time of receipt.
curl --silent --show-error --fail-with-body \
    --request POST \
    --header 'Content-Type: application/json' \
    --data '{"destination":"tcp://openelis-analyzer-bridge:12001","sample_id":"DEV01260000000000101"}' \
    "${ANALYZER_MOCK_URL}/simulate/fixture/genexpert_astm/hivvl/quantified" \
    | jq --exit-status '.pushed == 1' >/dev/null

assert_normalized_capture "${connection_id}" "cepheid-genexpert-astm" "HIVVL" "TCP"
echo "GeneXpert ASTM result reached the normalized OpenELIS contract."

# The bridge runs with TZ=Pacific/Port_Moresby (UTC+10, no daylight saving).
expected_time="2022-11-15T08:40:08+10:00"
body="$(wait_for_normalized_capture "${connection_id}" | jq --raw-output '.request.body')"
jq --exit-status '
    [.entry[].resource | select(.resourceType == "Observation")] as $panel
    | any($panel[]; .valueQuantity.value == 1009.64 and .valueQuantity.unit == "copies/mL"
        and .referenceRange[0].low.value == 40 and .referenceRange[0].high.value == 10000000)
      and any($panel[]; .valueQuantity.value == 3 and .referenceRange[0].low.value == 1.6
        and .referenceRange[0].high.value == 7)
      and any($panel[]; .valueQuantity.value == -6.2)
' <<<"${body}" >/dev/null
echo "GeneXpert panel delivered the expected concentration, units, reference ranges, log and signed delta."

if ! jq --exit-status --arg expected "${expected_time}" \
    '[.entry[].resource | select(.resourceType == "Observation") | .effectiveDateTime | select(. != null)]
        | length > 0 and all(. == $expected)' <<<"${body}" >/dev/null; then
    echo "FAIL: expected every timed GeneXpert observation to carry the instrument's completion time ${expected_time}" >&2
    echo "      Times near now mean the receipt time replaced the instrument's (R.13 of Cepheid's message)." >&2
    jq '[.entry[].resource | select(.resourceType == "Observation") | {code: .code.coding[0].code, effectiveDateTime}]' <<<"${body}" >&2
    exit 1
fi
# Cepheid times the test's own records (R.12, R.13); its analyte and control records carry no
# time, and none is invented for them.
echo "GeneXpert result carries the instrument's completion time (${expected_time})."

# The mock keeps both queries on one socket. Requiring both replies exercises the
# Bridge receive loop as well as its no-orders reply; a closed connection or a
# cancelled query must not pass as a successful exchange.
echo "Sending two GeneXpert host queries on one connection..."
query_reply="$(curl --silent --show-error --fail-with-body \
    --request POST \
    --header 'Content-Type: application/json' \
    --data '{"destination":"tcp://openelis-analyzer-bridge:12001","specimen_ids":["HOST-QUERY-1","HOST-QUERY-2"],"sender_id":"ACCEPTANCE","reply_timeout_seconds":10}' \
    "${ANALYZER_MOCK_URL}/simulate/host-query/genexpert_astm")"
if ! jq --exit-status '
    .status == "completed" and .error == null
    and ([.results[].specimen_id] == ["HOST-QUERY-1", "HOST-QUERY-2"])
    and all(.results[];
        .no_orders == true and .orders == []
        and (.reply | length == 2)
        and (.reply[0] | split("|") | .[0] == "H" and .[9] == "ACCEPTANCE^GeneXpert^6.2")
        and .reply[1] == "L|1|I")' <<<"${query_reply}" >/dev/null; then
    echo "FAIL: expected both host queries to receive addressed no-orders replies: ${query_reply}" >&2
    exit 1
fi
echo "Both GeneXpert host queries received addressed no-orders replies on the same connection."
