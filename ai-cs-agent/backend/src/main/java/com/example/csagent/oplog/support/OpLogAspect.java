package com.example.csagent.oplog.support;

import com.example.csagent.auth.support.LoginSession;
import com.example.csagent.oplog.entity.OperationLog;
import com.example.csagent.oplog.service.OperationLogService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * 操作日志切面：拦住带 {@link OpLog} 的 Controller 方法，成功失败都记一条。
 *
 * <p>要点：
 * <ul>
 *   <li>失败也要记：业务异常被 GlobalExceptionHandler 吃掉后，日志里只剩一条 WARN，
 *       没有这次记录就查不出「谁试过但被拒了」；</li>
 *   <li>先记时间再记录：耗时从进入方法算起，包含业务与数据库时间；</li>
 *   <li>异常继续往外抛，切面不改业务流程与返回结构；</li>
 *   <li>详情只记参数摘要，且过滤掉文件/请求/响应等不可序列化对象，超长截断。</li>
 * </ul>
 */
@Aspect
@Component
public class OpLogAspect {

    private static final Logger log = LoggerFactory.getLogger(OpLogAspect.class);

    /** 与建表脚本里 detail 的长度保持一致，超出会被 MySQL 截断报错 */
    private static final int MAX_DETAIL = 500;

    private static final int MAX_UA = 255;

    private final OperationLogService operationLogService;
    private final LoginSession loginSession;
    private final ObjectMapper objectMapper;

    public OpLogAspect(OperationLogService operationLogService,
                       LoginSession loginSession,
                       ObjectMapper objectMapper) {
        this.operationLogService = operationLogService;
        this.loginSession = loginSession;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(opLog)")
    public Object around(ProceedingJoinPoint pjp, OpLog opLog) throws Throwable {
        long start = System.currentTimeMillis();
        Throwable failure = null;
        try {
            return pjp.proceed();
        } catch (Throwable t) {
            failure = t;
            throw t;
        } finally {
            write(pjp, opLog, start, failure);
        }
    }

    private void write(ProceedingJoinPoint pjp, OpLog opLog, long start, Throwable failure) {
        try {
            HttpServletRequest request = currentRequest();
            OperationLog row = new OperationLog();
            row.setModule(opLog.module());
            row.setAction(opLog.action());
            row.setSuccess(failure == null ? 1 : 0);
            row.setCostMs((int) Math.min(Integer.MAX_VALUE, System.currentTimeMillis() - start));
            row.setCreatedAt(null);

            if (request != null) {
                row.setOperatorId(loginSession.customerId(request.getSession(false)));
                row.setUri(trim(request.getRequestURI(), 200));
                row.setHttpMethod(request.getMethod());
                row.setIp(clientIp(request));
                row.setUserAgent(trim(request.getHeader("User-Agent"), MAX_UA));
            }

            if (failure != null) {
                row.setErrorMsg(trim(failure.getMessage() == null
                        ? failure.getClass().getSimpleName()
                        : failure.getMessage(), MAX_DETAIL));
            }

            if (opLog.args()) {
                row.setDetail(detailOf(pjp));
            }

            operationLogService.record(row);
        } catch (Exception e) {
            // 日志链路的任何问题都不能影响业务响应
            log.warn("操作日志记录异常: {}", e.getMessage());
        }
    }

    /** 参数摘要：过滤掉文件、请求响应对象，只留能看清「改了什么」的部分 */
    private String detailOf(ProceedingJoinPoint pjp) {
        Object[] args = pjp.getArgs();
        if (args == null || args.length == 0) {
            return null;
        }
        List<Object> items = new ArrayList<>();
        for (Object arg : args) {
            if (arg == null || arg instanceof MultipartFile
                    || arg instanceof ServletRequest || arg instanceof ServletResponse
                    || arg instanceof HttpSession) {
                continue;
            }
            items.add(arg);
        }
        if (items.isEmpty()) {
            return null;
        }
        try {
            String json = objectMapper.writeValueAsString(items.size() == 1 ? items.get(0) : items);
            return trim(json, MAX_DETAIL);
        } catch (Exception e) {
            return null;
        }
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }

    /** 反向代理后面 remoteAddr 是网关地址，优先取 X-Forwarded-For 首段 */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return trim(forwarded.split(",")[0].trim(), 64);
        }
        return trim(request.getRemoteAddr(), 64);
    }

    private String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max - 3) + "...";
    }
}
