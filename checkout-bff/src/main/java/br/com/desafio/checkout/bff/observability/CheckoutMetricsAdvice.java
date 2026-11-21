package br.com.desafio.checkout.bff.observability;

import br.com.desafio.checkout.bff.CheckoutBffApplication;
import br.com.desafio.checkout.bff.error.ErrorResponse;
import br.com.desafio.checkout.bff.precheckout.PreCheckoutController;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Conta as respostas do BFF no momento em que o corpo é escrito, sem espalhar métricas pelos
 * controllers e pelo {@code GlobalExceptionHandler}: todo {@link ErrorResponse} (do advice de erros
 * ou do {@code FrontendErrorController}) incrementa {@code checkout_errors_total}, e toda resposta
 * do pré-checkout incrementa {@code checkout_precheckout_total} com o resultado.
 *
 * <p>O pré-checkout é reconhecido pelo padrão de rota resolvido pelo Spring MVC, presente também
 * quando a resposta vem de um {@code @ExceptionHandler}.
 */
@RestControllerAdvice(basePackageClasses = CheckoutBffApplication.class)
public class CheckoutMetricsAdvice implements ResponseBodyAdvice<Object> {

  private final CheckoutMetrics metrics;

  public CheckoutMetricsAdvice(CheckoutMetrics metrics) {
    this.metrics = Objects.requireNonNull(metrics, "metrics");
  }

  @Override
  public boolean supports(
      MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
    return true;
  }

  @Override
  public @Nullable Object beforeBodyWrite(
      @Nullable Object body,
      MethodParameter returnType,
      MediaType selectedContentType,
      Class<? extends HttpMessageConverter<?>> selectedConverterType,
      ServerHttpRequest request,
      ServerHttpResponse response) {
    String errorCode = body instanceof ErrorResponse error ? error.errorCode() : null;
    if (errorCode != null) {
      metrics.error(errorCode);
    }
    if (isPreCheckout(request)) {
      metrics.preCheckout(errorCode == null ? CheckoutMetrics.SUCCESS : errorCode);
    }
    return body;
  }

  private static boolean isPreCheckout(ServerHttpRequest request) {
    return request instanceof ServletServerHttpRequest servlet
        && PreCheckoutController.PATH.equals(
            servlet
                .getServletRequest()
                .getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
  }
}
