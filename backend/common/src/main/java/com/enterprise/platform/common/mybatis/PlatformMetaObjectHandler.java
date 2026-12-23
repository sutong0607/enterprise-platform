package com.enterprise.platform.common.mybatis;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.CurrentUserProvider;
import com.enterprise.platform.common.tenant.TenantContext;
import java.time.LocalDateTime;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

/** Automatically fills the common created/updated audit columns. */
@Component
public class PlatformMetaObjectHandler implements MetaObjectHandler {

  private final CurrentUserProvider currentUserProvider;

  public PlatformMetaObjectHandler(CurrentUserProvider currentUserProvider) {
    this.currentUserProvider = currentUserProvider;
  }

  @Override
  public void insertFill(MetaObject metaObject) {
    long userId = currentUserId();
    LocalDateTime now = LocalDateTime.now();
    setFieldValByName("createdBy", userId, metaObject);
    setFieldValByName("createdAt", now, metaObject);
    setFieldValByName("updatedBy", userId, metaObject);
    setFieldValByName("updatedAt", now, metaObject);
  }

  @Override
  public void updateFill(MetaObject metaObject) {
    long userId = currentUserId();
    LocalDateTime now = LocalDateTime.now();
    setFieldValByName("updatedBy", userId, metaObject);
    setFieldValByName("updatedAt", now, metaObject);
  }

  private long currentUserId() {
    CurrentUser currentUser = TenantContext.get();
    if (currentUser == null) {
      currentUser = currentUserProvider.getCurrentUser();
    }
    return currentUser == null ? 0L : currentUser.userId();
  }
}
