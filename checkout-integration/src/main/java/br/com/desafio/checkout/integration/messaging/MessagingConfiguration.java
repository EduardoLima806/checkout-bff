package br.com.desafio.checkout.integration.messaging;

import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.integration.observability.ListenerCorrelationAdvice;
import br.com.desafio.checkout.integration.observability.MessageCorrelation;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pagamento assíncrono (techspec → Integration Points → RabbitMQ).
 *
 * <ul>
 *   <li><b>Saída</b>: {@link OutboxPaymentEventPublisher} grava o evento no registry do Spring
 *       Modulith; o Modulith o externaliza depois do commit pelo {@link
 *       ConfirmingRabbitMessagingTemplate} (só conta como entregue com publisher confirm).
 *   <li><b>Topologia</b>: exchange, fila durável, DLX e DLQ de {@link PaymentTopology}, declaradas
 *       pelo {@code RabbitAdmin} do Boot.
 *   <li><b>Entrada</b>: {@link PaymentRequestedListener} em um container com retry stateless
 *       (backoff exponencial). Esgotadas as tentativas, a mensagem vai para a DLQ, sem requeue.
 * </ul>
 *
 * <p>Precisa rodar antes da {@code RabbitAutoConfiguration} e da {@code
 * EventExternalizationAutoConfiguration}, para que o template e a configuração de externalização
 * daqui prevaleçam sobre os padrões (ver {@code IntegrationAutoConfiguration}).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PaymentMessagingProperties.class)
public class MessagingConfiguration {

  public static final String LISTENER_CONTAINER_FACTORY = "paymentListenerContainerFactory";

  @Bean
  @ConditionalOnMissingBean(PaymentEventPublisher.class)
  OutboxPaymentEventPublisher paymentEventPublisher(
      ApplicationEventPublisher publisher, PaymentMetrics metrics) {
    return new OutboxPaymentEventPublisher(publisher, metrics);
  }

  /**
   * Externaliza todo evento anotado com {@code @Externalized}, roteado pela própria anotação. O
   * padrão do Modulith só considera eventos do pacote da aplicação ({@code ..bff}), e o {@link
   * PaymentRequestedMessage} mora neste módulo.
   *
   * <p>O {@code correlationId} e o {@code cartId} também vão como headers AMQP (aplicados pelo
   * {@link ConfirmingRabbitMessagingTemplate}): o listener os põe no MDC antes de converter o
   * corpo, e qualquer consumidor (ou o painel do RabbitMQ) correlaciona a mensagem sem ler o
   * payload.
   */
  @Bean
  EventExternalizationConfiguration eventExternalizationConfiguration() {
    return EventExternalizationConfiguration.externalizing()
        .select(EventExternalizationConfiguration.annotatedAsExternalized())
        .headers(PaymentRequestedMessage.class, MessagingConfiguration::correlationHeaders)
        .build();
  }

  static Map<String, Object> correlationHeaders(PaymentRequestedMessage message) {
    return Map.of(
        MessageCorrelation.CORRELATION_ID,
        message.correlationId(),
        MessageCorrelation.CART_ID,
        message.cartId().toString());
  }

  /** Substitui o {@code RabbitMessagingTemplate} do Boot, que o Modulith usa para publicar. */
  @Bean
  ConfirmingRabbitMessagingTemplate rabbitMessagingTemplate(
      RabbitTemplate rabbitTemplate,
      PaymentMessagingProperties properties,
      EventExternalizationConfiguration externalization) {
    return new ConfirmingRabbitMessagingTemplate(
        rabbitTemplate, properties.confirmTimeout(), externalization::getHeadersFor);
  }

  /** JSON (Jackson 3 da aplicação) no template e nos listeners. */
  @Bean
  @ConditionalOnMissingBean(MessageConverter.class)
  JacksonJsonMessageConverter amqpMessageConverter(JsonMapper jsonMapper) {
    return new JacksonJsonMessageConverter(jsonMapper);
  }

  @Bean
  Declarables paymentTopology() {
    TopicExchange exchange = ExchangeBuilder.topicExchange(PaymentTopology.EXCHANGE).build();
    DirectExchange deadLetterExchange =
        ExchangeBuilder.directExchange(PaymentTopology.DEAD_LETTER_EXCHANGE).build();
    Queue queue =
        QueueBuilder.durable(PaymentTopology.QUEUE)
            .deadLetterExchange(PaymentTopology.DEAD_LETTER_EXCHANGE)
            .deadLetterRoutingKey(PaymentTopology.ROUTING_KEY)
            .build();
    Queue deadLetterQueue = QueueBuilder.durable(PaymentTopology.DEAD_LETTER_QUEUE).build();
    Binding binding = BindingBuilder.bind(queue).to(exchange).with(PaymentTopology.ROUTING_KEY);
    Binding deadLetterBinding =
        BindingBuilder.bind(deadLetterQueue)
            .to(deadLetterExchange)
            .with(PaymentTopology.ROUTING_KEY);
    return new Declarables(
        exchange, deadLetterExchange, queue, deadLetterQueue, binding, deadLetterBinding);
  }

  /**
   * Parte da configuração {@code spring.rabbitmq.listener.simple.*} do Boot (conversor, {@code
   * auto-startup}, concorrência, observation) e acrescenta o retry e o encaminhamento para a DLQ. O
   * {@link ListenerCorrelationAdvice} vem antes do retry: as novas tentativas e o log da DLQ saem
   * com o {@code correlationId} no MDC.
   */
  @Bean(LISTENER_CONTAINER_FACTORY)
  SimpleRabbitListenerContainerFactory paymentListenerContainerFactory(
      SimpleRabbitListenerContainerFactoryConfigurer configurer,
      ConnectionFactory connectionFactory,
      PaymentMessagingProperties properties) {
    SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
    configurer.configure(factory, connectionFactory);
    factory.setDefaultRequeueRejected(false);
    factory.setAdviceChain(
        new ListenerCorrelationAdvice(),
        RetryInterceptorBuilder.stateless()
            .maxRetries(properties.maxAttempts() - 1)
            .backOffOptions(
                properties.initialInterval().toMillis(),
                properties.multiplier(),
                properties.maxInterval().toMillis())
            .recoverer(new DeadLetterRecoverer())
            .build());
    return factory;
  }

  @Bean
  PaymentRequestedListener paymentRequestedListener(ProcessPaymentUseCase processPayment) {
    return new PaymentRequestedListener(processPayment);
  }
}
