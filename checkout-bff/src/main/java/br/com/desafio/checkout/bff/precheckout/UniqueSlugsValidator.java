package br.com.desafio.checkout.bff.precheckout;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Valida {@link UniqueSlugs}: compara os slugs exatamente como enviados, como o core. */
public class UniqueSlugsValidator
    implements ConstraintValidator<UniqueSlugs, List<PreCheckoutRequest.ProductItem>> {

  @Override
  public boolean isValid(
      List<PreCheckoutRequest.ProductItem> products, ConstraintValidatorContext context) {
    if (products == null) {
      return true;
    }
    Set<String> seen = new HashSet<>();
    return products.stream()
        .filter(Objects::nonNull)
        .map(PreCheckoutRequest.ProductItem::slug)
        .filter(Objects::nonNull)
        .allMatch(seen::add);
  }
}
