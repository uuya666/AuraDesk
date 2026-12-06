package com.example.csagent.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.system.ApplicationHome;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Stream;

/**
 * 跨域与前端页面托管：开发读 {@code ../frontend}，打包后读 {@code classpath:/static/}。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebConfig.class);

    /** classpath 下的前端副本，由 pom.xml 的 maven-resources-plugin 在打包时复制 */
    private static final String CLASSPATH_STATIC = "classpath:/static/";

    /** 前端目录，相对「应用所在位置」解析，默认 ../frontend */
    @Value("${app.web.frontend-dir:../frontend}")
    private String frontendDir;

    /** 本地头像目录（app.oss 未配置时的兜底），相对工作目录 */
    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    /** 解析结果：源码目录（可能为 null） */
    private Path frontendPath;

    /** 是否有可用的首页（源码目录或 classpath 副本） */
    private boolean indexAvailable;

    @PostConstruct
    void init() {
        frontendPath = resolveFrontendDir();
        indexAvailable = frontendPath != null || new ClassPathResource("static/index.html").exists();

        if (frontendPath != null) {
            log.info("前端目录: {}（开发模式，改完刷新即生效）", frontendPath);
        } else if (indexAvailable) {
            log.info("前端目录未找到，使用打包进 classpath 的前端副本 /static/");
        } else {
            log.warn("未找到前端页面，根路径不可用。工作目录={}，app.web.frontend-dir={}；"
                            + "请确认 frontend/index.html 存在，或访问 /swagger-ui.html",
                    System.getProperty("user.dir"), frontendDir);
        }
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                // 登录态在 cookie 里，跨端口调试时必须允许携带凭证（不能同时用 allowedOrigins("*")）
                .allowCredentials(true)
                .allowedMethods("GET", "POST", "PUT", "OPTIONS", "DELETE")
                .allowedHeaders("*")
                .exposedHeaders("Content-Type")
                .maxAge(3600);
    }

    /**
     * 把前端挂到根路径：http://localhost:8080/ 直接就是工作台。
     * 页面与接口同源，不会有跨域问题。
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 本地头像（OSS 未配置时的兜底）。必须注册在 /** 之前，
        // 否则会被前端目录的 /** 先接走，图片变成 404。
        Path uploads = Paths.get(uploadDir).toAbsolutePath().normalize();
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(uploads.toUri().toString())
                .setCachePeriod(3600);

        if (frontendPath != null) {
            registry.addResourceHandler("/**")
                    .addResourceLocations(frontendPath.toUri().toString(), CLASSPATH_STATIC)
                    // 开发模式禁用缓存：js/css 改完刷新即生效。
                    // 否则浏览器会拿着旧的 app.js 继续跑（index.html 里 ?v= 忘了改就会踩这个坑），
                    // 表现成「页面有新菜单但没有数据」，很像后端问题。
                    .setCacheControl(CacheControl.noStore().mustRevalidate());
        } else if (indexAvailable) {
            registry.addResourceHandler("/**").addResourceLocations(CLASSPATH_STATIC);
        }
    }

    /**
     * 根路径转发到 index.html。
     * Spring 的「欢迎页」只认 classpath 下的 index.html，外部目录不会自动生效，
     * 所以这里显式转发，否则访问 http://localhost:8080/ 会得到 404。
     */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        if (indexAvailable) {
            registry.addViewController("/").setViewName("forward:/index.html");
        }
    }

    /**
     * 按「应用所在位置 → 工作目录」两级基准，用相对路径找 frontend。
     *
     * <p>关键在第一步：{@link ApplicationHome} 能从 Spring Boot 的嵌套 jar 里
     * 正确取到 jar 所在目录（普通 {@code getCodeSource()} 在 fat jar 下拿不到）。
     * 从那里向上回溯两三层就回到 {@code backend/}、{@code ai-cs-agent/}，
     * 于是 {@code ../frontend} 命中——与「从哪里启动」无关。
     */
    private Path resolveFrontendDir() {
        for (Path base : candidateBases()) {
            for (String relative : new String[]{frontendDir, "frontend"}) {
                Path dir = base.resolve(relative).normalize();
                if (hasIndex(dir)) {
                    return dir;
                }
            }
            // 再往下探一层：IDE 把工作目录设成仓库根时，前端在 <子模块>/frontend，
            // 只扫直接子目录，不做全盘遍历（IDE 直接 Run 走的正是这种情形）
            Path nested = findChildFrontend(base);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    /**
     * 在 {@code base} 的直接子目录里找 {@code <子目录>/frontend/index.html}。
     *
     * <p>只扫一层：每个子目录最多两次 stat，代价可以忽略；目的是覆盖
     * 「工作目录是仓库根 → 前端在 ai-cs-agent/frontend」这种 IDE 默认布局。
     */
    private Path findChildFrontend(Path base) {
        if (base == null || base.getParent() == null) {
            return null;   // 文件系统根不扫
        }
        try (Stream<Path> children = Files.list(base)) {
            for (Path child : (Iterable<Path>) children::iterator) {
                if (!Files.isDirectory(child)) {
                    continue;
                }
                Path dir = child.resolve("frontend");
                if (hasIndex(dir)) {
                    return dir;
                }
            }
        } catch (Exception e) {
            log.debug("扫描子目录失败 {}: {}", base, e.getMessage());
        }
        return null;
    }

    private List<Path> candidateBases() {
        LinkedHashSet<Path> bases = new LinkedHashSet<>();

        // 1) 应用所在位置：开发时是 target/classes，打包后是 jar 所在目录
        try {
            File appDir = new ApplicationHome(WebConfig.class).getDir();
            Path cursor = appDir == null ? null : appDir.toPath().toAbsolutePath().normalize();
            for (int i = 0; i < 3 && cursor != null; i++) {
                bases.add(cursor);
                cursor = cursor.getParent();
            }
        } catch (Exception e) {
            log.debug("无法定位应用目录: {}", e.getMessage());
        }

        // 2) 工作目录逐级向上（IDEA 直接 Run 时通常是项目根）
        Path cursor = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();
        for (int i = 0; i < 5 && cursor != null; i++) {
            bases.add(cursor);
            cursor = cursor.getParent();
        }
        return new ArrayList<>(bases);
    }

    private boolean hasIndex(Path dir) {
        return dir != null && Files.isRegularFile(dir.resolve("index.html"));
    }
}
