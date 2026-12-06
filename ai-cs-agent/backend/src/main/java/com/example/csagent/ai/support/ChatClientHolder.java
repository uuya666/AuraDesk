package com.example.csagent.ai.support;

import org.springframework.ai.chat.client.ChatClient;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 运行时 ChatClient 持有者：保存模型配置后热切换，不重启 JVM。
 */
public class ChatClientHolder {

    private final AtomicReference<ChatClient> client = new AtomicReference<>();
    private final AtomicReference<String> model = new AtomicReference<>("unknown");
    private final AtomicReference<String> baseUrl = new AtomicReference<>("");

    public ChatClientHolder(ChatClient initial, String model, String baseUrl) {
        this.client.set(Objects.requireNonNull(initial));
        this.model.set(model == null || model.isBlank() ? "unknown" : model);
        this.baseUrl.set(baseUrl == null ? "" : baseUrl);
    }

    public ChatClient get() {
        return client.get();
    }

    public String model() {
        return model.get();
    }

    public String baseUrl() {
        return baseUrl.get();
    }

    public void replace(ChatClient next, String modelName, String baseUrl) {
        client.set(Objects.requireNonNull(next));
        model.set(modelName == null || modelName.isBlank() ? "unknown" : modelName);
        this.baseUrl.set(baseUrl == null ? "" : baseUrl);
    }
}
