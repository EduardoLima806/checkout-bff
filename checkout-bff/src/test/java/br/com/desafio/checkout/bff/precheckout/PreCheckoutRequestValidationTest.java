package br.com.desafio.checkout.bff.precheckout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.bff.precheckout.PreCheckoutRequest.ProductItem;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PreCheckoutRequestValidationTest {

  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void setUp() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void tearDown() {
    factory.close();
  }

  @Test
  void distinctSlugsAreValid() {
    assertThat(validate(item("basico"), item("premium"), item("familia"))).isEmpty();
  }

  @Test
  void repeatedSlugViolatesUniqueSlugsOnTheProductsField() {
    Set<ConstraintViolation<PreCheckoutRequest>> violations =
        validate(item("premium"), item("basico"), item("premium"));

    assertThat(violations)
        .singleElement()
        .satisfies(violation -> {
          assertThat(violation.getPropertyPath()).hasToString("products");
          assertThat(violation.getConstraintDescriptor().getAnnotation())
              .isInstanceOf(UniqueSlugs.class);
        });
  }

  @Test
  void slugsAreComparedExactly() {
    assertThat(validate(item("premium"), item("Premium"))).isEmpty();
  }

  @Test
  void nullOrEmptyListIsInvalid() {
    assertThat(validator.validate(new PreCheckoutRequest(null))).hasSize(1);
    assertThat(validator.validate(new PreCheckoutRequest(List.of()))).hasSize(1);
  }

  @Test
  void nullItemIsRejectedOnlyByNotNull() {
    assertThat(validate(item("premium"), null))
        .singleElement()
        .satisfies(violation ->
            assertThat(violation.getPropertyPath().toString()).startsWith("products["));
  }

  @Test
  void blankOrTooLongSlugIsInvalid() {
    assertThat(validate(item(" "))).isNotEmpty();
    assertThat(validate(item(" premium "))).hasSize(1);
    assertThat(validate(item("pre mium"))).hasSize(1);
    assertThat(validate(item(null))).hasSize(1);
    assertThat(validate(item("x".repeat(65)))).hasSize(1);
    assertThat(validate(item("x".repeat(64)))).isEmpty();
  }

  @Test
  void validatorAcceptsNullList() {
    assertThat(new UniqueSlugsValidator().isValid(null, null)).isTrue();
  }

  private static ProductItem item(String slug) {
    return new ProductItem(slug);
  }

  private static Set<ConstraintViolation<PreCheckoutRequest>> validate(ProductItem... items) {
    return validator.validate(new PreCheckoutRequest(Arrays.asList(items)));
  }
}
