package com.example.csagent.ai.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 敏感词表加载：文本文件维护，可放在 jar 外，改词库不用重新打包。
 *
 * <p>文件缺失只告警不抛异常；空行与注释行必须过滤，
 * 否则空字符串会让所有提问都命中敏感词。
 */
@Component
public class SensitiveWordProvider {

    private static final Logger log = LoggerFactory.getLogger(SensitiveWordProvider.class);

    /** 单行内允许再用逗号分隔多个词，中英文逗号都认（防止从 Excel 里粘出来的是全角） */
    private static final String WORD_SEPARATOR = "[,，]";

    private final String location;
    private final List<String> words;

    public SensitiveWordProvider(
            @Value("${app.ai.guard.sensitive-words-location:classpath:sensitive-words.txt}") Resource resource) {
        this.location = resource.getDescription();
        this.words = load(resource);
        if (this.words.isEmpty()) {
            log.warn("敏感词库为空或文件不存在（{}），敏感词闸门本次不生效", this.location);
        } else {
            log.info("敏感词库加载完成：{} 个词，来源 {}", this.words.size(), this.location);
        }
    }

    /**
     * 词表（不可变）。交给 {@code SafeGuardAdvisor} 用。
     */
    public List<String> words() {
        return this.words;
    }

    public boolean isEmpty() {
        return this.words.isEmpty();
    }

    private static List<String> load(Resource resource) {
        Set<String> words = new LinkedHashSet<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                // 去掉 UTF-8 BOM，否则文件第一个词会永远匹配不上
                line = line.replace("\uFEFF", "");
                // 行尾注释：词里不会出现 #，直接截断最省事
                int comment = line.indexOf('#');
                if (comment >= 0) {
                    line = line.substring(0, comment);
                }
                for (String word : line.split(WORD_SEPARATOR)) {
                    String trimmed = word.trim();
                    if (!trimmed.isEmpty()) {
                        words.add(trimmed);
                    }
                }
            }
        } catch (IOException e) {
            log.warn("敏感词库读取失败（{}）：{}", resource.getDescription(), e.getMessage());
        }
        return List.copyOf(words);
    }
}
