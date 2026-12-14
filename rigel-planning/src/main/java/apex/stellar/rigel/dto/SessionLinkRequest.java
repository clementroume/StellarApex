package apex.stellar.rigel.dto;

/**
 * Links a class to a session by hand, or gives it back to the automatic link (D276).
 *
 * @param sessionId The Aldebaran session, or null for none.
 * @param automatic Back to the automatic link (sessionId ignored).
 */
public record SessionLinkRequest(Long sessionId, boolean automatic) {}
