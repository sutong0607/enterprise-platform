package com.enterprise.platform.common.tenant;

/** Resolves the current login user. Stage 2 uses an injectable placeholder provider. */
@FunctionalInterface
public interface CurrentUserProvider {

  CurrentUser getCurrentUser();
}
