# Install a standalone Analyzer Bridge

Use the Bridge bundled with OpenELIS when it can reach the instruments and files.
A separate Bridge can sit on a lab network with the instruments while OpenELIS
runs centrally. Confirm both routes with the network administrator.

| Initiator | Destination | Purpose |
| --- | --- | --- |
| Instrument | Lab host, TCP 12000 by default | ASTM LIS1-A results. The internal port is 12001. |
| OpenELIS | Lab host, HTTPS 8442 by default | Pairing, profiles, connections and probes |
| Bridge | OpenELIS HTTPS base URL | Health and result delivery with the Bridge client certificate |

Allow only the appropriate private peers. A proxy terminating HTTPS may hide
the client certificate. Use a route that preserves it through to OpenELIS.
Access to the browser login page alone cannot establish this. A lab allowing
only outbound connections needs a management route before pairing.

The current package pins a **development candidate** by its multi-platform
digest. Use synthetic data for validation. Confirm the released image digest
before production use. Each installation needs a separate state volume.
Never clone an existing Bridge identity to a second site.

## Install

1. Extract the Bridge package into a stable directory on a host
   with Docker Compose v2. Copy `.env.example` to `.env`. The package uses a
   published image. No OpenELIS checkout or local build is needed.
2. Set `OPENELIS_URL` to the full application base, for example
   `https://lis.example.org:8443/api/OpenELIS-Global`. The Bridge appends
   `/health` and `/analyzer/fhir`. Set `BRIDGE_BIND_ADDRESS` to the private
   lab interface reachable from OpenELIS. The default is loopback only.
3. Create `imports` alongside the Compose file or set `BRIDGE_IMPORT_DIRECTORY`
   to an existing readable folder. The service reads it as user 9257.
4. Run `docker compose config --quiet`, then `docker compose up -d`.
   Read the one-use pairing code and SHA-256 fingerprint on the trusted host
   with `docker compose logs openelis-analyzer-bridge`. Keep the code private.
5. In OpenELIS, a Global Admin opens Analyzers. On versions supporting multiple
   Bridges, add the lab Bridge by name and private HTTPS address, then enter
   the code and fingerprint. For single-Bridge versions supporting fingerprint
   verification, configure `ANALYZER_BRIDGE_URL` with the lab address and leave
   the bundled certificate file and automatic code unset. Do not replace a
   working pairing to add a second Bridge on those versions.
6. Check the pairing in OpenELIS. A running container can report unhealthy
   until forwarding succeeds. If unreachable, check the bind address, host
   port and both network directions. For a fingerprint mismatch, verify the
   identity on the host before pairing again. Never turn off TLS verification.

## Try a setup sample

Add an analyzer on this Bridge using Thermo Fisher QuantStudio QS5/QS7. Set
the directory to `/data/analyzer-imports` and start receiving setup samples.
Copy [the synthetic workbook](../examples/quantstudio-demo.xlsx) into the
host import folder. Check setup samples for `BRIDGE-DEMO-001`, target
`VIH-1`, quantity `1009.64` and no internal-control warning. On Verify, the
received value should be a number with a blank Units cell. This workbook
has no units column. The profile specifies `copies/mL` for this target.
Reopen Verify and check that the value is retained. Leave routine activation off.

The path in OpenELIS is the path the Bridge process sees. With the Compose
package, use the container path above even if the host folder is on Windows.
For a Bridge running directly on Windows with a configured import root such
as `C:/Lab/Imports`, enter an absolute folder under that root, for example
`C:\Lab\Imports\QS5`. A drive-relative path such as `C:QS5` is invalid.

For an ASTM instrument use the lab host address and the **published** port
(`BRIDGE_ASTM_PORT`, default 12000). Enter the instrument source address in
the analyzer setup. Listener readiness alone does not prove receipt.

## Pair again

If the Bridge has already paired, set a fresh `BRIDGE_PAIRING_CODE` in the
protected `.env` file and run `docker compose up -d` to apply it. Verify the
fingerprint locally. Use **Pair again** on the correct named Bridge. Clear the
code and apply the environment again after successful pairing. Keep logs and
rendered configuration private.

## Restart and upgrade

Keep the Compose project name, `.env`, import directory and `bridge-data`
volume. Before upgrading, check pending deliveries, stop the service and back
up the volume securely. Replace the release files, compare the environment
example and run `docker compose up -d` again. Check pairing and pending
deliveries. Never remove the state volume during recreation. If upgrading from
the old standalone Compose file, explicitly set the destination, private
interface, import directory and any non-default ports first.
