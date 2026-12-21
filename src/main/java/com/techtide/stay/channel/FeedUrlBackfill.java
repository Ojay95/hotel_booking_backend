package com.techtide.stay.channel;

import com.techtide.stay.payment.CredentialCryptoService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * At startup, encrypts any feed URL still stored in plaintext and clears the plaintext column.
 * Safe to run on every start and on several instances at once: each update only touches rows still unencrypted.
 */
@Component
public class FeedUrlBackfill implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(FeedUrlBackfill.class);
    private final JdbcTemplate jdbc;
    private final CredentialCryptoService crypto;

    /**
     * @param jdbc   JDBC access
     * @param crypto encryption service
     */
    public FeedUrlBackfill(JdbcTemplate jdbc, CredentialCryptoService crypto) {
        this.jdbc = jdbc;
        this.crypto = crypto;
    }

    /**
     * @param args ignored
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT id, import_ical_url FROM ota_connections
                    WHERE feed_url_encrypted IS NULL AND import_ical_url IS NOT NULL AND import_ical_url <> ''
                    """);
            for (Map<String, Object> row : rows) {
                String url = (String) row.get("import_ical_url");
                jdbc.update("""
                        UPDATE ota_connections SET feed_url_encrypted = ?, feed_url_hint = ?, import_ical_url = NULL
                        WHERE id = ? AND feed_url_encrypted IS NULL
                        """, crypto.encrypt(url.trim()), FeedUrlService.hint(url), (UUID) row.get("id"));
            }
            if (!rows.isEmpty()) {
                log.info("Encrypted {} iCal feed URL(s) that were stored in plaintext", rows.size());
            }
        } catch (RuntimeException e) {
            // Never block startup; the sync code still reads the legacy column until this succeeds.
            log.error("Could not encrypt legacy iCal feed URLs: {}", e.toString());
        }
    }
}
