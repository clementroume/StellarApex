package apex.stellar.rigel.model.enums;

/** How a class is linked to an Aldebaran session (D276). */
public enum SessionLink {
  /** The single session of the box with the track's type and discipline covering the day. */
  AUTO,
  /** Chosen by staff (a session, or none): never undone by the automatic link. */
  MANUAL,
  /** No session: none or several candidates, and no staff choice. */
  NONE
}
