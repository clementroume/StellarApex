package apex.stellar.rigel.service;

import apex.stellar.rigel.dto.PlanningSettingsRequest;
import apex.stellar.rigel.dto.PlanningSettingsResponse;
import apex.stellar.rigel.dto.TrackResponse;
import apex.stellar.rigel.model.entities.GymPlanningSettings;
import apex.stellar.rigel.repository.GymPlanningSettingsRepository;
import apex.stellar.rigel.security.PlanningSecurity;
import apex.stellar.sol.identity.StellarPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planning settings of the boxes (booking window, cancellation deadline, waitlist margin, missed
 * classes); the zone stays in Antares (D267).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlanningSettingsService {

  private final GymPlanningSettingsRepository repository;
  private final GymFactsService gymFactsService;
  private final PlanningSecurity security;

  /**
   * @param gymId The box.
   * @return Its booking window, in days (14 without settings).
   */
  public int bookingWindowDays(Long gymId) {
    return settingsOf(gymId).bookingWindowDays();
  }

  /**
   * @param gymId The box.
   * @return Its booking rules (defaults without settings).
   */
  public BookingSettings settingsOf(Long gymId) {
    return repository.findById(gymId).map(BookingSettings::of).orElse(BookingSettings.DEFAULTS);
  }

  /**
   * @param gymId The box.
   * @param principal The caller.
   * @return Its settings.
   */
  public PlanningSettingsResponse get(Long gymId, StellarPrincipal principal) {
    BookingSettings settings = settingsOf(gymId);
    return new PlanningSettingsResponse(
        gymId,
        settings.bookingWindowDays(),
        settings.cancellationDeadlineMinutes(),
        settings.promotionMarginMinutes(),
        settings.noShowLimit(),
        settings.noShowPeriodDays(),
        settings.plansRequired(),
        gymFactsService.factsOf(gymId).timeZone(),
        new TrackResponse.Capabilities(security.canManage(gymId, principal)));
  }

  /**
   * Saves the settings (the classes are then written over the new horizon by the caller); a field
   * left null keeps its value.
   *
   * @param gymId The box.
   * @param request The settings.
   */
  @Transactional
  public void update(Long gymId, PlanningSettingsRequest request) {
    GymFactsService.requirePhysical(gymFactsService.factsOf(gymId));
    GymPlanningSettings settings =
        repository.findById(gymId).orElseGet(() -> GymPlanningSettings.builder().gymId(gymId).build());
    settings.setBookingWindowDays(request.bookingWindowDays());
    if (request.cancellationDeadlineMinutes() != null) {
      settings.setCancellationDeadlineMinutes(request.cancellationDeadlineMinutes());
    }
    if (request.promotionMarginMinutes() != null) {
      settings.setPromotionMarginMinutes(request.promotionMarginMinutes());
    }
    if (request.noShowLimit() != null) {
      settings.setNoShowLimit(request.noShowLimit() == 0 ? null : request.noShowLimit());
    }
    if (request.noShowPeriodDays() != null) {
      settings.setNoShowPeriodDays(request.noShowPeriodDays());
    }
    if (request.plansRequired() != null) {
      settings.setPlansRequired(request.plansRequired());
    }
    repository.save(settings);
  }
}
