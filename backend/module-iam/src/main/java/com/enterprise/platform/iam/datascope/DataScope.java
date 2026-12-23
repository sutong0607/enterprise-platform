package com.enterprise.platform.iam.datascope;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a service method whose Mapper-layer QueryWrapper must apply the current user's data scope.
 * The aspect resolves and installs a {@link DataScopeContext} snapshot for the invocation.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DataScope {}
