package com.example.csagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 头像存储配置（{@code app.oss.*}）。
 *
 * <p>四项核心参数（endpoint / access-key-id / access-key-secret / bucket）都填了才走阿里云 OSS，
 * 缺任意一项就降级到本地 {@code uploads} 目录 —— 离线开发不必为了头像去申请 AK。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.oss")
public class OssProperties {

    /** 地域节点，如 oss-cn-beijing.aliyuncs.com（不带 https://） */
    private String endpoint;

    private String accessKeyId;

    private String accessKeySecret;

    private String bucket;

    /** 对外访问域名（自有域名 / CDN）；留空用 https://{bucket}.{endpoint} */
    private String publicBaseUrl;

    public boolean configured() {
        return StringUtils.hasText(endpoint)
                && StringUtils.hasText(accessKeyId)
                && StringUtils.hasText(accessKeySecret)
                && StringUtils.hasText(bucket);
    }

    /** 对象对外访问的前缀，末尾不带斜杠 */
    public String resolvePublicBaseUrl() {
        if (StringUtils.hasText(publicBaseUrl)) {
            return trimTrailingSlash(publicBaseUrl.trim());
        }
        return "https://" + bucket.trim() + "." + endpoint.trim();
    }

    private String trimTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
