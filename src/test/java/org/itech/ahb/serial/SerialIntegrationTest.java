package org.itech.ahb.serial;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import ca.uhn.fhir.context.FhirContext;
import com.fazecast.jSerialComm.SerialPort;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Device;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Specimen;
import org.itech.ahb.fhir.TestReadings;
import org.itech.ahb.outbox.OutboxState;
import org.itech.ahb.outbox.OutboxTestSupport;
import org.itech.ahb.config.properties.HTTPForwardServerConfigurationProperties;
import org.itech.ahb.connection.AnalyzerRuntimeRegistry;
import org.itech.ahb.connection.SerialConnectionSettings;
import org.itech.ahb.normalizer.AnalyzerIdentifier;
import org.itech.ahb.normalizer.MessageNormalizer;
import org.itech.ahb.profile.AstmResultRecordSelection;
import org.itech.ahb.profile.ControlResultRecognition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Integration tests for serial port communication.
 * <p>
 * These tests require either:
 * <ul>
 *   <li>Physical serial ports (for hardware testing)</li>
 *   <li>Virtual serial ports via socat (for CI/CD)</li>
 *   <li>Docker environment with virtual serial port setup</li>
 * </ul>
 * </p>
 * <p>
 * To run with virtual serial ports:
 * <pre>
 * # Create virtual serial port pair:
 * socat -d -d pty,raw,echo=0,link=/tmp/vserial0 pty,raw,echo=0,link=/tmp/vserial1 &
 *
 * # Set environment variable:
 * export SERIAL_TEST_PORT=/tmp/vserial0
 * export SERIAL_TEST_PORT_PAIR=/tmp/vserial1
 *
 * # Run tests:
 * mvn test -Dtest=SerialIntegrationTest
 * </pre>
 * </p>
 * <p>
 * For Docker-based testing, use docker-compose-serial-test.yml
 * </p>
 */
class SerialIntegrationTest {

    // Environment variables for test configuration
    private static final String SERIAL_PORT_ENV = "SERIAL_TEST_PORT";
    private static final String SERIAL_PORT_PAIR_ENV = "SERIAL_TEST_PORT_PAIR";

    private HttpServer httpServer;
    private int serverPort;
    private List<ReceivedMessage> receivedMessages;
    private CountDownLatch messageLatch;

