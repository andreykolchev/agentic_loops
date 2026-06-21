package org.example.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Example tool returning (mock) weather for a location.
 * Stands in for a real API call — swap the body of execute() for an HTTP
 * client call to a real weather provider.
 */
public final class GetWeatherTool implements AgentTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "get_weather";
    }

    @Override
    public String description() {
        return "Get the current weather for a given city. Returns temperature in Celsius and a short condition summary.";
    }

    @Override
    public JsonNode inputSchema() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");

        ObjectNode properties = schema.putObject("properties");
        ObjectNode city = properties.putObject("city");
        city.put("type", "string");
        city.put("description", "City name, e.g. 'Wrocław' or 'Tokyo'");

        schema.putArray("required").add("city");
        return schema;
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
