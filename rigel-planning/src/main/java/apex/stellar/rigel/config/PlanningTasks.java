package apex.stellar.rigel.config;

import apex.stellar.rigel.repository.RecurringSlotRepository;
import apex.stellar.rigel.service.ScheduleService;
import apex.stellar.rigel.service.SlotOpeningService;
import apex.stellar.rigel.service.WaitlistService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled tasks of Rigel, safe on several instances (D280): classes written over the horizon
 * (D262, every hour, idempotent and locked per box) and classes opened at their start (D266, every
 * minute, one instance at a time), with the catch-up of the waitlist promotions (D292).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(name = "application.planning.tasks.enabled", matchIfMissing = true)
public class PlanningTasks {

  private final RecurringSlotRepository recurringSlotRepository;
  private final ScheduleService scheduleService;
  private final SlotOpeningService slotOpeningService;
  private final WaitlistService waitlistService;
  private final Clock clock;

  /** Writes the classes of every box's recurring week up to its horizon. */
  @Scheduled(cron = "${application.planning.generate-cron:0 7 * * * *}")
  public void generate() {
    LocalDate since = LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(1);
    for (Long gymId : recurringSlotRepository.findGymIdsValidFrom(since)) {
      try {
        scheduleService.generate(gymId);
      } catch (RuntimeException e) {
        log.warn("Classes of box {} not written this time", gymId, e);
      }
    }
  }

  /** Opens the classes that began. */
  @Scheduled(
      fixedDelayString = "${application.planning.open-interval-ms:60000}",
      initialDelayString = "${application.planning.open-initial-delay-ms:15000}")
  public void open() {
    slotOpeningService.openStarted();
    waitlistService.promoteAll();
  }
}
