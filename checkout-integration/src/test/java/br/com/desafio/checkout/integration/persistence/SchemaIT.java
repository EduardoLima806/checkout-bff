package br.com.desafio.checkout.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** O schema do Flyway, inspecionado direto no catálogo do PostgreSQL. */
class SchemaIT extends PersistenceITSupport {

  /** Nomes que denunciariam o número completo do cartão ou o código de segurança. */
  private static final Pattern SENSITIVE_CARD_COLUMN =
      Pattern.compile(
          "(?i).*(pan|card_?num|card_?number|number|cvv|cvc|cvv2|security_?code|cid).*");

  @Autowired EntityManagerFactory entityManagerFactory;

  @Test
  void migrationV1IsAppliedAndHibernateOnlyValidates() {
    assertThat(
            jdbc.queryForObject(
                "select success from flyway_schema_history where version = '1'", Boolean.class))
        .isTrue();
    assertThat(entityManagerFactory.getProperties())
        .containsEntry("hibernate.hbm2ddl.auto", "validate");
  }

  @Test
  void outboxAndSweeperMigrationsAreApplied() {
    assertThat(
            jdbc.queryForList(
                "select version from flyway_schema_history where success order by installed_rank",
                String.class))
        .containsExactly("1", "2", "3");
    assertThat(
            jdbc.queryForList(
                """
                select column_name
                  from information_schema.columns
                 where table_name = 'event_publication'
                 order by ordinal_position
                """,
                String.class))
        .containsExactly(
            "id",
            "listener_id",
            "event_type",
            "serialized_event",
            "publication_date",
            "completion_date",
            "status",
            "completion_attempts",
            "last_resubmission_date");
  }

  @Test
  void noColumnCanHoldTheFullCardNumberOrTheCvv() {
    List<String> columns =
        jdbc.queryForList(
            """
            select table_name || '.' || column_name
              from information_schema.columns
             where table_schema = 'public'
               and table_name in ('cart', 'cart_item', 'cart_payment_method', 'payment_attempt')
            """,
            String.class);

    assertThat(columns).hasSizeGreaterThan(20);
    assertThat(columns)
        .noneMatch(column -> SENSITIVE_CARD_COLUMN.matcher(column.split("\\.")[1]).matches());
    // O único dado de cartão é a coluna de últimos dígitos, limitada a 4 caracteres.
    Map<String, Object> lastDigits =
        jdbc.queryForMap(
            """
            select data_type, character_maximum_length
              from information_schema.columns
             where table_name = 'payment_attempt' and column_name = 'last_digits'
            """);
    assertThat(lastDigits)
        .containsEntry("data_type", "character")
        .containsEntry("character_maximum_length", 4);
  }

  @Test
  void moneyColumnsAreNumericTenTwo() {
    List<Map<String, Object>> money =
        jdbc.queryForList(
            """
            select table_name, column_name, numeric_precision, numeric_scale
              from information_schema.columns
             where table_schema = 'public'
               and column_name in ('total_amount', 'unit_price', 'amount')
            """);

    assertThat(money).hasSize(3);
    assertThat(money)
        .allSatisfy(column -> {
          assertThat(column).containsEntry("numeric_precision", 10);
          assertThat(column).containsEntry("numeric_scale", 2);
        });
  }

  @Test
  void activeAttemptIndexIsUniqueAndPartial() {
    String definition =
        jdbc.queryForObject(
            "select indexdef from pg_indexes where indexname = 'ux_attempt_active'", String.class);

    assertThat(definition)
        .startsWith("CREATE UNIQUE INDEX ux_attempt_active ON public.payment_attempt")
        .contains("(cart_id)")
        .contains("WHERE")
        .contains("PROCESSANDO")
        .contains("APROVADO")
        .doesNotContain("RECUSADO");
  }
}
