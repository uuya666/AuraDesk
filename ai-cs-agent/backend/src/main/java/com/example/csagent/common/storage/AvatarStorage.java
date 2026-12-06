package com.example.csagent.common.storage;

/**
 * 头像存储：把一张图片存起来，返回可直接放进 {@code <img src>} 的地址。
 *
 * <p>实现有两条路：配置齐全时走阿里云 OSS，否则落到本地 {@code uploads}；
 * 调用方（个人资料接口）不关心是哪一种。
 */
public interface AvatarStorage {

    /**
     * 存一张头像。
     *
     * @param customerId       用户 ID，参与对象路径，便于按人归类
     * @param originalFilename 原始文件名，仅在 MIME 缺失时用来推断扩展名
     * @param contentType      MIME，如 image/png
     * @param data             文件字节
     * @return 可访问的 URL；OSS 为 https 直链，本地为 /uploads/...
     * @throws com.example.csagent.common.BizException 400 文件为空 / 类型不支持 / 超过 2MB
     */
    String store(Long customerId, String originalFilename, String contentType, byte[] data);

    /**
     * 存一张图片到指定目录（如 avatar、feedback）。
     *
     * @param folder 对象路径前缀，只允许字母
     */
    String storeIn(String folder, Long customerId, String originalFilename, String contentType, byte[] data);
}
