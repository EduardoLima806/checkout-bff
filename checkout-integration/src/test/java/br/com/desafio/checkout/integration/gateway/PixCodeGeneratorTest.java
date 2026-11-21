package br.com.desafio.checkout.integration.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PixCodeGeneratorTest {

  private static final PaymentAttemptId ATTEMPT =
      new PaymentAttemptId(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));

  private final PixCodeGenerator generator = new PixCodeGenerator();

  @Test
  void crcMatchesTheStandardCcittFalseCheckValue() {
    // Valor de verificação do CRC-16/CCITT-FALSE para "123456789".
    assertThat(PixCodeGenerator.crc16("123456789")).isEqualTo("29B1");
  }

  @Test
  void crcMatchesTheExampleOfTheBrCodeManual() {
    // Exemplo do Manual de Padrões para Iniciação do Pix (BCB): CRC esperado 1D3D.
    String payload =
        "00020126580014br.gov.bcb.pix0136123e4567-e12b-12d1-a456-426655440000"
            + "5204000053039865802BR5913Fulano de Tal6008BRASILIA62070503***6304";

    assertThat(PixCodeGenerator.crc16(payload)).isEqualTo("1D3D");
  }

  @Test
  void codeIsAnEmvPayloadWithTheExpectedFields() {
    String code = generator.generate(ATTEMPT, Money.of("39.90", "BRL"));

    Map<String, String> fields = parse(code);
    assertThat(fields)
        .containsEntry("00", "01")
        .containsEntry("01", "12")
        .containsEntry("52", "0000")
        .containsEntry("53", "986")
        .containsEntry("54", "39.90")
        .containsEntry("58", "BR")
        .containsEntry("59", PixCodeGenerator.MERCHANT_NAME)
        .containsEntry("60", PixCodeGenerator.MERCHANT_CITY);
    assertThat(parse(fields.get("26")))
        .containsEntry("00", "br.gov.bcb.pix")
        .containsEntry("01", PixCodeGenerator.PIX_KEY);
    assertThat(parse(fields.get("62"))).containsEntry("05", "0f8fad5bd9cb469fa16570867728950e");
    assertThat(code).startsWith("000201");
  }

  @Test
  void codeEndsWithAValidCrc() {
    String code = generator.generate(ATTEMPT, Money.of("79.80", "BRL"));

    String withoutCrc = code.substring(0, code.length() - 4);
    assertThat(withoutCrc).endsWith(PixCodeGenerator.CRC_FIELD);
    assertThat(code.substring(code.length() - 4))
        .matches("[0-9A-F]{4}")
        .isEqualTo(PixCodeGenerator.crc16(withoutCrc));
  }

  @Test
  void differentAttemptsGetDifferentCodes() {
    Money amount = Money.of("19.90", "BRL");

    assertThat(generator.generate(PaymentAttemptId.newId(), amount))
        .isNotEqualTo(generator.generate(PaymentAttemptId.newId(), amount));
  }

  @Test
  void sameAttemptAlwaysGetsTheSameCode() {
    Money amount = Money.of("19.90", "BRL");

    assertThat(generator.generate(ATTEMPT, amount)).isEqualTo(generator.generate(ATTEMPT, amount));
  }

  @Test
  void onlyBrlIsAccepted() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> generator.generate(ATTEMPT, Money.of("10.00", "USD")))
        .withMessageContaining("USD");
  }

  @Test
  void argumentsAreRequired() {
    assertThatNullPointerException()
        .isThrownBy(() -> generator.generate(null, Money.of("1.00", "BRL")));
    assertThatNullPointerException().isThrownBy(() -> generator.generate(ATTEMPT, null));
  }

  /** Lê um nível de TLV: id (2), tamanho (2) e valor. Falha se o tamanho não fechar. */
  private static Map<String, String> parse(String tlv) {
    Map<String, String> fields = new LinkedHashMap<>();
    int i = 0;
    while (i < tlv.length()) {
      String id = tlv.substring(i, i + 2);
      int length = Integer.parseInt(tlv.substring(i + 2, i + 4));
      fields.put(id, tlv.substring(i + 4, i + 4 + length));
      i += 4 + length;
    }
    assertThat(i).as("TLV consumido por inteiro").isEqualTo(tlv.length());
    return fields;
  }
}
