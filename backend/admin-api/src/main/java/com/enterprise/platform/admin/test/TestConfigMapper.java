package com.enterprise.platform.admin.test;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * Dev/test-only mapper over sys_config to prove tenant, fill, logic-delete and version handling.
 */
@Mapper
public interface TestConfigMapper extends BaseMapper<TestConfigEntity> {}
