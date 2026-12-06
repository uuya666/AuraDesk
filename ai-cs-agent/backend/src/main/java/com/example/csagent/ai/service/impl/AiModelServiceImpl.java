package com.example.csagent.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.csagent.ai.dto.AiModelSaveRequest;
import com.example.csagent.ai.dto.AiModelTestRequest;
import com.example.csagent.ai.entity.AiModelProfile;
import com.example.csagent.ai.mapper.AiModelProfileMapper;
import com.example.csagent.ai.model.AiProviderCatalog;
import com.example.csagent.ai.service.AiModelService;
import com.example.csagent.ai.support.ChatClientFactory;
import com.example.csagent.ai.support.ChatClientHolder;
import com.example.csagent.ai.vo.AiModelProfileVO;
import com.example.csagent.ai.vo.AiModelTestVO;
import com.example.csagent.ai.vo.AiProviderVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
public class AiModelServiceImpl implements AiModelService {

    private static final Logger log = LoggerFactory.getLogger(AiModelServiceImpl.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AiModelProfileMapper mapper;
    private final ChatClientFactory chatClientFactory;
    private final ChatClientHolder chatClientHolder;

    public AiModelServiceImpl(AiModelProfileMapper mapper,
                              ChatClientFactory chatClientFactory,
                              ChatClientHolder chatClientHolder) {
        this.mapper = mapper;
        this.chatClientFactory = chatClientFactory;
        this.chatClientHolder = chatClientHolder;
    }

    @Override
    public List<AiProviderVO> providers() {
        return AiProviderCatalog.all().stream()
                .map(p -> new AiProviderVO(p.id(), p.label(), p.defaultBaseUrl(), p.docsUrl(),
                        p.defaultModel(), p.suggestedModels()))
                .toList();
    }

    @Override
    public List<AiModelProfileVO> list() {
        return mapper.selectList(new LambdaQueryWrapper<AiModelProfile>()
                        .orderByDesc(AiModelProfile::getActive)
                        .orderByDesc(AiModelProfile::getUpdatedAt))
                .stream()
                .map(this::toVo)
                .toList();
    }

    @Override
    public AiModelProfileVO get(Long id) {
        return toVo(require(id));
    }

    @Override
    @Transactional
    public AiModelProfileVO create(AiModelSaveRequest request) {
        ResolvedCreds creds = resolveForSave(request, null);
        AiModelProfile row = new AiModelProfile();
        row.setName(creds.name());
        row.setProviderId(creds.provider().id());
        row.setBaseUrl(creds.baseUrl());
        row.setApiKey(creds.apiKey());
        row.setModelName(creds.modelName());
        row.setActive(0);
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        mapper.insert(row);

        if (Boolean.TRUE.equals(request.activate()) || countActive() == 0) {
            return activateInternal(row.getId());
        }
        return toVo(row);
    }

    @Override
    @Transactional
    public AiModelProfileVO update(Long id, AiModelSaveRequest request) {
        AiModelProfile existing = require(id);
        ResolvedCreds creds = resolveForSave(request, existing);
        existing.setName(creds.name());
        existing.setProviderId(creds.provider().id());
        existing.setBaseUrl(creds.baseUrl());
        existing.setApiKey(creds.apiKey());
        existing.setModelName(creds.modelName());
        existing.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(existing);

        if (Boolean.TRUE.equals(request.activate()) || Integer.valueOf(1).equals(existing.getActive())) {
            return activateInternal(existing.getId());
        }
        return toVo(existing);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        AiModelProfile row = require(id);
        boolean wasActive = Integer.valueOf(1).equals(row.getActive());
        mapper.deleteById(id);
        if (wasActive) {
            AiModelProfile next = mapper.selectOne(new LambdaQueryWrapper<AiModelProfile>()
                    .orderByDesc(AiModelProfile::getUpdatedAt)
                    .last("LIMIT 1"));
            if (next != null) {
                activateInternal(next.getId());
            }
        }
    }

    @Override
    @Transactional
    public AiModelProfileVO activate(Long id) {
        return activateInternal(id);
    }

    @Override
    public AiModelTestVO test(AiModelTestRequest request) {
        AiProviderCatalog provider = AiProviderCatalog.of(request.providerId())
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "未知供应商"));
        String baseUrl = resolveBaseUrl(provider, request.baseUrl());
        String model = provider.resolveModel(request.modelName());
        if (!StringUtils.hasText(model) || "Auto".equalsIgnoreCase(model)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请填写模型名称");
        }
        if (!StringUtils.hasText(request.apiKey())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请填写 API Key");
        }

