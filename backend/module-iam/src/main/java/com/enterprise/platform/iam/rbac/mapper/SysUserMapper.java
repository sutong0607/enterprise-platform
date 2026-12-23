package com.enterprise.platform.iam.rbac.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.enterprise.platform.iam.rbac.entity.SysUserEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUserEntity> {}
