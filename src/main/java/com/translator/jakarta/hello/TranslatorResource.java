package com.translator.jakarta.hello;

import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/translate")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class TranslatorResource {

    // Ollama tourne localement sur 11434
    private static final String OLLAMA_CHAT_URL = "http://localhost:11434/api/chat";

   
    private static final String MODEL = "deepseek-r1:7b";

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @POST
    public Response translate(TranslationRequest request) {
        System.out.println("=== TRANSLATE REQUEST START ===");
        System.out.println("Request object: " + request);
        System.out.println("Request text: " + (request != null ? request.getText() : "null request"));

        try {
            if (request == null || request.getText() == null || request.getText().trim().isEmpty()) {
                System.out.println("ERROR: Empty or null text received");
                return Response.status(Response.Status.BAD_REQUEST)
                        .entity(new ErrorResponse("Text is required"))
                        .build();
            }

            String translatedText = callOllamaChat(request.getText().trim());
            System.out.println("Translated text: " + translatedText);

            TranslationResponse response = new TranslationResponse(translatedText);

            System.out.println("=== TRANSLATE REQUEST END ===");
            return Response.ok(response).build();

        } catch (Exception e) {
            e.printStackTrace();
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR)
                    .entity(new ErrorResponse("Translation failed: " + e.getMessage()))
                    .build();
        }
    }

    private String callOllamaChat(String englishText) throws Exception {
        System.out.println("Calling Ollama with text: " + englishText);

        // Prompt (tu peux l’ajuster)
        String system = "You are a translator. Output ONLY the translation, no quotes, no explanations.";
        String user = "Translate the following English text to Moroccan Arabic Darija:\n\n" + englishText;

        // Build JSON body attendu par /api/chat
        JsonArrayBuilder messages = Json.createArrayBuilder()
                .add(Json.createObjectBuilder()
                        .add("role", "system")
                        .add("content", system))
                .add(Json.createObjectBuilder()
                        .add("role", "user")
                        .add("content", user));

        JsonObjectBuilder bodyBuilder = Json.createObjectBuilder()
                .add("model", MODEL)
                .add("messages", messages)
                .add("stream", false)
                .add("options", Json.createObjectBuilder()
                        .add("temperature", 0.2));

        String requestBody = bodyBuilder.build().toString();

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(OLLAMA_CHAT_URL))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> httpResponse = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());

        if (httpResponse.statusCode() != 200) {
            throw new RuntimeException("Ollama API failed with status: " + httpResponse.statusCode()
                    + " - Response: " + httpResponse.body());
        }

        // Parse JSON response: { ..., "message": { "role": "assistant", "content": "..." }, "done": true, ... }
        String responseBody = httpResponse.body();
        try (JsonReader reader = Json.createReader(new StringReader(responseBody))) {
            JsonObject root = reader.readObject();

            if (!root.containsKey("message")) {
                throw new RuntimeException("Missing 'message' in Ollama response: " + responseBody);
            }

            JsonObject message = root.getJsonObject("message");
            String content = message.getString("content", "").trim();

            if (content.isEmpty()) {
                throw new RuntimeException("Empty translation from Ollama. Full response: " + responseBody);
            }

            return content;
        }
    }
}