        List<String> models = probeModelList(baseUrl, request.apiKey().trim(), provider);
        long start = System.currentTimeMillis();
        try {
            ChatClient probe = chatClientFactory.createProbe(baseUrl, request.apiKey().trim(), model);
            String reply = probe.prompt().user("只回复两个字：正常").call().content();
            long cost = System.currentTimeMillis() - start;
            String msg = "连接成功" + (StringUtils.hasText(reply) ? "，回复：" + brief(reply) : "");
            return new AiModelTestVO(true, msg, cost, model, models);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            log.warn("模型连通性测试失败 provider={} model={}", provider.id(), model, e);
            return new AiModelTestVO(false, "连接失败：" + brief(e.getMessage()), cost, model, models);
        }
    }

    @Override
    public void applyActiveOnStartup() {
        try {
            AiModelProfile active = mapper.selectOne(new LambdaQueryWrapper<AiModelProfile>()
                    .eq(AiModelProfile::getActive, 1)
                    .last("LIMIT 1"));
            if (active == null) {
                log.info("未配置启用的 AI 模型档案，继续使用 application.yml");
                return;
            }
            applyRuntime(active);
            log.info("已应用启用的 AI 模型：{} / {} @ {}", active.getName(), active.getModelName(), active.getBaseUrl());
        } catch (Exception e) {
            // 表尚未建好时不阻断启动
            log.warn("启动时加载 AI 模型配置跳过：{}", brief(e.getMessage()));
        }
    }

    private AiModelProfileVO activateInternal(Long id) {
        AiModelProfile row = require(id);
        mapper.update(null, new LambdaUpdateWrapper<AiModelProfile>()
                .set(AiModelProfile::getActive, 0)
                .eq(AiModelProfile::getActive, 1));
        row.setActive(1);
        row.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(row);
        applyRuntime(row);
        return toVo(row);
    }

    private void applyRuntime(AiModelProfile row) {
        AiProviderCatalog provider = AiProviderCatalog.of(row.getProviderId()).orElse(AiProviderCatalog.CUSTOM);
        String model = provider.resolveModel(row.getModelName());
        if (!StringUtils.hasText(model) || "Auto".equalsIgnoreCase(model)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "启用失败：模型名称无效");
        }
        ChatClient client = chatClientFactory.create(row.getBaseUrl(), row.getApiKey(), model);
        chatClientHolder.replace(client, model, row.getBaseUrl());
    }

    private ResolvedCreds resolveForSave(AiModelSaveRequest request, AiModelProfile existing) {
        AiProviderCatalog provider = AiProviderCatalog.of(request.providerId())
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "未知供应商"));
        String baseUrl = resolveBaseUrl(provider, request.baseUrl());
        if (!StringUtils.hasText(baseUrl)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请填写 Base URL");
        }

        String apiKey = request.apiKey() == null ? "" : request.apiKey().trim();
        if (!StringUtils.hasText(apiKey)) {
            if (existing != null && StringUtils.hasText(existing.getApiKey())) {
                apiKey = existing.getApiKey();
            } else {
                throw new BizException(ErrorCode.BAD_REQUEST, "请填写 API Key");
            }
        }

        String modelName = StringUtils.hasText(request.modelName()) ? request.modelName().trim() : "Auto";
        String resolved = provider.resolveModel(modelName);
        if (!StringUtils.hasText(resolved) || "Auto".equalsIgnoreCase(resolved)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请选择或填写模型名称");
        }

        String name = StringUtils.hasText(request.name()) ? request.name().trim() : provider.label();
        return new ResolvedCreds(provider, name, baseUrl, apiKey, modelName);
    }

    private String resolveBaseUrl(AiProviderCatalog provider, String baseUrl) {
        if (StringUtils.hasText(baseUrl)) {
            return ChatClientFactory.normalizeBaseUrl(baseUrl);
        }
        return ChatClientFactory.normalizeBaseUrl(provider.defaultBaseUrl());
    }

    @SuppressWarnings("unchecked")
    private List<String> probeModelList(String baseUrl, String apiKey, AiProviderCatalog provider) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        set.add("Auto");
        provider.suggestedModels().forEach(set::add);
        try {
            RestClient client = RestClient.builder()
                    .baseUrl(ChatClientFactory.normalizeBaseUrl(baseUrl))
                    .defaultHeader("Authorization", "Bearer " + apiKey)
                    .build();
            Map<String, Object> body = client.get()
                    .uri("/models")
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(Map.class);
            if (body != null && body.get("data") instanceof List<?> data) {
                for (Object item : data) {
                    if (item instanceof Map<?, ?> m && m.get("id") != null) {
                        set.add(String.valueOf(m.get("id")));
                    }
                }
            }
        } catch (Exception e) {
            log.debug("拉取 /models 失败，退回建议列表：{}", brief(e.getMessage()));
        }
        return new ArrayList<>(set);
    }

    private long countActive() {
        return mapper.selectCount(new LambdaQueryWrapper<AiModelProfile>()
                .eq(AiModelProfile::getActive, 1));
    }

    private AiModelProfile require(Long id) {
        AiModelProfile row = mapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "模型配置不存在");
        }
        return row;
    }

    private AiModelProfileVO toVo(AiModelProfile row) {
        AiProviderCatalog provider = AiProviderCatalog.of(row.getProviderId()).orElse(AiProviderCatalog.CUSTOM);
        return new AiModelProfileVO(
                row.getId(),
                row.getName(),
                provider.id(),
                provider.label(),
                row.getBaseUrl(),
                maskKey(row.getApiKey()),
                StringUtils.hasText(row.getApiKey()),
                row.getModelName(),
                provider.resolveModel(row.getModelName()),
                Integer.valueOf(1).equals(row.getActive()),
                format(row.getCreatedAt()),
                format(row.getUpdatedAt())
        );
    }

    private static String maskKey(String key) {
        if (!StringUtils.hasText(key)) return "";
        String k = key.trim();
        if (k.length() <= 8) return "****";
        return k.substring(0, Math.min(4, k.length())) + "****" + k.substring(k.length() - 4);
    }

    private static String format(LocalDateTime t) {
        return t == null ? "" : FMT.format(t);
    }

    private static String brief(String text) {
        if (text == null) return "";
        String t = text.replaceAll("\\s+", " ").trim();
        return t.length() > 180 ? t.substring(0, 180) + "…" : t;
    }

    private record ResolvedCreds(AiProviderCatalog provider, String name, String baseUrl,
                                 String apiKey, String modelName) {
    }
}
