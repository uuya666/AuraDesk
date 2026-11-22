package com.example.csagent.prompt;

import com.example.csagent.common.BizException;
import com.example.csagent.prompt.dto.PromptSaveRequest;
import com.example.csagent.prompt.entity.PromptTemplate;
import com.example.csagent.prompt.mapper.PromptTemplateMapper;
import com.example.csagent.prompt.service.impl.PromptLibraryServiceImpl;
import com.example.csagent.prompt.vo.PromptRenderVO;
import com.example.csagent.prompt.vo.PromptSceneVO;
import com.example.csagent.prompt.vo.PromptTemplateVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 提示词服务：版本递增、标识去重、渲染缺口。 */
class PromptLibraryServiceTest {

    private PromptTemplateMapper mapper;
    private PromptLibraryServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(PromptTemplateMapper.class);
        service = new PromptLibraryServiceImpl(mapper, new ObjectMapper());
    }

    @Test
    @DisplayName("改正文升 patch 版本；只改名字不动版本")
    void bumpsPatchOnlyWhenContentChanges() {
        PromptTemplate entity = template(1L, "1.0.0", "旧正文 {{message}}");
        when(mapper.selectById(1L)).thenReturn(entity);
        when(mapper.updateById(any(PromptTemplate.class))).thenReturn(1);

        service.update(1L, request("新名字", "新正文 {{message}}"));
        assertThat(entity.getVersion()).isEqualTo("1.0.1");

        service.update(1L, request("再改个名字", "新正文 {{message}}"));
        assertThat(entity.getVersion()).isEqualTo("1.0.1");
    }

    @Test
    @DisplayName("标识重复直接 409，不覆盖已有模板")
    void rejectsDuplicateKey() {
        when(mapper.selectCount(any())).thenReturn(1L);

        PromptSaveRequest req = new PromptSaveRequest("chat.generic", "重复的", "chat", "chat",
                "", "正文", List.of(), "", "", null, null, 1, "");

        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");
    }

    @Test
    @DisplayName("归档后不再允许编辑")
    void archivedCannotEdit() {
        PromptTemplate entity = template(2L, "1.0.0", "正文");
        entity.setStatus("ARCHIVED");
        when(mapper.selectById(2L)).thenReturn(entity);

        assertThatThrownBy(() -> service.update(2L, request("名字", "正文")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("归档");
    }

    @Test
    @DisplayName("渲染时缺必填变量返回 missing，选填缺失被抹掉")
    void renderReportsMissingAndDropsOptional() {
        PromptTemplate entity = template(3L, "1.0.0", "问题：{{question}} 订单：{{orderNo}}");
        entity.setVariables("[{\"name\":\"question\",\"required\":true},"
                + "{\"name\":\"orderNo\",\"required\":false}]");
        when(mapper.selectById(3L)).thenReturn(entity);

        PromptRenderVO vo = service.render(3L, Map.of("question", "能退吗"));

        assertThat(vo.text()).isEqualTo("问题：能退吗 订单：");
        assertThat(vo.missing()).isEmpty();

        PromptRenderVO blank = service.render(3L, Map.of());
        assertThat(blank.missing()).containsExactly("question");
        assertThat(blank.text()).contains("{{question}}");
    }

    @Test
    @DisplayName("新建时补默认值：PUBLISHED、1.0.0、排序 100")
    void fillsDefaultsOnCreate() {
        when(mapper.selectCount(any())).thenReturn(0L);
        // 真库是自增主键，mock 里手动回填，否则 create 回查详情报 404
        when(mapper.insert(any(PromptTemplate.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, PromptTemplate.class).setId(9L);
            return 1;
        });
        when(mapper.selectById(9L)).thenReturn(template(9L, "1.0.0", "你好 {{message}}"));

        PromptSaveRequest req = new PromptSaveRequest("chat.hello", "打招呼", "chat", null,
                null, "你好 {{message}}", List.of(), null, null, null, null, null, null);
        service.create(req);

        ArgumentCaptor<PromptTemplate> captor = ArgumentCaptor.forClass(PromptTemplate.class);
        verify(mapper).insert(captor.capture());
        PromptTemplate saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo("PUBLISHED");
        assertThat(saved.getVersion()).isEqualTo("1.0.0");
        assertThat(saved.getSortNo()).isEqualTo(100);
        assertThat(saved.getChannel()).isEqualTo("chat");
    }

    @Test
    @DisplayName("列表出参带中文场景名，前端不用自己映射")
    void listCarriesSceneLabel() {
        when(mapper.selectList(any())).thenReturn(List.of(template(4L, "1.0.0", "正文")));

        List<PromptTemplateVO> list = service.list(null, null, null);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).sceneLabel()).isEqualTo("商品推荐");
    }

    @Test
    @DisplayName("后台要草稿时按状态过滤；ALL 不加状态条件")
    void listFiltersByRequestedStatus() {
        when(mapper.selectList(any())).thenReturn(List.of());

        assertThat(service.list(null, null, null)).isEmpty();
        assertThat(PromptLibraryServiceImpl.resolveStatus(null)).isEqualTo("PUBLISHED");
        assertThat(PromptLibraryServiceImpl.resolveStatus("draft")).isEqualTo("DRAFT");
        // ALL 返回 null = 调用方不加 status 条件，草稿与归档才会一起出来
        assertThat(PromptLibraryServiceImpl.resolveStatus("ALL")).isNull();
    }

    @Test
    @DisplayName("scenes(true) 把没有模板的已知场景也列出来，count 为 0")
    void scenesIncludeEmptyForAdmin() {
        when(mapper.selectList(any())).thenReturn(List.of(template(5L, "1.0.0", "正文")));

        assertThat(service.scenes(false)).hasSize(1);

        List<PromptSceneVO> all = service.scenes(true);
        assertThat(all).hasSizeGreaterThan(1);
        assertThat(all).anySatisfy(s -> {
            assertThat(s.scene()).isEqualTo("router");
            assertThat(s.count()).isZero();
        });
    }

    private static PromptTemplate template(Long id, String version, String content) {
        PromptTemplate entity = new PromptTemplate();
        entity.setId(id);
        entity.setPromptKey("product-advisor.recommend");
        entity.setName("按需求选货");
        entity.setScene("product-advisor");
        entity.setChannel("chat");
        entity.setDescription("");
        entity.setContent(content);
        entity.setVariables("[{\"name\":\"message\",\"required\":true}]");
        entity.setOutputSpec("");
        entity.setConstraints("");
        entity.setVersion(version);
        entity.setStatus("PUBLISHED");
        entity.setSortNo(10);
        entity.setUseCount(0);
        return entity;
    }

    private static PromptSaveRequest request(String name, String content) {
        return new PromptSaveRequest(null, name, "product-advisor", "chat", "", content,
                List.of(), "", "", null, null, null, "");
    }
}
