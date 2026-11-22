package com.example.csagent.prompt.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.csagent.prompt.entity.PromptTemplate;
import org.apache.ibatis.annotations.Mapper;

/** 提示词模板表。 */
@Mapper
public interface PromptTemplateMapper extends BaseMapper<PromptTemplate> {
}