    @BeforeEach
    void setUp() throws IOException {
        receivedMessages = new ArrayList<>();
        messageLatch = new CountDownLatch(1);

        // Start embedded HTTP server to receive forwarded messages
        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = httpServer.getAddress().getPort();

        // Set up handler to capture messages
        httpServer.createContext("/api/OpenELIS-Global/analyzer/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            boolean hasSourceHeaders = exchange.getRequestHeaders().keySet().stream()
                .map(String::toLowerCase)
                .anyMatch(name -> name.startsWith("x-source-") || name.equals("x-analyzer-id"));

            String body;
            try (InputStream is = exchange.getRequestBody()) {
                body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }

            receivedMessages.add(new ReceivedMessage(path, body, contentType, hasSourceHeaders));

            exchange.sendResponseHeaders(200, 2);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write("OK".getBytes(StandardCharsets.US_ASCII));
            }
            messageLatch.countDown();
        });

        httpServer.start();
    }

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    /**
     * Tests that require virtual serial ports created via socat.
     * <p>
     * These tests are skipped unless SERIAL_TEST_PORT environment variable is set.
     * </p>
     */
    @Nested
    @DisplayName("Virtual Serial Port Tests")
    @EnabledIfEnvironmentVariable(named = SERIAL_PORT_ENV, matches = ".+")
    class VirtualSerialPortTests {

        private String testPort;
        private String testPortPair;
        private SerialPortListener listener;
        private OutboxTestSupport outbox;
        @TempDir Path directory;

        @BeforeEach
        void setUp() {
            testPort = System.getenv(SERIAL_PORT_ENV);
            testPortPair = System.getenv(SERIAL_PORT_PAIR_ENV);
        }

        @AfterEach
        void tearDown() {
            if (listener != null) {
                listener.stopAll();
            }
            if (outbox != null) outbox.close();
        }

        @Test
        @DisplayName("Should receive ASTM message via virtual serial port")
        void shouldReceiveASTMViaVirtualSerialPort() throws Exception {
            assumeTrue(testPort != null, "SERIAL_TEST_PORT not set");
            assumeTrue(testPortPair != null, "SERIAL_TEST_PORT_PAIR not set");

            HTTPForwardServerConfigurationProperties httpConfig = new HTTPForwardServerConfigurationProperties();
            httpConfig.setUri(java.net.URI.create("http://127.0.0.1:" + serverPort + "/api/OpenELIS-Global"));

            SerialMessageHandler handler = normalizedHandler(httpConfig, "ASTM");

            listener = new SerialPortListener(handler);
            listener.start(
                "serial-it",
                "connection:serial-it",
                "TEST-ANALYZER",
                testPort,
                serialSettings("ASTM")
            );

            // Send ASTM message via the paired port
            sendASTMMessage(testPortPair);

            // Wait for message to be received
            boolean received = messageLatch.await(10, TimeUnit.SECONDS);
            assertTrue(received, () -> "Expected delivery to the receiver, outbox states: " + outbox.store.countsByState());

            // Verify message
            assertDelivery("ASTM");
        }

        @Test
        @DisplayName("Should receive HL7 message via virtual serial port")
        void shouldReceiveHL7ViaVirtualSerialPort() throws Exception {
            assumeTrue(testPort != null, "SERIAL_TEST_PORT not set");
            assumeTrue(testPortPair != null, "SERIAL_TEST_PORT_PAIR not set");

            HTTPForwardServerConfigurationProperties httpConfig = new HTTPForwardServerConfigurationProperties();
            httpConfig.setUri(java.net.URI.create("http://127.0.0.1:" + serverPort + "/api/OpenELIS-Global"));

            SerialMessageHandler handler = normalizedHandler(httpConfig, "HL7");

            listener = new SerialPortListener(handler);
            listener.start(
                "serial-it",
                "connection:serial-it",
                "TEST-ANALYZER",
                testPort,
                serialSettings("HL7")
            );

            // Send HL7 message
            sendHL7Message(testPortPair);

            boolean received = messageLatch.await(10, TimeUnit.SECONDS);
            assertTrue(received, () -> "Expected delivery to the receiver, outbox states: " + outbox.store.countsByState());

            assertDelivery("HL7");
        }

        private void assertDelivery(String protocol) {
            assertEquals(1, receivedMessages.size());
            ReceivedMessage msg = receivedMessages.get(0);
            assertEquals("/api/OpenELIS-Global/analyzer/fhir", msg.path);
            assertEquals("application/fhir+json", msg.contentType);
            assertFalse(msg.hasSourceHeaders);
            Bundle bundle = FhirContext.forR4Cached().newJsonParser().parseResource(Bundle.class, msg.body);
            assertEquals(Bundle.BundleType.TRANSACTION, bundle.getType());
            Device device = bundle.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                    .filter(Device.class::isInstance).map(Device.class::cast).findFirst().orElseThrow();
            assertTrue(device.getIdentifier().stream().anyMatch(id -> "bridge-serial-it".equals(id.getValue())));
            String extensions = "https://openelis-global.org/fhir/StructureDefinition/";
            assertEquals(protocol, device.getExtensionByUrl(extensions + "analyzer-source-protocol").getValue().primitiveValue());
            var specimen = bundle.getEntry().stream().filter(e -> e.getResource() instanceof Specimen)
                    .findFirst().orElseThrow();
            assertEquals("12345", ((Specimen) specimen.getResource()).getIdentifierFirstRep().getValue());
            var observations = bundle.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                    .filter(Observation.class::isInstance).map(Observation.class::cast).toList();
            assertEquals(1, observations.size());
            Observation result = observations.get(0);
            assertEquals("WBC", result.getCode().getCodingFirstRep().getCode());
            assertEquals("7.5", result.getValueQuantity().getValue().toPlainString());
            assertEquals(specimen.getFullUrl(), result.getSpecimen().getReference());
            assertEquals("SERIAL", result.getExtensionByUrl(extensions + "analyzer-source-transport").getValue().primitiveValue());
            org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(5)).untilAsserted(() ->
                    assertEquals(1, outbox.store.countsByState().getOrDefault(OutboxState.DELIVERED, 0)));
        }

        private SerialMessageHandler normalizedHandler(
                HTTPForwardServerConfigurationProperties httpConfig, String protocol) {
            AnalyzerRuntimeRegistry registry = new AnalyzerRuntimeRegistry();
            AnalyzerRuntimeRegistry.AnalyzerEntry entry = new AnalyzerRuntimeRegistry.AnalyzerEntry();
            entry.setId("TEST-ANALYZER");
            entry.setBridgeConnectionId("bridge-serial-it");
            entry.setProfileId("site.serial-it");
            entry.setProfileRevision(1);
            entry.setExpectedProtocol(protocol);
            entry.setInboundTransport("RS-232");
            entry.setControlResultRecognition(ControlResultRecognition.none());
            entry.setRecognitionFingerprint("sha256:" + "0".repeat(64));
            if ("ASTM".equals(protocol)) {
                entry.setAstmResultRecordSelection(AstmResultRecordSelection.all());
            }
            entry.setResultReading(
                "ASTM".equals(protocol) ? TestReadings.astmWithANumberAsTheWholeValue() : TestReadings.hl7());
            registry.register("connection:serial-it", entry);
            outbox = OutboxTestSupport.create(directory, httpConfig, registry).startDispatcher();
            MessageNormalizer normalizer = outbox.normalizer(new AnalyzerIdentifier(registry), null);
            return new SerialMessageHandler(normalizer);
        }

        /**
         * Sends an ASTM message via a serial port.
         */
        private void sendASTMMessage(String portPath) throws Exception {
            SerialPort port = openPeer(portPath);
            try {
                // ASTM protocol: ENQ
                assertEquals(1, port.writeBytes(new byte[]{0x05}, 1));
                assertEquals(0x06, readByte(port), "ASTM enquiry acknowledgment");

                // Send frame: <STX><FN><data><ETX><checksum><CR><LF>
                String text = "H|\\^&|||TEST|||||||P|1\rP|1||PATIENT-1\r"
                        + "O|1|12345\rR|1|^^^WBC|7.5|10*3/uL\rL|1|N";
                byte[] frame = buildASTMFrame(1, text, true);
                assertEquals(frame.length, port.writeBytes(frame, frame.length));
                assertEquals(0x06, readByte(port), "ASTM frame acknowledgment");

                // Send EOT
                assertEquals(1, port.writeBytes(new byte[]{0x04}, 1));

            } finally {
                port.closePort();
            }
        }

        /**
         * Sends an HL7 message via a serial port using MLLP framing.
         */
        private void sendHL7Message(String portPath) throws Exception {
            SerialPort port = openPeer(portPath);
            try {
                String hl7 = "MSH|^~\\&|TEST|LAB|OPENELIS|LAB|20260205120000||ORU^R01|MSG001|P|2.5.1\r" +
                            "PID|1||PATIENT-1\r" +
                            "OBR|1||12345|CBC\r" +
                            "OBX|1|NM|WBC||7.5|10^3/uL";

                // MLLP: <VT>message<FS><CR>
                byte[] message = new byte[hl7.length() + 3];
                message[0] = 0x0B;  // VT
                System.arraycopy(hl7.getBytes(), 0, message, 1, hl7.length());
                message[hl7.length() + 1] = 0x1C;  // FS
                message[hl7.length() + 2] = 0x0D;  // CR

                assertEquals(message.length, port.writeBytes(message, message.length));
                assertEquals(0x0B, readByte(port), "HL7 acknowledgment start");
                ByteArrayOutputStream response = new ByteArrayOutputStream();
                int next;
                while ((next = readByte(port)) != 0x1C) response.write(next);
                assertEquals(0x0D, readByte(port), "HL7 acknowledgment terminator");
                assertTrue(response.toString(StandardCharsets.UTF_8).contains("\rMSA|AA|MSG001\r"));
            } finally {
                port.closePort();
            }
        }

        private SerialPort openPeer(String portPath) {
            SerialPort port = SerialPort.getCommPort(portPath);
            port.setBaudRate(9600);
            port.setComPortTimeouts(SerialPort.TIMEOUT_READ_BLOCKING | SerialPort.TIMEOUT_WRITE_BLOCKING, 3000, 3000);
            assertTrue(port.openPort(), "Could not open test peer " + portPath);
            return port;
        }

        private int readByte(SerialPort port) {
            byte[] one = new byte[1];
            assertEquals(1, port.readBytes(one, 1), "Timed out waiting for a serial acknowledgment");
            return Byte.toUnsignedInt(one[0]);
        }

        private byte[] buildASTMFrame(int frameNumber, String text, boolean isFinal) {
            byte terminator = isFinal ? (byte) 0x03 : (byte) 0x17;
            int checksum = 0;
            checksum += (byte) Character.forDigit(frameNumber % 8, 10);
            for (byte b : text.getBytes()) {
                checksum += b;
            }
            checksum += terminator;
            checksum %= 256;
            String checksumStr = String.format("%02X", checksum);

            byte[] frame = new byte[1 + 1 + text.length() + 1 + 2 + 2];
            int pos = 0;
            frame[pos++] = 0x02;  // STX
            frame[pos++] = (byte) Character.forDigit(frameNumber % 8, 10);
            System.arraycopy(text.getBytes(), 0, frame, pos, text.length());
            pos += text.length();
            frame[pos++] = terminator;
            frame[pos++] = (byte) checksumStr.charAt(0);
            frame[pos++] = (byte) checksumStr.charAt(1);
            frame[pos++] = 0x0D;  // CR
            frame[pos] = 0x0A;    // LF
            return frame;
        }
    }

    private static SerialConnectionSettings serialSettings(String protocol) {
        return new SerialConnectionSettings(
            protocol,
            9600,
            8,
            1,
            "NONE",
            "NONE",
            1000,
            30000,
            5000,
            -1,
            true,
            true
        );
    }

    /**
     * Record for capturing received messages.
     */
    private record ReceivedMessage(
        String path,
        String body,
        String contentType,
        boolean hasSourceHeaders
    ) {}
}
