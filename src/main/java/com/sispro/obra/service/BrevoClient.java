package com.sispro.obra.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Envío de correos por la API web de Brevo (HTTPS, puerto 443). Sirve en Render, cuyo plan gratuito bloquea los puertos SMTP.
 * La clave de API viene solo de la variable de entorno BREVO_API_KEY y nunca se escribe en el log.
 */
@Component
public class BrevoClient {
    private static final URI ENDPOINT = URI.create("https://api.brevo.com/v3/smtp/email");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String apiKey;
    private final String remitente;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public BrevoClient(@Value("${sispro.mail.brevo.api-key:}") String apiKey,
                       @Value("${sispro.mail.from:}") String remitente) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.remitente = remitente == null ? "" : remitente.trim();
    }

    /** Activo solo si hay clave de API y un remitente verificado en Brevo. */
    public boolean activo() { return !apiKey.isEmpty() && !remitente.isEmpty(); }

    public String remitente() { return remitente; }

    public void enviar(String paraCorreo, String paraNombre, String asunto, String html, String texto)
            throws IOException, InterruptedException {
        HttpRequest peticion = HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofSeconds(15))
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(cuerpoJson(remitente, paraCorreo, paraNombre, asunto, html, texto)))
                .build();
        HttpResponse<String> respuesta = http.send(peticion, HttpResponse.BodyHandlers.ofString());
        if (respuesta.statusCode() / 100 != 2) {
            String detalle = respuesta.body() == null ? "" : respuesta.body();
            if (detalle.length() > 300) detalle = detalle.substring(0, 300);
            throw new IOException("Brevo respondió " + respuesta.statusCode() + ": " + detalle);
        }
    }

    static String cuerpoJson(String remitente, String paraCorreo, String paraNombre, String asunto, String html, String texto)
            throws JsonProcessingException {
        String nombre = (paraNombre == null || paraNombre.isBlank()) ? paraCorreo : paraNombre;
        Map<String, Object> cuerpo = Map.of(
                "sender", Map.of("name", "SISPRO-OBRA", "email", remitente),
                "to", List.of(Map.of("email", paraCorreo, "name", nombre)),
                "subject", asunto,
                "htmlContent", html,
                "textContent", texto);
        return JSON.writeValueAsString(cuerpo);
    }
}
