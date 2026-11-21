package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.domain.BusinessError;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class BusinessErrorMapperTest {

  @ParameterizedTest
  @EnumSource(BusinessError.class)
  void everyBusinessErrorMapsToTheCatalogEntryWithTheSameErrorCode(BusinessError error) {
    assertThat(BusinessErrorMapper.toCatalog(error)).isNotNull();
    assertThat(BusinessErrorMapper.toCatalog(error).errorCode()).isEqualTo(error.name());
  }

  @Test
  void onlyInfrastructureEntriesHaveNoBusinessError() {
    Set<FrontendErrorCatalog> mapped =
        Arrays.stream(BusinessError.values())
            .map(BusinessErrorMapper::toCatalog)
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(FrontendErrorCatalog.class)));

    assertThat(EnumSet.complementOf(EnumSet.copyOf(mapped)))
        .containsExactlyInAnyOrder(
            FrontendErrorCatalog.SERVICE_UNAVAILABLE, FrontendErrorCatalog.UNEXPECTED_ERROR);
  }
}
