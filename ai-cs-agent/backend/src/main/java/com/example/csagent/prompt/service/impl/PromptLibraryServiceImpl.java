package com.example.csagent.prompt.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.prompt.dto.PromptSaveRequest;
import com.example.csagent.prompt.entity.PromptTemplate;
import com.example.csagent.prompt.mapper.PromptTemplateMapper;
import com.example.csagent.prompt.service.PromptLibraryService;
import com.example.csagent.prompt.support.PromptRenderer;
import com.example.csagent.prompt.support.PromptScenes;
import com.example.csagent.prompt.vo.PromptRenderVO;
import com.example.csagent.prompt.vo.PromptSceneVO;
import com.example.csagent.prompt.vo.PromptTemplateVO;
import com.example.csagent.prompt.vo.PromptVariableVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PromptLibraryServiceImpl implements PromptLibraryService {

    private static final Logger log = LoggerFactory.getLogger(PromptLibraryServiceImpl.class);

    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_ARCHIVED = "ARCHIVED";

    private final PromptTemplateMapper mapper;
    private final ObjectMapper objectMapper;

    public PromptLibraryServiceImpl(PromptTemplateMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<PromptTemplateVO> list(String scene, String keyword, String status) {
        // 不传状态 = 只要已发布的；后台要草稿/归档时显式传 DRAFT / ARCHIVED / ALL
        String wanted = resolveStatus(status);
        LambdaQueryWrapper<PromptTemplate> query = Wrappers.<PromptTemplate>lambdaQuery();
        if (wanted != null) {
            query.eq(PromptTemplate::getStatus, wanted);
        }
        if (StringUtils.hasText(scene)) {
            query.eq(PromptTemplate::getScene, scene.trim());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            query.and(w -> w.like(PromptTemplate::getName, kw)
                    .or().like(PromptTemplate::getDescription, kw)
                    .or().like(PromptTemplate::getPromptKey, kw));
        }
        query.orderByAsc(PromptTemplate::getSortNo).orderByAsc(PromptTemplate::getId);

        // 场景按字典顺序（商品推荐 → 商品购买 → …），库里的字母序会把 chat 排到最前，不像人排的
        List<String> sceneOrder = PromptScenes.order();
        return mapper.selectList(query).stream()
                .sorted(Comparator
                        .comparingInt((PromptTemplate t) -> {
                            int index = sceneOrder.indexOf(t.getScene());
                            return index < 0 ? Integer.MAX_VALUE : index;
                        })
                        .thenComparing(t -> t.getSortNo() == null ? Integer.MAX_VALUE : t.getSortNo())
                        .thenComparing(PromptTemplate::getId))
                .map(this::toVO)
                .toList();
    }

    @Override
    public List<PromptSceneVO> scenes(boolean includeEmpty) {
        List<PromptTemplate> all = mapper.selectList(Wrappers.<PromptTemplate>lambdaQuery()
                .eq(PromptTemplate::getStatus, STATUS_PUBLISHED));
        Map<String, Long> counts = all.stream()
                .collect(Collectors.groupingBy(PromptTemplate::getScene, LinkedHashMap::new, Collectors.counting()));

        List<PromptSceneVO> result = new ArrayList<>();
        // 先按字典顺序，再把自定义场景接在后面：常用场景的位置才稳定
        for (String scene : PromptScenes.order()) {
            Long count = counts.remove(scene);
            if (count != null && count > 0) {
                result.add(new PromptSceneVO(scene, PromptScenes.label(scene), count.intValue()));
            } else if (includeEmpty) {
                result.add(new PromptSceneVO(scene, PromptScenes.label(scene), 0));
            }
        }
        counts.forEach((scene, count) ->
                result.add(new PromptSceneVO(scene, PromptScenes.label(scene), count.intValue())));
        return result;
    }

    @Override
    public PromptTemplateVO require(Long id) {
        PromptTemplate entity = id == null ? null : mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提示词不存在或已删除");
        }
        return toVO(entity);
    }

    @Override
    public PromptTemplateVO create(PromptSaveRequest request) {
        if (!StringUtils.hasText(request.promptKey())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "提示词标识不能为空");
        }
        String key = request.promptKey().trim();
        Long exists = mapper.selectCount(Wrappers.<PromptTemplate>lambdaQuery()
                .eq(PromptTemplate::getPromptKey, key));
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "标识 " + key + " 已存在");
        }

        PromptTemplate entity = new PromptTemplate();
        entity.setPromptKey(key);
        apply(entity, request, true);
        entity.setUseCount(0);
        mapper.insert(entity);
        return require(entity.getId());
    }

    @Override
    public PromptTemplateVO update(Long id, PromptSaveRequest request) {
        PromptTemplate entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提示词不存在或已删除");
        }
        if (STATUS_ARCHIVED.equals(entity.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "已归档的提示词不能再改，请新建一条");
        }

        boolean contentChanged = request.content() != null && !request.content().equals(entity.getContent());
        apply(entity, request, false);
        if (StringUtils.hasText(request.version())) {
            entity.setVersion(request.version().trim());
        } else if (contentChanged) {
            // 只改名字/说明不动版本；正文变了才升 patch，版本号才有意义
            entity.setVersion(bumpPatch(entity.getVersion()));
        }
        mapper.updateById(entity);
        return require(id);
    }

    @Override
    public void archive(Long id) {
        PromptTemplate entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提示词不存在或已删除");
        }
        if (STATUS_ARCHIVED.equals(entity.getStatus())) {
            return;
        }
        entity.setStatus(STATUS_ARCHIVED);
        mapper.updateById(entity);
    }

    @Override
    public PromptRenderVO render(Long id, Map<String, String> vars) {
        PromptTemplate entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提示词不存在或已删除");
        }
        List<PromptVariableVO> defs = variablesOf(entity);
        Set<String> optional = defs.stream()
                .filter(v -> !v.isRequired())
                .map(PromptVariableVO::name)
                .collect(Collectors.toSet());

        PromptRenderer.Result result = PromptRenderer.render(entity.getContent(), vars, optional);
        return new PromptRenderVO(entity.getId(), entity.getPromptKey(), entity.getName(),
                entity.getVersion(), result.text(), result.missing());
    }

    @Override
    public PromptTemplateVO use(Long id) {
        PromptTemplate entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "提示词不存在或已删除");
        }
        mapper.update(null, Wrappers.<PromptTemplate>lambdaUpdate()
                .eq(PromptTemplate::getId, id)
                .setSql("use_count = use_count + 1"));
        return require(id);
    }

    @Override
    public PromptTemplateVO resolve(String agentId, String channel) {
        if (!StringUtils.hasText(agentId)) {
            return null;
        }
        String ch = StringUtils.hasText(channel) ? channel.trim() : "chat";
        List<PromptTemplate> candidates = mapper.selectList(Wrappers.<PromptTemplate>lambdaQuery()
                .eq(PromptTemplate::getScene, agentId.trim())
                .eq(PromptTemplate::getStatus, STATUS_PUBLISHED)
                .in(PromptTemplate::getChannel, ch, "all")
                .orderByAsc(PromptTemplate::getSortNo)
                .orderByAsc(PromptTemplate::getId));
        return candidates.isEmpty() ? null : toVO(candidates.get(0));
    }

    // ---------------- 内部 ----------------

    /**
     * 状态归一：不传 → PUBLISHED（输入区只看已上线）；{@code ALL} → null（不过滤）；其余转大写。
     *
     * <p>单独拆出来是为了让「后台传 ALL 不加状态条件」这条规则能被单测直接盯住，
     * 不用去解析 MyBatis-Plus 的 SQL 片段。
     */
    public static String resolveStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return STATUS_PUBLISHED;
        }
        String normalized = status.trim().toUpperCase();
        return "ALL".equals(normalized) ? null : normalized;
    }

    private void apply(PromptTemplate entity, PromptSaveRequest request, boolean creating) {
        entity.setName(request.name().trim());
        entity.setScene(request.scene().trim());
        entity.setChannel(StringUtils.hasText(request.channel()) ? request.channel().trim() : "chat");
        entity.setDescription(request.description() == null ? "" : request.description().trim());
        entity.setContent(request.content());
        entity.setVariables(writeVariables(request.variables()));
        entity.setOutputSpec(request.outputSpec() == null ? "" : request.outputSpec().trim());
        entity.setConstraints(request.constraints() == null ? "" : request.constraints().trim());
        entity.setChangeNote(request.changeNote() == null ? "" : request.changeNote().trim());
        if (creating) {
            entity.setVersion(StringUtils.hasText(request.version()) ? request.version().trim() : "1.0.0");
            entity.setStatus(StringUtils.hasText(request.status()) ? request.status().trim() : STATUS_PUBLISHED);
        } else if (StringUtils.hasText(request.status())) {
            String status = request.status().trim();
            if (!STATUS_DRAFT.equals(status) && !STATUS_PUBLISHED.equals(status)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "状态只能是 DRAFT 或 PUBLISHED");
            }
            entity.setStatus(status);
        }
        if (request.sortNo() != null) {
            entity.setSortNo(request.sortNo());
        } else if (creating) {
            entity.setSortNo(100);
        }
    }

    private String writeVariables(List<PromptVariableVO> variables) {
        if (variables == null || variables.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(variables);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "变量定义格式有误", e);
        }
    }

    private List<PromptVariableVO> variablesOf(PromptTemplate entity) {
        if (!StringUtils.hasText(entity.getVariables())) {
            return List.of();
        }
        try {
            return objectMapper.readValue(entity.getVariables(), new TypeReference<List<PromptVariableVO>>() {
            });
        } catch (Exception e) {
            // 变量定义坏了不该让整个列表 500：渲染时按「全是必填」处理
            log.warn("提示词 {} 的变量定义解析失败：{}", entity.getPromptKey(), e.getMessage());
            return List.of();
        }
    }

    /** patch +1：1.0.0 → 1.0.1；不合法版本号兜底成 1.0.1 */
    private String bumpPatch(String version) {
        if (version == null || !version.matches("\\d+(\\.\\d+)*")) {
            return "1.0.1";
        }
        String[] parts = version.split("\\.");
        int last = Integer.parseInt(parts[parts.length - 1]) + 1;
        parts[parts.length - 1] = String.valueOf(last);
        return String.join(".", parts);
    }

    private PromptTemplateVO toVO(PromptTemplate entity) {
        return new PromptTemplateVO(
                entity.getId(),
                entity.getPromptKey(),
                entity.getName(),
                entity.getScene(),
                PromptScenes.label(entity.getScene()),
                entity.getChannel(),
                entity.getDescription(),
                entity.getContent(),
                entity.getOutputSpec(),
                entity.getConstraints(),
                entity.getVersion(),
                entity.getStatus(),
                entity.getSortNo(),
                entity.getUseCount(),
                variablesOf(entity));
    }
}
