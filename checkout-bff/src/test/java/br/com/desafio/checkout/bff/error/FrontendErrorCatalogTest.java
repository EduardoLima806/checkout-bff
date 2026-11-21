package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;

class FrontendErrorCatalogTest {

  private static Properties messages;

  @BeforeAll
  static void loadMessages() throws IOException {
    messages = new Properties();
    try (InputStream in =
            FrontendErrorCatalogTest.class.getResourceAsStream("/messages_pt_BR.properties");
        Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
      messages.load(reader);
    }
  }

  @Test
  void catalogHasExactlyTheTwelveCodesOfThePrd() {
    assertThat(FrontendErrorCatalog.values()).hasSize(12);
  }

  @ParameterizedTest(name = "{0} → {1} {2} {3}")
  @CsvSource({
    "INVALID_REQUEST,            400, INTERVENTION, P-1000",
    "PAYMENT_DECLINED,           422, BLOCK,        P-1001",
    "PRODUCT_NOT_FOUND,          422, BLOCK,        P-2001",
    "CART_NOT_FOUND,             404, BLOCK,        P-2002",
    "CART_EXPIRED,               410, BLOCK,        P-2003",
    "PAYMENT_METHOD_NOT_ALLOWED, 422, INTERVENTION, P-2004",
    "INVALID_CARD_DATA,          422, INTERVENTION, P-2005",
    "CART_ALREADY_PAID,          409, BLOCK,        P-2006",
    "PAYMENT_IN_PROGRESS,        409, INTERVENTION, P-2007",
    "CHECKOUT_NOT_STARTED,       409, INTERVENTION, P-2008",
    "SERVICE_UNAVAILABLE,        503, BLOCK,        P-9001",
    "UNEXPECTED_ERROR,           500, BLOCK,        P-9999"
  })
  void entryMatchesPrdTable(
      FrontendErrorCatalog entry, int status, DisplayType displayType, String code) {
    assertThat(entry.httpStatus()).isEqualTo(HttpStatus.valueOf(status));
    assertThat(entry.displayType()).isEqualTo(displayType);
    assertThat(entry.code()).isEqualTo(code);
    assertThat(entry.errorCode()).isEqualTo(entry.name());
  }

  @Test
  void codesAreUnique() {
    Map<String, Long> byCode =
        Arrays.stream(FrontendErrorCatalog.values())
            .collect(Collectors.groupingBy(FrontendErrorCatalog::code, Collectors.counting()));
    assertThat(byCode).allSatisfy((code, count) -> assertThat(count).as(code).isEqualTo(1));
  }

  @ParameterizedTest
  @EnumSource(FrontendErrorCatalog.class)
  void everyMessageKeyExistsAndIsNotBlank(FrontendErrorCatalog entry) {
    assertThat(entry.messageKeys())
        .allSatisfy(key -> assertThat(messages.getProperty(key)).as(key).isNotBlank());
  }

  @ParameterizedTest
  @EnumSource(FrontendErrorCatalog.class)
  void secondaryButtonKeysExistOnlyWhenTheEntryDeclaresIt(FrontendErrorCatalog entry) {
    assertThat(messages.containsKey(entry.secondaryLabelKey()))
        .isEqualTo(entry.hasSecondaryButton());
    assertThat(messages.containsKey(entry.secondaryUrlKey())).isEqualTo(entry.hasSecondaryButton());
  }

  @Test
  void messagesFileHasNoOrphanKeys() {
    Set<String> used =
        Arrays.stream(FrontendErrorCatalog.values())
            .flatMap(entry -> entry.messageKeys().stream())
            .collect(Collectors.toSet());
    assertThat(messages.stringPropertyNames()).containsExactlyInAnyOrderElementsOf(used);
  }

  @ParameterizedTest
  @EnumSource(FrontendErrorCatalog.class)
  void buttonUrlsAreFrontendRoutesOrKnownActions(FrontendErrorCatalog entry) {
    entry.messageKeys().stream()
        .filter(key -> key.endsWith(".url"))
        .map(messages::getProperty)
        .forEach(url -> assertThat(url).matches("RETRY|DISMISS|/[a-z/-]+"));
  }

  @Test
  void paymentDeclinedOffersRetryAndChangeOfPaymentMethod() {
    // PRD → User Experience, passo 5
    assertThat(messages.getProperty("error.PAYMENT_DECLINED.primary-button.url"))
        .isEqualTo("RETRY");
    assertThat(messages.getProperty("error.PAYMENT_DECLINED.secondary-button.url"))
        .isEqualTo("/checkout/pagamento");
  }
}
