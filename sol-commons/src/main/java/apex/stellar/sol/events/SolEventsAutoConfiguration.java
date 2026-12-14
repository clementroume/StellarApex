package apex.stellar.sol.events;

import java.time.Clock;
import java.util.List;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Events between services (D268, D281, D285), on when {@code sol.events.enabled=true}: outbox
 * writer, relay to RabbitMQ, topology and, when the service declares {@link EventHandler} beans,
 * its queue listener. The service provides the {@code outbox_events} / {@code processed_events}
 * tables in its own schema (Flyway) and {@code spring.rabbitmq.publisher-confirm-type=correlated}.
 * With Micrometer on the classpath, {@link OutboxMetrics} reports the outbox lag (D280).
 */
@AutoConfiguration(
    afterName = {
      "org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration",
      "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
      "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration"
    })
@ConditionalOnClass({RabbitTemplate.class, jakarta.persistence.EntityManager.class})
@ConditionalOnBooleanProperty("sol.events.enabled")
@AutoConfigurationPackage(basePackageClasses = OutboxEvent.class)
@EnableScheduling
@EnableConfigurationProperties(SolEventsProperties.class)
public class SolEventsAutoConfiguration {

  /**
   * @param properties Event settings.
   * @param handlers The service's handlers (none for a pure producer).
   * @return Exchanges, and this service's queues when it consumes.
   */
  @Bean
  public Declarables solEventTopology(
      SolEventsProperties properties, ObjectProvider<EventHandler> handlers) {
    List<String> types = handlers.orderedStream().map(EventHandler::type).toList();
    return EventTopology.declarables(
        types.isEmpty() ? null : properties.queueName(), types, properties.deliveryLimit());
  }

  /**
   * @param mapper JSON mapper.
   * @param clock Application clock.
   * @return The outbox writer.
   */
  @Bean
  public EventPublisher eventPublisher(JsonMapper mapper, Clock clock) {
    return new EventPublisher(mapper, clock);
  }

  /**
   * @param rabbit Rabbit template.
   * @param transactionManager The service's transaction manager.
   * @param mapper JSON mapper.
   * @param clock Application clock.
   * @param properties Event settings.
   * @return The relay.
   */
  @Bean
  public OutboxRelay outboxRelay(
      RabbitTemplate rabbit,
      PlatformTransactionManager transactionManager,
      JsonMapper mapper,
      Clock clock,
      SolEventsProperties properties) {
    return new OutboxRelay(
        rabbit, new TransactionTemplate(transactionManager), mapper, clock, properties);
  }

  /**
   * @param handlers The service's handlers.
   * @param transactionManager The service's transaction manager.
   * @param mapper JSON mapper.
   * @param clock Application clock.
   * @param properties Event settings.
   * @return The dispatcher of this service's queue.
   */
  @Bean
  @ConditionalOnBean(EventHandler.class)
  public EventDispatcher eventDispatcher(
      List<EventHandler> handlers,
      PlatformTransactionManager transactionManager,
      JsonMapper mapper,
      Clock clock,
      SolEventsProperties properties) {
    return new EventDispatcher(
        handlers,
        new TransactionTemplate(transactionManager),
        mapper,
        clock,
        properties.deliveryLimit());
  }

  /**
   * One listener per instance on the service's queue; RabbitMQ spreads events between instances
   * (D280). Acknowledged after the handler's commit, redelivered on failure.
   *
   * @param connectionFactory Rabbit connection factory.
   * @param dispatcher The dispatcher.
   * @param properties Event settings.
   * @return The listener container.
   */
  @Bean
  @ConditionalOnBean(EventHandler.class)
  public SimpleMessageListenerContainer solEventListener(
      ConnectionFactory connectionFactory,
      EventDispatcher dispatcher,
      SolEventsProperties properties) {
    SimpleMessageListenerContainer container =
        new SimpleMessageListenerContainer(connectionFactory);
    container.setQueueNames(properties.queueName());
    container.setMessageListener(dispatcher);
    container.setAcknowledgeMode(AcknowledgeMode.AUTO);
    container.setDefaultRequeueRejected(true);
    container.setPrefetchCount(10);
    container.setMissingQueuesFatal(false);
    return container;
  }

  /** Outbox lag metrics (D280), when Micrometer is present (actuator). */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(name = "io.micrometer.core.instrument.binder.MeterBinder")
  static class OutboxMetricsConfiguration {

    /**
     * @param transactionManager The service's transaction manager.
     * @param clock Application clock.
     * @param properties Event settings.
     * @return The outbox lag gauges, bound to every meter registry by Spring Boot.
     */
    @Bean
    OutboxMetrics outboxMetrics(
        PlatformTransactionManager transactionManager,
        Clock clock,
        SolEventsProperties properties) {
      return new OutboxMetrics(
          new TransactionTemplate(transactionManager), clock, properties.producer());
    }
  }
}
