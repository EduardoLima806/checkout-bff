package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Asserções de contrato para respostas de erro: JSON Schema único de {@code ErrorResponse} e
 * ausência de detalhes internos. Reutilizável pelos testes dos endpoints.
 */
public final class ErrorResponseSchema {

  private static final Schema SCHEMA = load();

  /** Nome de classe Java totalmente qualificado (ex.: {@code java.lang.IllegalStateException}). */
  private static final Pattern QUALIFIED_CLASS_NAME =
      Pattern.compile("\\b[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+\\.[A-Z]\\w*");

  private ErrorResponseSchema() {}

  public static void assertValid(String json) {
    List<Error> errors = SCHEMA.validate(json, InputFormat.JSON);
    assertThat(errors).as("violações do JSON Schema em %s", json).isEmpty();
  }

  /** Nenhum stack trace, tipo de exceção ou nome de classe Java no corpo (PRD RF-36). */
  public static void assertNoInternalDetails(String json) {
    assertThat(json)
        .doesNotContain("Exception", "exception", "trace", "\tat ", "java.", "br.com.")
        .doesNotContainPattern(QUALIFIED_CLASS_NAME);
  }

  private static Schema load() {
    try (InputStream in =
        ErrorResponseSchema.class.getResourceAsStream("/error-response.schema.json")) {
      if (in == null) {
        throw new IllegalStateException("error-response.schema.json não encontrado no classpath");
      }
      return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(in);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
