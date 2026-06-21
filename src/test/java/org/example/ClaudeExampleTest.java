package org.example;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import com.anthropic.models.messages.Model;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClaudeExampleTest {

    @Mock
    private AnthropicClient client;

    @Mock
    private MessageService messageService;

    @Mock
    private Message message;

    @Test
    void testMainWithMockedClient() {
        // Arrange
        when(client.messages()).thenReturn(messageService);
        when(messageService.create(any(MessageCreateParams.class))).thenReturn(message);
        when(message.content()).thenReturn(Collections.emptyList());

        // Act
        ClaudeExample.run(client);

        // Assert
        ArgumentCaptor<MessageCreateParams> captor = ArgumentCaptor.forClass(MessageCreateParams.class);
        verify(messageService).create(captor.capture());
        
        MessageCreateParams params = captor.getValue();
        assertEquals(Model.CLAUDE_HAIKU_4_5, params.model());
        assertEquals(1024L, params.maxTokens());
        assertEquals(1, params.messages().size());
        
        String userContent = params.messages().get(0).content().toString();
        assertTrue(userContent.contains("Explain Java virtual threads"));
    }
}
