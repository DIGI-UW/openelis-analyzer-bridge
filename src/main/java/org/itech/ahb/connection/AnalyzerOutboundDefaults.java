package org.itech.ahb.connection;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** The destination port for a connection and profile that name none. */
@Data
@ConfigurationProperties(prefix = "bridge.outbound-defaults")
public class AnalyzerOutboundDefaults {

  private int astmPort = 12001;
  private int hl7Port = 2575;
}
