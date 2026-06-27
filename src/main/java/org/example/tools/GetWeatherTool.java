package org.example.tools;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import static org.example.model.StringConstants.*;

import java.util.List;
import java.util.Map;

/**
 * Example tool returning (mock) weather for a location.
 */
public final class GetWeatherTool implements AgentTool {

    @Override
    public Tool toolDefinition() {
        return Tool.builder()
                .name("get_weather")
                .description("Get the current weather for a given city. Returns temperature in Celsius and a short condition summary.")
                .inputSchema(Tool.InputSchema.builder()
                        .putAdditionalProperty(TYPE, JsonValue.from(TYPE_OBJECT))
                        .putAdditionalProperty(PROPERTIES, JsonValue.from(Map.of(
                                "city", Map.of(
                                        TYPE, TYPE_STRING,
                                        DESCRIPTION, "City name, e.g. 'Wrocław' or 'Tokyo'"
                                )
                        )))
                        .putAdditionalProperty(REQUIRED, JsonValue.from(List.of("city")))
                        .build())
                .build();
    }

    @Override
    public String execute(JsonNode input) {
        String city = input.path("city").asText("unknown");
        // Mocked response — replace with a real weather API call.
        return String.format(
                "{\"city\": \"%s\", \"temperature_c\": 18, \"condition\": \"partly cloudy\"}",
                city
        );
    }
}
