package br.com.desafio.checkout.bff.observability;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.DispatcherType;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

  private static final String UUID_PATTERN =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  @Test
  void generatesAnIdWhenTheHeaderIsMissing() throws Exception {
    Seen seen = run(new MockHttpServletRequest("POST", "/operations/checkout"));

    assertThat(seen.mdc()).matches(UUID_PATTERN);
    assertThat(seen.attribute()).isEqualTo(seen.mdc());
    assertThat(seen.response().getHeader(CorrelationIdFilter.HEADER)).isEqualTo(seen.mdc());
  }

  @Test
  void reusesTheIdSentByTheClient() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/operations/checkout");
    request.addHeader(CorrelationIdFilter.HEADER, "front-123:abc_DEF.9");

    Seen seen = run(request);

    assertThat(seen.mdc()).isEqualTo("front-123:abc_DEF.9");
    assertThat(seen.attribute()).isEqualTo("front-123:abc_DEF.9");
    assertThat(seen.response().getHeader(CorrelationIdFilter.HEADER))
        .isEqualTo("front-123:abc_DEF.9");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "com espaço",
        "linha\nquebrada",
        "{\"json\":1}",
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
      })
  void unsafeClientValuesAreReplaced(String header) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
    request.addHeader(CorrelationIdFilter.HEADER, header);

    Seen seen = run(request);

    assertThat(seen.mdc()).matches(UUID_PATTERN);
  }

  @Test
  void clearsTheMdcAfterTheRequest() throws Exception {
    MockFilterChain chain =
        new MockFilterChain() {
          @Override
          public void doFilter(
              jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
            LogContext.cartId("cart-1");
          }
        };

    filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

    assertThat(MDC.get(LogContext.CORRELATION_ID)).isNull();
    assertThat(MDC.get(LogContext.CART_ID)).isNull();
  }

  @Test
  void errorDispatchKeepsTheOriginalId() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
    request.setDispatcherType(DispatcherType.ERROR);
    request.setAttribute(CorrelationIdFilter.ATTRIBUTE, "original-id");

    Seen seen = run(request);

    assertThat(seen.mdc()).isEqualTo("original-id");
    assertThat(seen.response().getHeader(CorrelationIdFilter.HEADER)).isEqualTo("original-id");
  }

  private Seen run(MockHttpServletRequest request) throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<String> mdc = new AtomicReference<>();
    MockFilterChain chain =
        new MockFilterChain() {
          @Override
          public void doFilter(
              jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
            mdc.set(MDC.get(LogContext.CORRELATION_ID));
          }
        };
    filter.doFilter(request, response, chain);
    return new Seen(
        mdc.get(), (String) request.getAttribute(CorrelationIdFilter.ATTRIBUTE), response);
  }

  private record Seen(String mdc, String attribute, MockHttpServletResponse response) {}
}
