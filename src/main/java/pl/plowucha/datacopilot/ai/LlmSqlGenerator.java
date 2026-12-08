package pl.plowucha.datacopilot.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;

/**
 * Generator SQL wykorzystujący model LLM przez standardowy {@link HttpClient} (Java 17)
 * oraz Jackson {@link ObjectMapper} do serializacji i parsowania odpowiedzi JSON.
 */
public class LlmSqlGenerator implements SqlGeneratorStrategy {

    private static final String DEFAULT_API_URL = "https://api.openai.com/v1/chat/completions";
    private static final String DEFAULT_MODEL = "gpt-4o-mini";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(25);

    private final String apiKey;
    private final String apiUrl;
    private final String model;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public LlmSqlGenerator() {
        this(
                resolveApiKey(),
                resolveEnv("LLM_API_URL", DEFAULT_API_URL),
                resolveEnv("LLM_MODEL", DEFAULT_MODEL),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        );
    }

    public LlmSqlGenerator(String apiKey, String apiUrl, String model, HttpClient httpClient) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.apiUrl = Objects.requireNonNull(apiUrl, "apiUrl nie może być null");
        this.model = Objects.requireNonNull(model, "model nie może być null");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient nie może być null");
        this.objectMapper = new ObjectMapper();
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public String generateSql(String naturalLanguageQuestion, String schemaDescription) {
        if (!isConfigured()) {
            throw new IllegalStateException("Brak klucza API LLM (ustaw zmienną środowiskową OPENAI_API_KEY lub LLM_API_KEY).");
        }
        if (naturalLanguageQuestion == null || naturalLanguageQuestion.isBlank()) {
            throw new IllegalArgumentException("Pytanie użytkownika nie może być puste.");
        }

        try {
            String requestBody = buildRequestBody(naturalLanguageQuestion, schemaDescription);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Błąd odpowiedzi API LLM (HTTP " + response.statusCode() + "): " + response.body());
            }

            return extractSqlFromResponse(response.body());
        } catch (IOException e) {
            throw new IllegalStateException("Błąd komunikacji z API LLM: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Przerwano oczekiwanie na odpowiedź API LLM.", e);
        }
    }

    @Override
    public String getStrategyName() {
        return "LLM (" + model + ")";
    }

    private String buildRequestBody(String question, String schemaDescription) throws IOException {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", model);
        root.put("temperature", 0.0);

        ArrayNode messages = root.putArray("messages");

        ObjectNode systemMessage = messages.addObject();
        systemMessage.put("role", "system");
        systemMessage.put("content", """
                Jesteś asystentem SQL dla bazy H2.
                Na podstawie podanego schematu wygeneruj WYŁĄCZNIE jedno poprawne zapytanie SQL typu SELECT.
                Nie dodawaj żadnych wyjaśnień, komentarzy ani znaczników markdown.
                Nigdy nie generuj zapytań modyfikujących dane (INSERT, UPDATE, DELETE, DROP, ALTER itp.).
                """);

        ObjectNode userMessage = messages.addObject();
        userMessage.put("role", "user");
        userMessage.put("content", "Schemat bazy:\n" + schemaDescription + "\n\nPytanie: " + question);

        return objectMapper.writeValueAsString(root);
    }

    private String extractSqlFromResponse(String responseBody) throws IOException {
        JsonNode root = objectMapper.readTree(responseBody);
        JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
        if (contentNode.isMissingNode() || contentNode.asText().isBlank()) {
            throw new IllegalStateException("API LLM zwróciło pustą lub nieoczekiwaną odpowiedź: " + responseBody);
        }
        return cleanSqlMarkdown(contentNode.asText());
    }

    static String cleanSqlMarkdown(String raw) {
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline != -1) {
                cleaned = cleaned.substring(firstNewline + 1);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
        }
        return cleaned.trim();
    }

    private static String resolveApiKey() {
        String openAiKey = System.getenv("OPENAI_API_KEY");
        if (openAiKey != null && !openAiKey.isBlank()) {
            return openAiKey;
        }
        String llmKey = System.getenv("LLM_API_KEY");
        return llmKey == null ? "" : llmKey;
    }

    private static String resolveEnv(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? defaultValue : value.trim();
    }
}
