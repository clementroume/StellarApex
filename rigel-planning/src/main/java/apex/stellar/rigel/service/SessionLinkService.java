package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.SessionRef;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.enums.SessionLink;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Links classes to the boxes' Aldebaran sessions (D276): automatically to the single session of
 * the track's type and discipline covering the class's day, or by hand (never undone by the
 * automatic link). A started class moving from one session to another moves its participants.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class SessionLinkService {

  private final ParticipationService participationService;

  /**
   * The session a class links to automatically.
   *
   * @param slot The class (with its track).
   * @param refs Sessions of the box covering at least the class's day.
   * @return The single candidate, or null (none or several).
   */
  public static Long autoTarget(Slot slot, Collection<SessionRef> refs) {
    List<Long> candidates =
        refs.stream()
            .filter(r -> r.getGymId().equals(slot.getGymId()))
            .filter(r -> r.covers(slot.getLocalDate()))
            .filter(r -> r.getSessionType() == slot.getTrack().getSessionType())
            .filter(r -> r.getDiscipline() == slot.getTrack().getDiscipline())
            .map(SessionRef::getSessionId)
            .toList();
    return candidates.size() == 1 ? candidates.getFirst() : null;
  }

  /**
   * Recomputes the automatic link of classes (manual links kept).
   *
   * @param slots The classes.
   * @param refs Sessions of the box covering their days.
   * @param affected Collects the sessions whose classes changed.
   */
  public void recomputeAuto(Collection<Slot> slots, Collection<SessionRef> refs, Set<Long> affected) {
    for (Slot slot : slots) {
      if (slot.getSessionLink() != SessionLink.MANUAL) {
        Long target = autoTarget(slot, refs);
        relink(slot, target, target == null ? SessionLink.NONE : SessionLink.AUTO, true, affected);
      }
    }
  }

  /**
   * Links a class to a session (or none). A started class moves its participants: revoked from the
   * old session, confirmed in the new one (D268).
   *
   * @param slot The class.
   * @param sessionId The new session, or null.
   * @param link How it is linked.
   * @param revokeOld Whether to revoke the participants from the old session (false when that
   *     session was deleted: its journals went with it).
   * @param affected Collects the sessions whose classes changed.
   */
  public void relink(
      Slot slot, Long sessionId, SessionLink link, boolean revokeOld, Set<Long> affected) {
    Long old = slot.getSessionId();
    slot.setSessionLink(link);
    if (Objects.equals(old, sessionId)) {
      return;
    }
    slot.setSessionId(sessionId);
    if (old != null) {
      affected.add(old);
    }
    if (sessionId != null) {
      affected.add(sessionId);
    }
    if (slot.getStartedAt() != null && slot.isScheduled()) {
      if (revokeOld) {
        participationService.revokeAll(slot, old);
      }
      participationService.confirmAll(slot);
    }
  }
}
