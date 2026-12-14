package apex.stellar.sol.events;

import java.util.function.Consumer;

/**
 * Handles one event type in a consumer service. Declaring a handler bean binds the service's queue
 * to that type; the handler runs inside a transaction that also records the event as processed, so
 * it runs once per event even when the broker delivers it twice.
 */
public interface EventHandler {

  /**
   * @return The event type handled ({@code <service>.<aggregate>.<fact>}).
   */
  String type();

  /**
   * Applies the event. Must be idempotent on the facts (a replay from the dead-letter queue after a
   * fix runs it again with a new delivery). An exception rolls back and redelivers the event; past
   * the queue's delivery limit it goes to the dead-letter queue.
   *
   * @param event The event.
   */
  void handle(EventEnvelope event);

  /**
   * A handler from a function, for a service declaring its handlers as beans.
   *
   * @param type The event type.
   * @param action What to do with each event.
   * @return The handler.
   */
  static EventHandler of(String type, Consumer<EventEnvelope> action) {
    return new EventHandler() {
      @Override
      public String type() {
        return type;
      }

      @Override
      public void handle(EventEnvelope event) {
        action.accept(event);
      }
    };
  }
}
