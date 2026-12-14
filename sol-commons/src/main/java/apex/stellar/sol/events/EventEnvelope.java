package apex.stellar.sol.events;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What travels between services (D268): an explicit envelope, never a serialized Java class, so the
 * contract does not depend on any service's code.
 *
 * @param id Unique id, written by the producer's outbox; consumers deduplicate on it.
 * @param type {@code <service>.<aggregate>.<fact>}, also the routing key.
 * @param version Version of the payload's contract for this type.
 * @param occurredAt When the fact was committed by the producer.
 * @param producer Name of the producing service.
 * @param payload Identifiers and facts only, never personal data (no name, no e-mail).
 */
public record EventEnvelope(
    UUID id, String type, int version, Instant occurredAt, String producer, JsonNode payload) {

  /**
   * Reads the payload as the contract record of this type.
   *
   * @param payloadType The contract record.
   * @param mapper The service's JSON mapper.
   * @param <T> The contract type.
   * @return The payload.
   */
  public <T> T payloadAs(Class<T> payloadType, JsonMapper mapper) {
    return mapper.treeToValue(payload, payloadType);
  }
}
