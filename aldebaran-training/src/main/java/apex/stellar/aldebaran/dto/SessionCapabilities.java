package apex.stellar.aldebaran.dto;

/**
 * Per-user flags of a session, computed per request.
 *
 * @param canModify The user may edit the session (fields, blocks, visibility); blocks carry their
 *     own {@link BlockCapabilities}.
 * @param canDelete The user may delete the session: false once someone logged it (journals point
 *     to a dated session). The date and the type are then locked too.
 * @param contentVisible The user reads the blocks' content.
 * @param canLog The user may log the session ("Séance faite") now.
 * @param participant The user takes part in the session (author of a personal session, member of
 *     the box): "Séance faite" opens to them on its first day. A platform admin reading someone
 *     else's session does not (D321).
 */
public record SessionCapabilities(
    boolean canModify,
    boolean canDelete,
    boolean contentVisible,
    boolean canLog,
    boolean participant) {}
