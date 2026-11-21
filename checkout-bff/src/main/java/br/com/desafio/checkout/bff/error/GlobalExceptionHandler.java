package br.com.desafio.checkout.bff.error;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * Converte qualquer falha em {@link ErrorResponse} (PRD RF-34 a RF-38).
 *
 * <p>Os logs registram apenas códigos, nomes de campo e tipos de exceção, nunca valores enviados
 * pelo cliente: o corpo do checkout pode conter o número do cartão e o CVV.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  /** Violações neste caminho do corpo do checkout viram {@code INVALID_CARD_DATA}. */
  static final String CARD_FIELD = "paymentMethod.card";

  private final ErrorResponseFactory factory;

  public GlobalExceptionHandler(ErrorResponseFactory factory) {
    this.factory = Objects.requireNonNull(factory, "factory");
  }

  @ExceptionHandler(CheckoutException.class)
  ResponseEntity<ErrorResponse> handleCheckout(CheckoutException ex) {
    FrontendErrorCatalog entry = BusinessErrorMapper.toCatalog(ex.error());
    CartId cartId = ex.cartId().orElse(null);
    LOG.warn("Erro de negócio {} (cartId={})", entry.errorCode(), cartId);
    return factory.toResponseEntity(entry, cartId);
  }

  @ExceptionHandler(ExternalServiceUnavailableException.class)
  ResponseEntity<ErrorResponse> handleUnavailable(ExternalServiceUnavailableException ex) {
    LOG.error("Serviço externo indisponível: {}", ex.service(), ex);
    return factory.toResponseEntity(FrontendErrorCatalog.SERVICE_UNAVAILABLE, null);
  }

  /** Cobre {@code MethodArgumentNotValidException} ({@code @Valid @RequestBody}), sua subclasse. */
  @ExceptionHandler(BindException.class)
  ResponseEntity<ErrorResponse> handleInvalidBody(BindException ex) {
    boolean onlyFieldErrors = ex.getGlobalErrorCount() == 0;
    return validationFailure(ex.getFieldErrors(), onlyFieldErrors);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ErrorResponse> handleInvalidParameters(HandlerMethodValidationException ex) {
    List<ParameterErrors> beanResults = ex.getBeanResults();
    boolean onlyFieldErrors =
        ex.getValueResults().isEmpty()
            && ex.getCrossParameterValidationResults().isEmpty()
            && beanResults.stream().allMatch(errors -> errors.getGlobalErrorCount() == 0);
    List<FieldError> fieldErrors =
        beanResults.stream().flatMap(errors -> errors.getFieldErrors().stream()).toList();
    return validationFailure(fieldErrors, onlyFieldErrors);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
    // A mensagem do parser pode citar trechos do corpo (ex.: o número do cartão): não é logada.
    LOG.warn("Corpo da requisição ilegível ({})", rootCauseType(ex));
    return factory.toResponseEntity(FrontendErrorCatalog.INVALID_REQUEST, null);
  }

  /**
   * Path variable ou parâmetro com tipo inválido (ex.: {@code cartId} que não é UUID). {@link
   * ConversionNotSupportedException} (falta de conversor) é defeito do servidor, não do cliente.
   */
  @ExceptionHandler(TypeMismatchException.class)
  ResponseEntity<ErrorResponse> handleTypeMismatch(TypeMismatchException ex) {
    if (ex instanceof ConversionNotSupportedException) {
      return handleAny(ex);
    }
    LOG.warn("Parâmetro com tipo inválido: {}", ex.getPropertyName());
    return factory.toResponseEntity(FrontendErrorCatalog.INVALID_REQUEST, null);
  }

  /**
   * Último recurso. Exceções do Spring MVC com status 4xx (rota inexistente, método ou mídia não
   * suportados, parâmetro com tipo inválido...) viram {@code INVALID_REQUEST}; o resto vira {@code
   * UNEXPECTED_ERROR}, sem nenhum detalhe interno na resposta.
   */
  @ExceptionHandler(Exception.class)
  ResponseEntity<ErrorResponse> handleAny(Exception ex) {
    if (ex instanceof org.springframework.web.ErrorResponse framework
        && framework.getStatusCode().is4xxClientError()) {
      LOG.warn(
          "Requisição inválida: {} ({})", ex.getClass().getSimpleName(), framework.getStatusCode());
      return factory.toResponseEntity(FrontendErrorCatalog.INVALID_REQUEST, null);
    }
    LOG.error("Erro inesperado", ex);
    return factory.toResponseEntity(FrontendErrorCatalog.UNEXPECTED_ERROR, null);
  }

  private ResponseEntity<ErrorResponse> validationFailure(
      List<FieldError> fieldErrors, boolean onlyFieldErrors) {
    List<String> fields = fieldErrors.stream().map(FieldError::getField).distinct().toList();
    boolean onlyCardFields =
        onlyFieldErrors && !fields.isEmpty() && fields.stream().allMatch(this::isCardField);
    FrontendErrorCatalog entry =
        onlyCardFields
            ? FrontendErrorCatalog.INVALID_CARD_DATA
            : FrontendErrorCatalog.INVALID_REQUEST;
    LOG.warn("Validação falhou: {} (campos={})", entry.errorCode(), fields);
    return factory.toResponseEntity(entry, null);
  }

  private boolean isCardField(String field) {
    return field.equals(CARD_FIELD) || field.startsWith(CARD_FIELD + ".");
  }

  private static String rootCauseType(Throwable ex) {
    Throwable root = ex;
    while (root.getCause() != null && root.getCause() != root) {
      root = root.getCause();
    }
    return root.getClass().getSimpleName();
  }
}
