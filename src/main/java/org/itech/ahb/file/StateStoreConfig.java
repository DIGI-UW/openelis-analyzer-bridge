package org.itech.ahb.file;

import java.nio.file.Paths;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The {@link SqliteFileStateStore} the file watcher keeps its per-file rows in, at
 * {@code bridge.file.state-store-path}. Absent when {@code bridge.file.enabled} is false.
 */
@Configuration
@ConditionalOnProperty(prefix = "bridge.file", name = "enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class StateStoreConfig {

    @Bean(destroyMethod = "close")
    public SqliteFileStateStore fileStateStore(FileConfig fileConfig) {
        String path = fileConfig.getStateStorePath();
        log.info("Initializing SqliteFileStateStore at {}", path);
        return new SqliteFileStateStore(Paths.get(path));
    }
}
