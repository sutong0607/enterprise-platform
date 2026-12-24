package com.enterprise.platform.iam.rbac.service;

import com.enterprise.platform.iam.rbac.entity.SysUserEntity;
import com.enterprise.platform.iam.rbac.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

/**
 * Minimal cross-module user lookup service: the message module must not query IAM tables itself.
 */
@Service
public class UserDirectoryService {

  private final SysUserMapper userMapper;

  public UserDirectoryService(SysUserMapper userMapper) {
    this.userMapper = userMapper;
  }

  /**
   * True when an active (not disabled, not logically deleted) user exists in the current tenant.
   */
  public boolean existsActiveUser(long userId) {
    SysUserEntity user = userMapper.selectById(userId);
    return user != null && Integer.valueOf(1).equals(user.getStatus());
  }
}
