package com.example.csagent.common.storage;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.CannedAccessControlList;
import com.aliyun.oss.model.ObjectMetadata;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.config.OssProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * 头像存储实现：配了 OSS 走 OSS，没配就落本地。
 *
 * <p>两条路的返回都是「可以直接塞进 img src」的地址：
 * OSS 是 {@code https://{bucket}.{endpoint}/avatar/...}，本地是 {@code /uploads/avatar/...}
 * （由 {@code WebConfig} 把 /uploads/** 映射到工作目录下的 uploads）。
 *
 * <p>只接受 JPG / PNG / WebP，单张上限 2MB —— 头像是小图，限制死了反而省得后续做压缩。
 */
@Component
public class OssAvatarStorage implements AvatarStorage {

    private static final Logger log = LoggerFactory.getLogger(OssAvatarStorage.class);

    private static final long MAX_BYTES = 2L * 1024 * 1024;

    private static final String URL_PREFIX = "/uploads";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** MIME → 扩展名：以浏览器给的类型为准 */
    private static String extensionOf(String contentType, String filename) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
        if (type.startsWith("image/")) {
            // image/jpeg 在部分浏览器里会写成 image/jpg
            String sub = type.substring("image/".length());
            if ("jpeg".equals(sub) || "jpg".equals(sub)) {
                return "jpg";
            }
            if ("png".equals(sub) || "webp".equals(sub)) {
                return sub;
            }
        }
        // MIME 缺失（部分客户端会传 application/octet-stream）时退回看文件名
        if (StringUtils.hasText(filename)) {
            String name = filename.toLowerCase(Locale.ROOT);
            for (String ext : new String[]{"jpg", "jpeg", "png", "webp"}) {
                if (name.endsWith("." + ext)) {
                    return "jpeg".equals(ext) ? "jpg" : ext;
                }
            }
        }
        return null;
    }

    private static String mimeOf(String extension) {
        return switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "image/jpeg";
        };
    }

    private final OssProperties properties;

    /** 本地兜底目录，绝对路径 */
    private final Path localDir;

    /** 配置齐全时才有值 */
    private final OSS ossClient;

    public OssAvatarStorage(OssProperties properties,
                            @Value("${app.upload.dir:uploads}") String uploadDir) {
        this.properties = properties;
        this.localDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        if (properties.configured()) {
            this.ossClient = new OSSClientBuilder()
                    .build(properties.getEndpoint().trim(),
                            properties.getAccessKeyId().trim(),
                            properties.getAccessKeySecret().trim());
            log.info("头像存储：阿里云 OSS，bucket={}，访问前缀={}",
                    properties.getBucket(), properties.resolvePublicBaseUrl());
        } else {
            this.ossClient = null;
            log.warn("app.oss 配置不完整，头像改存本地目录 {}（访问前缀 {}/）", localDir, URL_PREFIX);
        }
    }

    @Override
    public String store(Long customerId, String originalFilename, String contentType, byte[] data) {
        return storeIn("avatar", customerId, originalFilename, contentType, data);
    }

    @Override
    public String storeIn(String folder, Long customerId, String originalFilename, String contentType, byte[] data) {
        if (data == null || data.length == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请选择一张图片");
        }
        if (data.length > MAX_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "图片不能超过 2MB，当前 " + (data.length / 1024) + "KB");
        }
        String extension = extensionOf(contentType, originalFilename);
        if (extension == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片只支持 JPG、PNG 或 WebP 格式");
        }
        String dir = sanitizeFolder(folder);
        long owner = customerId == null ? 0L : customerId;
        String key = dir + "/" + owner + "/"
                + LocalDate.now().format(DAY) + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
                + "." + extension;
        String mime = mimeOf(extension);
        return ossClient != null ? storeToOss(key, mime, data) : storeLocally(key, data);
    }

    private static String sanitizeFolder(String folder) {
        if (!StringUtils.hasText(folder) || !folder.matches("[a-zA-Z]+")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的上传目录");
        }
        return folder.toLowerCase(Locale.ROOT);
    }

    private String storeToOss(String key, String mime, byte[] data) {
        String bucket = properties.getBucket().trim();
        try {
            ObjectMetadata meta = new ObjectMetadata();
            meta.setContentType(mime);
            meta.setContentLength(data.length);
            // 头像路径带随机串，内容不会变，可以放心长缓存
            meta.setCacheControl("public, max-age=31536000");
            ossClient.putObject(bucket, key, new ByteArrayInputStream(data), meta);
        } catch (Exception e) {
            log.error("上传头像到 OSS 失败: bucket={}, key={}", bucket, key, e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "头像上传失败，请稍后重试");
        }

        // bucket 是私有读时，对象要单独开公共读，直链才能被 img 直接加载。
        // 有些 bucket 策略禁止对象级 ACL，这时只记日志，不影响上传结果。
        try {
            ossClient.setObjectAcl(bucket, key, CannedAccessControlList.PublicRead);
        } catch (Exception e) {
            log.warn("头像对象设为公共读失败（bucket 可能禁止对象 ACL）: {}", e.getMessage());
        }
        return properties.resolvePublicBaseUrl() + "/" + key;
    }

    private String storeLocally(String key, byte[] data) {
        try {
            Path target = localDir.resolve(key).normalize();
            if (!target.startsWith(localDir)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "非法的文件路径");
            }
            Files.createDirectories(target.getParent());
            Files.write(target, data);
            return URL_PREFIX + "/" + key;
        } catch (IOException e) {
            log.error("写入本地头像失败: {}", key, e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "头像保存失败，请稍后重试");
        }
    }

    @PreDestroy
    void shutdown() {
        if (ossClient != null) {
            ossClient.shutdown();
        }
    }
}
