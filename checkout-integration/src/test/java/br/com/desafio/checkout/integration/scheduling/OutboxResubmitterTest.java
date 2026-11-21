package br.com.desafio.checkout.integration.scheduling;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.events.IncompleteEventPublications;

class OutboxResubmitterTest {

  @Test
  void resubmitsPendingPublicationsOlderThanTheConfiguredAge() {
    IncompleteEventPublications publications = mock(IncompleteEventPublications.class);

    new OutboxResubmitter(
            publications,
            new OutboxResubmissionProperties(true, Duration.ofSeconds(15), Duration.ofSeconds(20)))
        .resubmit();

    verify(publications).resubmitIncompletePublicationsOlderThan(Duration.ofSeconds(20));
  }
}
