package br.com.desafio.checkout.bff.error;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Substitui o {@code BasicErrorController} do Boot: falhas que não passam pelo {@link
 * GlobalExceptionHandler} (ex.: lançadas em filtros do servlet) também saem no formato {@link
 * ErrorResponse} (PRD RF-36), e nunca no JSON padrão do Spring com {@code trace} ou {@code
 * exception}.
 */
@RestController
public class FrontendErrorController implements ErrorController {

  private static final Logger LOG = LoggerFactory.getLogger(FrontendErrorController.class);

  private final ErrorResponseFactory factory;

  public FrontendErrorController(ErrorResponseFactory factory) {
    this.factory = Objects.requireNonNull(factory, "factory");
  }

  @RequestMapping("${server.error.path:${error.path:/error}}")
  ResponseEntity<ErrorResponse> error(HttpServletRequest request) {
    HttpStatus status = resolveStatus(request);
    if (status.is4xxClientError()) {
      LOG.warn("Requisição inválida fora do Spring MVC ({})", status.value());
      return factory.toResponseEntity(FrontendErrorCatalog.INVALID_REQUEST, null);
    }
    Object error = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
    if (error instanceof Throwable throwable) {
      LOG.error("Erro inesperado fora do Spring MVC", throwable);
    } else {
      LOG.error("Erro inesperado fora do Spring MVC ({})", status.value());
    }
    return factory.toResponseEntity(FrontendErrorCatalog.UNEXPECTED_ERROR, null);
  }

  private static HttpStatus resolveStatus(HttpServletRequest request) {
    if (request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer code) {
      HttpStatus status = HttpStatus.resolve(code);
      if (status != null) {
        return status;
      }
    }
    return HttpStatus.INTERNAL_SERVER_ERROR;
  }
}
