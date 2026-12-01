package mg.instat.rgph4.infrastructure.config;

import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;

import java.time.Duration;

/** Cache Redis du reporting : 2 minutes, vidé à chaque affectation, publication ou décision. */
@Configuration
public class ConfigCache {
    @Bean
    RedisCacheManagerBuilderCustomizer personnaliserCache() {
        return b -> b.withCacheConfiguration("reporting",
                RedisCacheConfiguration.defaultCacheConfig().entryTtl(Duration.ofMinutes(2)).prefixCacheNameWith("rgph4:"));
    }
}
