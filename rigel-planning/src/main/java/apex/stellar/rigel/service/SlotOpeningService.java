package apex.stellar.rigel.service;

import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.repository.BookingRepository;
import apex.stellar.rigel.repository.SlotRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opens the classes that began (D266): their booked members are presumed present and, when the
 * class is linked, their journal is pushed to Aldebaran; members still waiting got no place (D292). Idempotent through {@code
 * slots.started_at}; one instance at a time (D280).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SlotOpeningService {

  /** Classes opened per run at most (the next run takes the rest). */
  static final int BATCH = 200;

  private final SlotRepository slotRepository;
  private final BookingRepository bookingRepository;
  private final ParticipationService participationService;
  private final Clock clock;

  /**
   * Opens the classes begun and not opened yet.
   *
   * @return Classes opened.
   */
  @Transactional
  public int openStarted() {
    if (!slotRepository.tryLockTask("rigel.slots.open")) {
      return 0;
    }
    Instant now = clock.instant();
    List<Slot> slots = slotRepository.findToOpen(now, Limit.of(BATCH));
    for (Slot slot : slots) {
      slot.setStartedAt(now);
      participationService.confirmAll(slot);
      bookingRepository.expireWaitlist(slot.getId(), now);
    }
    if (!slots.isEmpty()) {
      log.debug("Opened {} classes", slots.size());
    }
    return slots.size();
  }
}
