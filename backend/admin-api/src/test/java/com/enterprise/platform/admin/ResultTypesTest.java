package com.enterprise.platform.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.api.Result;
import org.junit.jupiter.api.Test;

class ResultTypesTest {

  @Test
  void pageResultCarriesListAndPaginationMetadata() {
    PageResult<String> page = PageResult.of(java.util.List.of("a", "b"), 10L, 2L, 2L);

    assertThat(page.list()).containsExactly("a", "b");
    assertThat(page.total()).isEqualTo(10L);
    assertThat(page.page()).isEqualTo(2L);
    assertThat(page.size()).isEqualTo(2L);
    assertThat(PageResult.empty(1L, 20L).list()).isEmpty();
  }

  @Test
  void resultSuccessAndErrorHaveStableShape() {
    Result<String> success = Result.success("data");
    assertThat(success.code()).isZero();
    assertThat(success.data()).isEqualTo("data");
    assertThat(success.traceId()).isNotNull();

    Result<String> error =
        Result.error(com.enterprise.platform.common.exception.ErrorCode.NOT_FOUND);
    assertThat(error.code()).isEqualTo(404);
    assertThat(error.message()).isEqualTo("资源不存在");
  }
}
