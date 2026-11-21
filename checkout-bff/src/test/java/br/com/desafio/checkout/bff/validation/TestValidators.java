package br.com.desafio.checkout.bff.validation;

import br.com.desafio.checkout.bff.config.CheckoutProperties;
import jakarta.validation.Configuration;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Duration;

/**
 * Bean Validation sem Spring, com as dependências que o {@code SpringConstraintValidatorFactory}
 * injetaria nos validadores customizados.
 */
public final class TestValidators {

  private TestValidators() {}

  public static CheckoutProperties properties(boolean luhnCheckEnabled) {
    return new CheckoutProperties(
        new CheckoutProperties.Cart(Duration.ofMinutes(30)),
        new CheckoutProperties.Card(luhnCheckEnabled),
        new CheckoutProperties.Simulation(false));
  }

  public static Validator validator(boolean luhnCheckEnabled, Clock clock) {
    Configuration<?> configuration = Validation.byDefaultProvider().configure();
    ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
    CheckoutProperties properties = properties(luhnCheckEnabled);
    ConstraintValidatorFactory factory =
        new ConstraintValidatorFactory() {
          @Override
          public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
            if (key == CardNumberValidator.class) {
              return key.cast(new CardNumberValidator(properties));
            }
            if (key == FutureExpiryValidator.class) {
              return key.cast(new FutureExpiryValidator(clock));
            }
            return defaults.getInstance(key);
          }

          @Override
          public void releaseInstance(ConstraintValidator<?, ?> instance) {
            defaults.releaseInstance(instance);
          }
        };
    return configuration.constraintValidatorFactory(factory).buildValidatorFactory().getValidator();
  }
}
