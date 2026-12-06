package com.example.csagent.ai.service;

import com.example.csagent.ai.dto.AiModelSaveRequest;
import com.example.csagent.ai.dto.AiModelTestRequest;
import com.example.csagent.ai.vo.AiModelProfileVO;
import com.example.csagent.ai.vo.AiModelTestVO;
import com.example.csagent.ai.vo.AiProviderVO;

import java.util.List;

public interface AiModelService {

    List<AiProviderVO> providers();

    List<AiModelProfileVO> list();

    AiModelProfileVO get(Long id);

    AiModelProfileVO create(AiModelSaveRequest request);

    AiModelProfileVO update(Long id, AiModelSaveRequest request);

    void delete(Long id);

    AiModelProfileVO activate(Long id);

    AiModelTestVO test(AiModelTestRequest request);

    /** 应用启动后：有启用配置则热切换，否则沿用 yml。 */
    void applyActiveOnStartup();
}
