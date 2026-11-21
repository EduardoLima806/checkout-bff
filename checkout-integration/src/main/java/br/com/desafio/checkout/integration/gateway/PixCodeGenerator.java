package br.com.desafio.checkout.integration.gateway;

import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Gera um código Pix "copia e cola" <b>simulado</b> (PRD RF-30). Tem a forma de um BR Code: payload
 * EMV em TLV (id de 2 dígitos, tamanho de 2 dígitos e valor) terminado pelo CRC16-CCITT no campo
 * {@code 63}. A chave é fictícia: o código não pode ser pago (fora do escopo).
 *
 * <p>Campos: {@code 00} versão do payload, {@code 01} iniciação ({@code 12} = uso único), {@code
 * 26} conta do recebedor (GUI {@code br.gov.bcb.pix} e chave), {@code 52} MCC, {@code 53} moeda
 * ({@code 986} = BRL), {@code 54} valor, {@code 58} país, {@code 59} nome, {@code 60} cidade,
 * {@code 62/05} txid e {@code 63} CRC.
 *
 * <p>O txid é o id da tentativa sem hífens (32 caracteres alfanuméricos), o que liga o código à
 * tentativa. O formato segue a regra de txid da API Pix de cobrança (26 a 35 caracteres
 * alfanuméricos); o BR Code estático limitaria o campo a 25.
 */
public final class PixCodeGenerator {

  static final String PIX_KEY = "pagamentos@checkout.example";
  static final String MERCHANT_NAME = "CHECKOUT ASSINATURAS";
  static final String MERCHANT_CITY = "SAO PAULO";
  static final String CRC_FIELD = "6304";

  private static final String BRL = "BRL";
  private static final String BRL_NUMERIC_CODE = "986";

  /**
   * @throws IllegalArgumentException se a moeda não for BRL (Pix só opera em reais)
   */
  public String generate(PaymentAttemptId attemptId, Money amount) {
    Objects.requireNonNull(attemptId, "attemptId");
    Objects.requireNonNull(amount, "amount");
    if (!BRL.equals(amount.currencyCode())) {
      throw new IllegalArgumentException("Pix só aceita BRL: " + amount.currencyCode());
    }
    String txid = attemptId.value().toString().replace("-", "");
    String payload =
        field("00", "01")
            + field("01", "12")
            + field("26", field("00", "br.gov.bcb.pix") + field("01", PIX_KEY))
            + field("52", "0000")
            + field("53", BRL_NUMERIC_CODE)
            + field("54", amount.amount().toPlainString())
            + field("58", "BR")
            + field("59", MERCHANT_NAME)
            + field("60", MERCHANT_CITY)
            + field("62", field("05", txid))
            + CRC_FIELD;
    return payload + crc16(payload);
  }

  /**
   * CRC-16/CCITT-FALSE (polinômio {@code 0x1021}, valor inicial {@code 0xFFFF}, sem reflexão e sem
   * XOR final), o algoritmo do BR Code, em 4 dígitos hexadecimais maiúsculos.
   */
  static String crc16(String data) {
    int crc = 0xFFFF;
    for (byte b : data.getBytes(StandardCharsets.UTF_8)) {
      crc ^= (b & 0xFF) << 8;
      for (int bit = 0; bit < 8; bit++) {
        crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
      }
    }
    return "%04X".formatted(crc & 0xFFFF);
  }

  private static String field(String id, String value) {
    if (value.length() > 99) {
      throw new IllegalArgumentException("campo EMV " + id + " passa de 99 caracteres");
    }
    return id + "%02d".formatted(value.length()) + value;
  }
}
