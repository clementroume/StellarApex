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

/** Planning settings of the boxes (booking window); the zone stays in Antares (D267). */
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
    return repository
        .findById(gymId)
        .map(GymPlanningSettings::getBookingWindowDays)
        .orElse(GymPlanningSettings.DEFAULT_BOOKING_WINDOW_DAYS);
  }

  /**
   * @param gymId The box.
   * @param principal The caller.
   * @return Its settings.
   */
  public PlanningSettingsResponse get(Long gymId, StellarPrincipal principal) {
    return new PlanningSettingsResponse(
        gymId,
        bookingWindowDays(gymId),
        gymFactsService.factsOf(gymId).timeZone(),
        new TrackResponse.Capabilities(security.canManage(gymId, principal)));
  }

  /**
   * Saves the settings (the classes are then written over the new horizon by the caller).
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
    repository.save(settings);
  }
}
