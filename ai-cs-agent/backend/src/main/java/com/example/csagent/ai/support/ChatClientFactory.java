package com.example.csagent.ai.support;

import com.example.csagent.ai.tool.TicketTools;
import com.example.csagent.ai.tool.WeatherTools;
import com.example.csagent.config.AiConfig;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Component;

/**
 * 按 OpenAI 兼容凭证组装 ChatClient（与启动时默认装配同一套顾问 / 工具）。
 */
@Component
public class ChatClientFactory {

    private final SafeGuardAdvisor safeGuardAdvisor;
    private final MessageChatMemoryAdvisor messageChatMemoryAdvisor;
    private final TicketTools ticketTools;
    private final WeatherTools weatherTools;
    private final ToolCallingManager toolCallingManager;

    public ChatClientFactory(SafeGuardAdvisor safeGuardAdvisor,
                             MessageChatMemoryAdvisor messageChatMemoryAdvisor,
                             TicketTools ticketTools,
                             WeatherTools weatherTools,
                             ToolCallingManager toolCallingManager) {
        this.safeGuardAdvisor = safeGuardAdvisor;
        this.messageChatMemoryAdvisor = messageChatMemoryAdvisor;
        this.ticketTools = ticketTools;
        this.weatherTools = weatherTools;
        this.toolCallingManager = toolCallingManager;
    }

    public ChatClient create(String baseUrl, String apiKey, String model) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(normalizeBaseUrl(baseUrl))
                .apiKey(apiKey)
                .build();

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(0.3)
                .streamUsage(true)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .toolCallingManager(toolCallingManager)
                .build();

        return ChatClient.builder(chatModel)
                .defaultSystem(AiConfig.SYSTEM_PROMPT)
                .defaultAdvisors(safeGuardAdvisor, messageChatMemoryAdvisor)
                .defaultTools(ticketTools, weatherTools)
                .build();
    }

    /** 仅用于连通性探测，不挂记忆与业务工具。 */
    public ChatClient createProbe(String baseUrl, String apiKey, String model) {
        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(normalizeBaseUrl(baseUrl))
                .apiKey(apiKey)
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                .temperature(0.0)
                .build();
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .build();
        return ChatClient.builder(chatModel).build();
    }

    public static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null) return "";
        String url = baseUrl.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        // 部分网关要求带 /v1，已带的不动
        return url;
    }
}
