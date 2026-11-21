package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.APPROVED_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CART_ID;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CVV;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.DEBIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.card;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.request;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.CheckoutStatus;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class CheckoutMapperTest {

  @Test
  void cardBecomesASnapshotWithOnlyHolderAndLastDigits() {
    StartCheckoutCommand command =
        CheckoutMapper.toCommand(request(CREDIT, card()), SimulationHint.NONE, null);

    assertThat(command.cartId()).isEqualTo(new CartId(CART_ID));
    assertThat(command.methodName()).isEqualTo(CREDIT);
    assertThat(command.card()).contains(new CardSnapshot("Ana Souza", "4242"));
    assertThat(command.hint()).isEqualTo(SimulationHint.NONE);
    assertThat(command.correlationId()).isNull();
  }

  @Test
  void panAndCvvDoNotReachTheCore() {
    StartCheckoutCommand command =
        CheckoutMapper.toCommand(request(CREDIT, card()), SimulationHint.NONE, null);

    // CardSnapshot não tem campo para PAN/CVV; o toString do comando cobre tudo o que ele carrega.
    assertThat(CardSnapshot.class.getRecordComponents())
        .extracting(c -> c.getName())
        .containsExactly("holderName", "lastDigits");
    assertThat(command.toString()).doesNotContain(APPROVED_PAN, "424242424242", "cvv", CVV);
  }

  @Test
  void pixHasNoCard() {
    StartCheckoutCommand command =
        CheckoutMapper.toCommand(request(PIX, null), SimulationHint.DECLINE, "corr-1");

    assertThat(command.card()).isEmpty();
    assertThat(command.hint()).isEqualTo(SimulationHint.DECLINE);
    assertThat(command.correlationId()).isEqualTo("corr-1");
  }

  @ParameterizedTest
  @ValueSource(strings = {"DECLINE", "decline", " Decline "})
  void declineHeaderIsHonouredOnlyWhenSimulationIsEnabled(String header) {
    assertThat(CheckoutMapper.toHint(header, true)).isEqualTo(SimulationHint.DECLINE);
    assertThat(CheckoutMapper.toHint(header, false)).isEqualTo(SimulationHint.NONE);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "APPROVE", "NONE", "DECLINED", "DECLINE,DECLINE"})
  void otherHeaderValuesAreIgnored(String header) {
    assertThat(CheckoutMapper.toHint(header, true)).isEqualTo(SimulationHint.NONE);
  }

  @Test
  void acceptedResponseCarriesTheCartAndTheProcessingStatus() {
    PaymentAttempt attempt =
        PaymentAttempt.start(
            PaymentAttemptId.newId(),
            new CartId(CART_ID),
            CREDIT,
            new Money(new BigDecimal("39.90"), Currency.getInstance("BRL")),
            "4242",
            "corr",
            Instant.parse("2026-11-20T12:00:00Z"));

    assertThat(CheckoutMapper.toProcessing(attempt))
        .isEqualTo(new CheckoutProcessingResponse(CART_ID, "PROCESSANDO"));
  }

  // ---------------------------------------------------------------- polling (RF-28 a RF-30)

  @Test
  void processingStatusMapsToTheProcessingResponse() {
    assertThat(CheckoutMapper.toStatusResponse(StatusFixtures.processing(PIX)))
        .isEqualTo(new CheckoutProcessingResponse(CART_ID, "PROCESSANDO"));
  }

  @Test
  void approvedCardMapsToTheSuccessContractWithLastDigits() {
    CheckoutStatusResponse response =
        CheckoutMapper.toStatusResponse(StatusFixtures.approvedCard(DEBIT, "1234"));

    assertThat(response)
        .isEqualTo(
            new CheckoutSuccessResponse(
                CART_ID,
                "APROVADO",
                Instant.parse("2026-11-20T12:00:01Z"),
                new CheckoutSuccessResponse.Payment(
                    DEBIT, "1234", null, new BigDecimal("39.90"), "BRL"),
                List.of(
                    new CheckoutSuccessResponse.ProductResponse(
                        "premium", "Plano Premium", new BigDecimal("39.90")))));
  }

  @Test
  void approvedPixMapsToTheSuccessContractWithPixCodeInsteadOfLastDigits() {
    CheckoutSuccessResponse response =
        (CheckoutSuccessResponse) CheckoutMapper.toStatusResponse(StatusFixtures.approvedPix());

    assertThat(response.payment().pixCode()).isEqualTo(StatusFixtures.PIX_CODE);
    assertThat(response.payment().lastDigits()).isNull();
    assertThat(response.payment().method()).isEqualTo(PIX);
  }

  @Test
  void paidAtIsTruncatedToSeconds() {
    CheckoutSuccessResponse response =
        CheckoutMapper.toSuccess(
            StatusFixtures.cart(CartStatus.PAID),
            StatusFixtures.attempt(CREDIT, "4242", null, PaymentStatus.APROVADO));

    assertThat(StatusFixtures.PROCESSED_AT.getNano()).isPositive();
    assertThat(response.paidAt()).isEqualTo(Instant.parse("2026-11-20T12:00:01Z"));
  }

  @Test
  void declinedAttemptHasNoStatusResponse() {
    CheckoutStatus declined =
        new CheckoutStatus(
            StatusFixtures.cart(CartStatus.OPEN),
            StatusFixtures.attempt(CREDIT, "0002", null, PaymentStatus.RECUSADO));

    assertThatIllegalStateException()
        .isThrownBy(() -> CheckoutMapper.toStatusResponse(declined))
        .withMessageContaining("recusada");
  }

  @Test
  void approvedAttemptWithoutProcessingDateIsADefect() {
    PaymentAttempt withoutDate =
        PaymentAttempt.restore(
            PaymentAttemptId.newId(),
            new CartId(CART_ID),
            CREDIT,
            PaymentStatus.APROVADO,
            StatusFixtures.AMOUNT,
            "4242",
            null,
            null,
            "corr",
            StatusFixtures.CREATED_AT,
            null);

    assertThatIllegalStateException()
        .isThrownBy(
            () -> CheckoutMapper.toSuccess(StatusFixtures.cart(CartStatus.PAID), withoutDate));
  }
}
