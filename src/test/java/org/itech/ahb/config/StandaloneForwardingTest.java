package org.itech.ahb.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.util.Map;
import java.util.Properties;
import org.itech.ahb.config.properties.HTTPForwardServerConfigurationProperties;
import org.itech.ahb.outbox.FhirDeliveryClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.FileSystemResource;

class StandaloneForwardingTest {

  @EnableConfigurationProperties(HTTPForwardServerConfigurationProperties.class)
  static class Forwarding {}

  @Test
  void composeDestinationOverridesThePackagedDefaultForHealthAndResults() {
    String prefix = "services.openelis-analyzer-bridge.environment.";
    Properties compose = yaml("docker-compose.yml");
    String key = compose
      .stringPropertyNames()
      .stream()
      .filter(name -> name.startsWith(prefix) && compose.getProperty(name).startsWith("${OPENELIS_URL:?"))
      .findFirst()
      .orElseThrow()
      .substring(prefix.length());
    String base = "https://lab.example.org:9443/tenant/api/OpenELIS-Global";

    new ApplicationContextRunner()
      .withUserConfiguration(Forwarding.class)
      .withInitializer(context -> {
        var sources = context.getEnvironment().getPropertySources();
        sources.replace("systemEnvironment", new SystemEnvironmentPropertySource("systemEnvironment", Map.of(key, base)));
        sources.addLast(new PropertiesPropertySource("configuration.yml", yaml("configuration.yml")));
      })
      .run(context -> {
        var destination = context.getBean(HTTPForwardServerConfigurationProperties.class);
        assertEquals(URI.create(base + "/health"), destination.resolve("/health"));
        assertEquals(URI.create(base + "/analyzer/fhir"), new FhirDeliveryClient(destination).targetUri());
      });
  }

  private static Properties yaml(String file) {
    var loader = new YamlPropertiesFactoryBean();
    loader.setResources(new FileSystemResource(file));
    return loader.getObject();
  }
}
