package rs.ac.singidunum.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import rs.ac.singidunum.csfloat.CsfloatApiClient;

@Configuration
public class CacheWarmup {
    private static final Logger log = LoggerFactory.getLogger(CacheWarmup.class);

    // pokrene se jednom na startu i popuni keš za početnu
    @Bean
    ApplicationRunner warmHome(CsfloatApiClient client) {
        return args -> {
            try {
                client.getListings(0, 50, "most_recent", false);
                client.getListings(0, 50, "best_deal",  false);
                log.info("CSFloat cache prewarmed for home (most_recent & best_deal).");
            } catch (Exception e) {
                log.warn("Warmup failed: {}", e.toString());
            }
        };
    }

    // povremeno osvežavanje (vrednost promenljiva preko property-ja)
    @Scheduled(fixedDelayString = "${app.csfloat.refresh-ms:300000}") // default 5 min
    public void periodicRefresh(CsfloatApiClient client) {
        try {
            client.getListings(0, 50, "most_recent", false);
            client.getListings(0, 50, "best_deal",  false);
            log.debug("Periodic CSFloat refresh done.");
        } catch (Exception e) {
            log.debug("Periodic refresh skipped: {}", e.toString());
        }
    }
}
