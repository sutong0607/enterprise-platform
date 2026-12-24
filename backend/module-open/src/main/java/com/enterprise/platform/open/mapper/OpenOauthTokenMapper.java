package com.enterprise.platform.open.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.open.entity.OpenOauthTokenEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OpenOauthTokenMapper extends BaseMapper<OpenOauthTokenEntity> {}
