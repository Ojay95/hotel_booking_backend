package com.techtide.stay.notification;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Sends email through the Resend HTTP API. */
public class ResendEmailSender implements EmailSender {
    private final RestClient client;
    private final String from;

    /**
     * @param apiKey Resend API key
     * @param from   verified sender address
     */
    public ResendEmailSender(String apiKey, String from) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().requestFactory(factory).baseUrl("https://api.resend.com")
                .defaultHeader("Authorization", "Bearer " + apiKey).build();
        this.from = from;
    }

    /**
     * Posts the message to Resend's {@code /emails} endpoint.
     *
     * @param to      recipient address
     * @param subject subject line
     * @param body    plain-text body
     */
    @Override
    public void send(String to, String subject, String body) {
        client.post().uri("/emails").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("from", from, "to", List.of(to), "subject", subject, "text", body))
                .retrieve().toBodilessEntity();
    }
}
