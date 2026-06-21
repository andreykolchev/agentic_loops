package org.example;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.Model;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClaudeExample {

    private static final Logger log = LoggerFactory.getLogger(ClaudeExample.class);

    static void main() {
        run(AnthropicOkHttpClient.fromEnv());
    }

    static void run(AnthropicClient client) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(Model.CLAUDE_HAIKU_4_5)
                .maxTokens(1024)
                .addUserMessage("Explain Java virtual threads")
                .build();

        if (log.isDebugEnabled()) {
            log.debug("Request JSON: {}", params._body());
        }

        Message response = client.messages().create(params);

        if (log.isDebugEnabled()) {
            log.debug("Response JSON: {}", response.validate());
        }

        log.info("Response content: {}", response.content());
    }
}
