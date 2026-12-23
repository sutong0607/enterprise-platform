package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.iam.datascope.DataScopeCriteria;
import com.enterprise.platform.iam.datascope.DataScopePolicy;
import com.enterprise.platform.iam.datascope.DataScopeType;
import com.enterprise.platform.iam.datascope.DeptPathUtils;
import com.enterprise.platform.iam.datascope.ResolvedDataScope;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DataScopeUnitTests {

  @Test
  void codesMatchTheStageFourContract() {
    assertThat(DataScopeType.fromCode("1")).contains(DataScopeType.ALL);
    assertThat(DataScopeType.fromCode("2")).contains(DataScopeType.DEPT);
    assertThat(DataScopeType.fromCode("3")).contains(DataScopeType.DEPT_AND_CHILDREN);
    assertThat(DataScopeType.fromCode("4")).contains(DataScopeType.SELF);
    assertThat(DataScopeType.fromCode("5")).contains(DataScopeType.CUSTOM);
    assertThat(DataScopeType.fromCode("DEPT")).contains(DataScopeType.DEPT);
    assertThat(DataScopeType.fromCode("9")).isEmpty();
    assertThat(DataScopeType.fromCode(null)).isEmpty();
  }

  @Test
  void multipleRolesUseTheWidestScopeAndUnknownRolesFallBackToSelf() {
    assertThat(DataScopePolicy.choose(List.of())).isEqualTo(DataScopeType.SELF);
    assertThat(DataScopePolicy.choose(List.of("unknown"))).isEqualTo(DataScopeType.SELF);
    assertThat(DataScopePolicy.choose(List.of("4"))).isEqualTo(DataScopeType.SELF);
    assertThat(DataScopePolicy.choose(List.of("2", "4"))).isEqualTo(DataScopeType.DEPT);
    assertThat(DataScopePolicy.choose(List.of("2", "5"))).isEqualTo(DataScopeType.CUSTOM);
    assertThat(DataScopePolicy.choose(List.of("3", "5")))
        .isEqualTo(DataScopeType.DEPT_AND_CHILDREN);
    assertThat(DataScopePolicy.choose(List.of("1", "3"))).isEqualTo(DataScopeType.ALL);
  }

  @Test
  void allScopeAddsNoPredicate() {
    QueryWrapper<Object> wrapper = new QueryWrapper<>();
    DataScopeCriteria.apply(wrapper, ResolvedDataScope.all());
    assertThat(wrapper.getSqlSegment()).isBlank();
    assertThat(wrapper.getParamNameValuePairs()).isEmpty();
  }

  @Test
  void deptScopeUsesCurrentDepartmentEquality() {
    QueryWrapper<Object> wrapper = new QueryWrapper<>();
    DataScopeCriteria.apply(wrapper, ResolvedDataScope.dept(7L));
    assertThat(wrapper.getSqlSegment()).contains("dept_id =");
    assertThat(wrapper.getParamNameValuePairs()).containsValue(7L);
  }

  @Test
  void deptAndChildrenScopeUsesSubtreeDepartmentSet() {
    QueryWrapper<Object> wrapper = new QueryWrapper<>();
    DataScopeCriteria.apply(wrapper, ResolvedDataScope.deptAndChildren(2L, List.of(2L, 3L, 4L)));
    assertThat(wrapper.getSqlSegment()).contains("dept_id IN");
    assertThat(wrapper.getParamNameValuePairs().values()).contains(2L, 3L, 4L);
  }

  @Test
  void selfScopeUsesCreatedBy() {
    QueryWrapper<Object> wrapper = new QueryWrapper<>();
    DataScopeCriteria.apply(wrapper, ResolvedDataScope.self(42L));
    assertThat(wrapper.getSqlSegment()).contains("created_by =");
    assertThat(wrapper.getParamNameValuePairs()).containsValue(42L);
  }

  @Test
  void customScopeUsesTheConfiguredDepartmentSet() {
    ResolvedDataScope scope = ResolvedDataScope.custom(List.of(5L, 2L, 5L));
    assertThat(scope.deptIds()).containsExactly(2L, 5L);
    QueryWrapper<Object> wrapper = new QueryWrapper<>();
    DataScopeCriteria.apply(wrapper, scope);
    assertThat(wrapper.getSqlSegment()).contains("dept_id IN");
    assertThat(wrapper.getParamNameValuePairs().values()).contains(2L, 5L);
  }

  @Test
  void emptyOrMissingScopeDeniesAllRows() {
    QueryWrapper<Object> missing = new QueryWrapper<>();
    DataScopeCriteria.apply(missing);
    assertThat(missing.getSqlSegment().replace(" ", "")).contains("1=0");

    QueryWrapper<Object> emptyCustom = new QueryWrapper<>();
    DataScopeCriteria.apply(emptyCustom, ResolvedDataScope.custom(Set.of()));
    assertThat(emptyCustom.getSqlSegment().replace(" ", "")).contains("1=0");

    QueryWrapper<Object> emptyDept = new QueryWrapper<>();
    DataScopeCriteria.apply(emptyDept, ResolvedDataScope.dept(null));
    assertThat(emptyDept.getSqlSegment().replace(" ", "")).contains("1=0");
  }

  @Test
  void deptSubtreePrefixRespectsPathBoundaries() {
    assertThat(DeptPathUtils.likePattern("/1/2/")).isEqualTo("/1/2/%");
    assertThat(DeptPathUtils.likePattern("/1/2")).isEqualTo("/1/2/%");
    assertThat(DeptPathUtils.likePattern(null)).isNull();

    assertThat(DeptPathUtils.isInSubtree("/1/2/", "/1/2/")).isTrue();
    assertThat(DeptPathUtils.isInSubtree("/1/2/3/", "/1/2/")).isTrue();
    assertThat(DeptPathUtils.isInSubtree("/1/2/3/", "/1/2")).isTrue();
    assertThat(DeptPathUtils.isInSubtree("/1/20/3/", "/1/2/")).isFalse();
    assertThat(DeptPathUtils.isInSubtree(null, "/1/2/")).isFalse();
  }
}
