package br.com.desafio.checkout.bff.config;

import br.com.desafio.checkout.bff.error.ErrorResponse;
import br.com.desafio.checkout.bff.error.ErrorResponseFactory;
import br.com.desafio.checkout.bff.error.FrontendErrorCatalog;
import br.com.desafio.checkout.core.domain.CartId;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

/**
 * Documentação navegável da API em {@code /swagger-ui.html} e {@code /v3/api-docs} (PRD RF-41).
 *
 * <p>Os exemplos de erro não são escritos à mão: para cada {@link FrontendErrorCatalog} listado em
 * {@link ApiErrors}, o {@link ErrorResponseFactory} monta o corpo real (mesmos textos de {@code
 * messages_pt_BR.properties}), serializado pelo mesmo {@link JsonMapper} da API. Assim o Swagger
 * nunca diverge do que o frontend recebe.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

  static final String ERROR_SCHEMA = "ErrorResponse";
  static final String JSON = org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

  /** {@code cartId} fictício usado nos exemplos de erros associados a um carrinho. */
  static final CartId EXAMPLE_CART_ID =
      new CartId(UUID.fromString("3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10"));

  /** Erros que a API devolve com o {@code cartId} do pedido (lançados pelo core com o carrinho). */
  private static final Set<FrontendErrorCatalog> CART_SCOPED =
      EnumSet.of(
          FrontendErrorCatalog.PAYMENT_DECLINED,
          FrontendErrorCatalog.CART_NOT_FOUND,
          FrontendErrorCatalog.CART_EXPIRED,
          FrontendErrorCatalog.PAYMENT_METHOD_NOT_ALLOWED,
          FrontendErrorCatalog.CART_ALREADY_PAID,
          FrontendErrorCatalog.PAYMENT_IN_PROGRESS,
          FrontendErrorCatalog.CHECKOUT_NOT_STARTED);

  @Bean
  OpenAPI checkoutOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("BFF de Checkout de Assinatura")
                .version("v1")
                .description(
                    """
                    Pré-checkout, checkout assíncrono e consulta de status para as telas de \
                    pagamento, sucesso e erro.

                    Fluxo: `POST /operations/pre-checkout` → `POST /operations/checkout` \
                    (`202 PROCESSANDO`) → `GET /operations/checkout/{cartId}` a cada 1 s \
                    (no máximo 15 tentativas) até `APROVADO` ou um `frontendError`.

                    Todo erro usa o mesmo objeto `ErrorResponse`. `SERVICE_UNAVAILABLE` (503) \
                    e `UNEXPECTED_ERROR` (500) são 5xx de propósito, por não serem falhas do \
                    cliente.

                    Cartões de teste: `4242424242424242` aprova e `4000000000000002` recusa \
                    (final `0002`). Pix recusa com o header `X-Payment-Simulation: DECLINE`.\
                    """));
  }

  /** Registra o schema {@code ErrorResponse} (e os que ele referencia) nos componentes. */
  @Bean
  OpenApiCustomizer errorResponseSchema() {
    return openApi -> {
      Map<String, Schema> schemas =
          ModelConverters.getInstance().readAll(new AnnotatedType(ErrorResponse.class));
      schemas.forEach((name, schema) -> openApi.schema(name, schema));
    };
  }

  /** Adiciona as respostas de erro de cada operação anotada com {@link ApiErrors}. */
  @Bean
  OperationCustomizer frontendErrorExamples(ErrorResponseFactory factory, JsonMapper jsonMapper) {
    Objects.requireNonNull(factory, "factory");
    Objects.requireNonNull(jsonMapper, "jsonMapper");
    return (operation, handlerMethod) -> {
      ApiErrors errors = handlerMethod.getMethodAnnotation(ApiErrors.class);
      if (errors == null) {
        return operation;
      }
      if (operation.getResponses() == null) {
        operation.setResponses(new ApiResponses());
      }
      byStatus(errors.value())
          .forEach((status, entries) ->
              operation
                  .getResponses()
                  .addApiResponse(
                      String.valueOf(status.value()),
                      errorResponse(status, entries, factory, jsonMapper)));
      return operation;
    };
  }

  private static Map<HttpStatus, List<FrontendErrorCatalog>> byStatus(
      FrontendErrorCatalog[] entries) {
    return Arrays.stream(entries)
        .distinct()
        .collect(
            Collectors.groupingBy(
                FrontendErrorCatalog::httpStatus, LinkedHashMap::new, Collectors.toList()));
  }

  private static ApiResponse errorResponse(
      HttpStatus status,
      List<FrontendErrorCatalog> entries,
      ErrorResponseFactory factory,
      JsonMapper jsonMapper) {
    MediaType media =
        new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + ERROR_SCHEMA));
    for (FrontendErrorCatalog entry : entries) {
      ErrorResponse body =
          factory.create(entry, CART_SCOPED.contains(entry) ? EXAMPLE_CART_ID : null);
      media.addExamples(
          entry.errorCode(),
          new Example()
              .summary(entry.errorCode() + " — " + body.frontendError().title())
              .value(jsonMapper.convertValue(body, Map.class)));
    }
    String codes =
        entries.stream().map(FrontendErrorCatalog::errorCode).collect(Collectors.joining(", "));
    return new ApiResponse()
        .description(status.getReasonPhrase() + ": " + codes)
        .content(new Content().addMediaType(JSON, media));
  }
}
