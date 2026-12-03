package apex.stellar.aldebaran.mapper;

import apex.stellar.aldebaran.dto.MovementSummaryResponse;
import apex.stellar.aldebaran.dto.ScoreLineResponse;
import apex.stellar.aldebaran.dto.ScoreRequest;
import apex.stellar.aldebaran.dto.ScoreResponse;
import apex.stellar.aldebaran.dto.ScoreSetResponse;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.enums.Unit;
import apex.stellar.aldebaran.service.CatalogRules;
import apex.stellar.aldebaran.service.LineVersions;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;

/**
 * Mapper for converting between {@link Score} entities and DTOs.
 *
 * <p><b>Conversion Strategy:</b>
 *
 * <ul>
 *   <li><b>Normalization (Request -> Entity):</b> Converts user-provided units (e.g., LBS, MILES)
 *       into system canonical units (KG, METERS) using {@link Unit#toBase(double)}.
 *   <li><b>Display (Entity -> Response):</b> Converts canonical units back to the user's preferred
 *       display unit (stored in the entity) using {@link Unit#fromBase(double)}.
 *   <li><b>Time Handling:</b> Aggregates split time inputs (Minutes/Seconds) into total seconds for
 *       storage and splits them back for display.
 * </ul>
 */
@Mapper(
    componentModel = "spring",
    unmappedTargetPolicy = ReportingPolicy.IGNORE,
    uses = {WodMapper.class})
public interface ScoreMapper {

  // -------------------------------------------------------------------------
  // Entity -> Response
  // -------------------------------------------------------------------------

  /**
   * Maps a Score entity to a ScoreResponse DTO by transforming and formatting various properties.
   *
   * @param score The WOD score entity to be transformed into a response object.
   * @return A ScoreResponse containing the transformed data from the WOD score entity.
   */
  @Mapping(target = "wodSummary", source = "wod")
  @Mapping(target = "userId", source = "userId")
  @Mapping(target = "timeMinutesPart", source = "score", qualifiedByName = "calculateMinutes")
  @Mapping(target = "timeSecondsPart", source = "score", qualifiedByName = "calculateSeconds")
  @Mapping(target = "maxWeight", source = "score", qualifiedByName = "mapMaxWeightToDisplay")
  @Mapping(target = "totalLoad", source = "score", qualifiedByName = "mapTotalLoadToDisplay")
  @Mapping(target = "totalDistance", source = "score", qualifiedByName = "mapDistanceToDisplay")
  @Mapping(target = "weightUnit", source = "weightDisplayUnit")
  @Mapping(target = "distanceUnit", source = "distanceDisplayUnit")
  @Mapping(target = "sets", source = "score", qualifiedByName = "mapSetsToDisplay")
  @Mapping(target = "lines", source = "score", qualifiedByName = "mapLinesToDisplay")
  @Mapping(target = "roundReps", source = "score", qualifiedByName = "roundReps")
  @Mapping(target = "teamId", source = "team.id")
  @Mapping(target = "teamMemberIds", source = "team.memberIds")
  @Mapping(target = "roundTimes", source = "score", qualifiedByName = "roundTimes")
  @Mapping(target = "memberValue", source = "score", qualifiedByName = "mapMemberValueToDisplay")
  ScoreResponse toResponse(Score score);

  // -------------------------------------------------------------------------
  // Request -> Entity
  // -------------------------------------------------------------------------
  /**
   * Maps a ScoreRequest to a Score entity while applying specific transformations and ignoring
   * certain fields.
   *
   * @param request The ScoreRequest containing the data to transform into a Score entity.
   * @return A Score entity populated with the transformed data from the request.
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "wod", ignore = true)
  @Mapping(target = "userId", ignore = true)
  @Mapping(target = "loggedAt", ignore = true)
  @Mapping(target = "personalRecord", ignore = true)
  @Mapping(target = "division", ignore = true)
  @Mapping(target = "ageGroup", ignore = true)
  @Mapping(target = "sets", ignore = true) // Converted and checked by ScoreService
  @Mapping(target = "lines", ignore = true) // Converted and checked by ScoreService
  @Mapping(target = "scaledOfficial", ignore = true) // Computed by ScoreService
  @Mapping(target = "rxPlus", ignore = true) // Computed by ScoreService
  @Mapping(target = "sessionLogId", ignore = true) // Checked by ScoreService
  @Mapping(target = "sessionBlockId", ignore = true) // Derived by ScoreService
  @Mapping(target = "verificationRequested", ignore = true) // Competition WODs only
  @Mapping(target = "roundTimes", ignore = true) // Built by ScoreService (lot E)
  @Mapping(target = "memberValueKg", ignore = true) // Set per member by ScoreService (lot E)
  @Mapping(target = "timeSeconds", source = "request", qualifiedByName = "calculateTotalSeconds")
  @Mapping(target = "timeDisplayUnit", source = "request", qualifiedByName = "inferTimeDisplayUnit")
  @Mapping(target = "maxWeightKg", source = "request", qualifiedByName = "normalizeMaxWeight")
  @Mapping(target = "totalLoadKg", source = "request", qualifiedByName = "normalizeTotalLoad")
  @Mapping(
      target = "totalDistanceMeters",
      source = "request",
      qualifiedByName = "normalizeDistance")
  @Mapping(target = "weightDisplayUnit", source = "weightUnit")
  @Mapping(target = "distanceDisplayUnit", source = "distanceUnit")
  Score toEntity(ScoreRequest request);

  /**
   * Updates an existing Score entity with data from a ScoreRequest while applying specific
   * transformations and ignoring certain fields.
   *
   * @param request The ScoreRequest containing the data to be used for updating the entity.
   * @param entity The Score entity to be updated. This is the target object of the mapping.
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "wod", ignore = true)
  @Mapping(target = "userId", ignore = true)
  @Mapping(target = "loggedAt", ignore = true)
  @Mapping(target = "personalRecord", ignore = true)
  @Mapping(target = "division", ignore = true)
  @Mapping(target = "ageGroup", ignore = true)
  @Mapping(target = "sets", ignore = true) // Converted and checked by ScoreService
  @Mapping(target = "lines", ignore = true) // Converted and checked by ScoreService
  @Mapping(target = "scaledOfficial", ignore = true) // Computed by ScoreService
  @Mapping(target = "rxPlus", ignore = true) // Computed by ScoreService
  @Mapping(target = "sessionLogId", ignore = true) // Checked by ScoreService
  @Mapping(target = "sessionBlockId", ignore = true) // Derived by ScoreService
  @Mapping(target = "verificationRequested", ignore = true) // Competition WODs only
  @Mapping(target = "roundTimes", ignore = true) // Built by ScoreService (lot E)
  @Mapping(target = "memberValueKg", ignore = true) // Set per member by ScoreService (lot E)
  @Mapping(target = "timeSeconds", source = "request", qualifiedByName = "calculateTotalSeconds")
  @Mapping(target = "timeDisplayUnit", source = "request", qualifiedByName = "inferTimeDisplayUnit")
  @Mapping(target = "maxWeightKg", source = "request", qualifiedByName = "normalizeMaxWeight")
  @Mapping(target = "totalLoadKg", source = "request", qualifiedByName = "normalizeTotalLoad")
  @Mapping(
      target = "totalDistanceMeters",
      source = "request",
      qualifiedByName = "normalizeDistance")
  @Mapping(target = "weightDisplayUnit", source = "weightUnit")
  @Mapping(target = "distanceDisplayUnit", source = "distanceUnit")
  void updateEntity(ScoreRequest request, @MappingTarget Score entity);

  // -------------------------------------------------------------------------
  // Time Logic Helpers
  // -------------------------------------------------------------------------

  /**
   * Calculates the total duration in seconds from separate minutes and seconds inputs.
   *
   * @param req The score request containing time fields.
   * @return The total time in seconds, or null if no time is provided.
   */
  @SuppressWarnings("unused")
  @Named("calculateTotalSeconds")
  default Integer calculateTotalSeconds(ScoreRequest req) {
    if (req.timeMinutes() == null && req.timeSeconds() == null) {
      return null;
    }
    int mins = req.timeMinutes() != null ? req.timeMinutes() : 0;
    int secs = req.timeSeconds() != null ? req.timeSeconds() : 0;
    return (mins * 60) + secs;
  }

  /**
   * Infers the preferred time display unit based on the provided input fields.
   *
   * @param req The score request.
   * @return {@link Unit#MINUTES} if minutes were explicitly provided, otherwise {@link
   *     Unit#SECONDS}.
   */
  @SuppressWarnings("unused")
  @Named("inferTimeDisplayUnit")
  default Unit inferTimeDisplayUnit(ScoreRequest req) {
    // If a user explicitly provided minutes, we assume they prefer the "Minutes" display
    if (req.timeMinutes() != null) {
      return Unit.MINUTES;
    }
    // Default to SECONDS if only seconds were provided (e.g. "90")
    return Unit.SECONDS;
  }

  /**
   * Extracts the whole minutes part from the total seconds.
   *
   * @param s The WOD score entity.
   * @return The number of full minutes, or null if time is not set.
   */
  @SuppressWarnings("unused")
  @Named("calculateMinutes")
  default Integer calculateMinutes(Score s) {
    return s.getTimeSeconds() != null ? s.getTimeSeconds() / 60 : null;
  }

  /**
   * Extracts the remaining seconds part from the total seconds.
   *
   * @param s The WOD score entity.
   * @return The remaining seconds (0-59), or null if time is not set.
   */
  @SuppressWarnings("unused")
  @Named("calculateSeconds")
  default Integer calculateSeconds(Score s) {
    return s.getTimeSeconds() != null ? s.getTimeSeconds() % 60 : null;
  }

  // -------------------------------------------------------------------------
  // Normalization Helpers
  // -------------------------------------------------------------------------

  /**
   * Converts the maximum weight to the system base unit (Kilograms).
   *
   * @param req The score request.
   * @return The weight in KG, or null if not provided.
   */
  @SuppressWarnings("unused")
  @Named("normalizeMaxWeight")
  default Double normalizeMaxWeight(ScoreRequest req) {
    if (req.maxWeight() == null || req.weightUnit() == null) {
      return null;
    }
    return req.weightUnit().toBase(req.maxWeight());
  }

  /**
   * Converts the total load to the system base unit (Kilograms).
   *
   * @param req The score request.
   * @return The total load in KG, or null if not provided.
   */
  @SuppressWarnings("unused")
  @Named("normalizeTotalLoad")
  default Double normalizeTotalLoad(ScoreRequest req) {
    if (req.totalLoad() == null || req.weightUnit() == null) {
      return null;
    }
    return req.weightUnit().toBase(req.totalLoad());
  }

  /**
   * Converts the total distance to the system base unit (Meters).
   *
   * @param req The score request.
   * @return The distance in Meters, or null if not provided.
   */
  @SuppressWarnings("unused")
  @Named("normalizeDistance")
  default Double normalizeDistance(ScoreRequest req) {
    if (req.totalDistance() == null || req.distanceUnit() == null) {
      return null;
    }
    return req.distanceUnit().toBase(req.totalDistance());
  }

  // -------------------------------------------------------------------------
  // Display Helpers
  // -------------------------------------------------------------------------

  /**
   * Converts the member's own value of a computed team score to the display unit.
   *
   * @param s The score.
   * @return The value in the score's weight unit.
   */
  @SuppressWarnings("unused")
  @Named("mapMemberValueToDisplay")
  default Double mapMemberValueToDisplay(Score s) {
    if (s.getMemberValueKg() == null || s.getWeightDisplayUnit() == null) {
      return null;
    }
    return s.getWeightDisplayUnit().fromBase(s.getMemberValueKg());
  }

  /**
   * Times of the rounds (or relay groups) of a score, in order.
   *
   * @param s The score.
   * @return The seconds of each round.
   */
  @SuppressWarnings("unused")
  @Named("roundTimes")
  default java.util.List<Integer> roundTimes(Score s) {
    return s.getRoundTimes().stream()
        .map(apex.stellar.aldebaran.model.entities.ScoreRoundTime::getSeconds)
        .toList();
  }

  /**
   * Converts the maximum weight from the base unit to the user's preferred display unit.
   *
   * @param s The WOD score entity.
   * @return The weight in the user's preferred unit.
   */
  @SuppressWarnings("unused")
  @Named("mapMaxWeightToDisplay")
  default Double mapMaxWeightToDisplay(Score s) {
    if (s.getMaxWeightKg() == null || s.getWeightDisplayUnit() == null) {
      return null;
    }
    return s.getWeightDisplayUnit().fromBase(s.getMaxWeightKg());
  }

  /**
   * Converts the total load from the base unit to the user's preferred display unit.
   *
   * @param s The WOD score entity.
   * @return The total load in the user's preferred unit.
   */
  @SuppressWarnings("unused")
  @Named("mapTotalLoadToDisplay")
  default Double mapTotalLoadToDisplay(Score s) {
    if (s.getTotalLoadKg() == null || s.getWeightDisplayUnit() == null) {
      return null;
    }
    return s.getWeightDisplayUnit().fromBase(s.getTotalLoadKg());
  }

  /**
   * Converts the total distance from the base unit to the user's preferred display unit.
   *
   * @param s The WOD score entity.
   * @return The distance in the user's preferred unit.
   */
  @SuppressWarnings("unused")
  @Named("mapDistanceToDisplay")
  default Double mapDistanceToDisplay(Score s) {
    if (s.getTotalDistanceMeters() == null || s.getDistanceDisplayUnit() == null) {
      return null;
    }
    return s.getDistanceDisplayUnit().fromBase(s.getTotalDistanceMeters());
  }

  @SuppressWarnings("unused")
  @Named("mapSetsToDisplay")
  default List<ScoreSetResponse> mapSetsToDisplay(Score s) {
    if (s.getSets() == null) {
      return List.of();
    }
    Unit unit = s.getWeightDisplayUnit() != null ? s.getWeightDisplayUnit() : Unit.KG;
    return s.getSets().stream()
        .map(
            set ->
                new ScoreSetResponse(
                    set.getReps(),
                    set.getWeightKg() != null ? unit.fromBase(set.getWeightKg()) : null,
                    set.isCompleted(),
                    set.getWodMovement() != null ? set.getWodMovement().getId() : null))
        .toList();
  }

  /**
   * The reps of one round as done (D147), or null when the WOD has no fixed round.
   *
   * @param s The score.
   * @return The reps.
   */
  @SuppressWarnings("unused")
  @Named("roundReps")
  default Integer roundReps(Score s) {
    if (s.getWod() == null || s.getWod().getRepsPerRound() == null) {
      return null;
    }
    if (s.getLines() == null || s.getLines().isEmpty()) {
      return s.getWod().getRepsPerRound();
    }
    return LineVersions.roundReps(
        s.getWod().getRepsPerRound(), s.getWod().getMovements(), s.getLines());
  }

  /**
   * The lines done otherwise than prescribed, the load in the score's weight unit, each with how
   * the line done reads.
   *
   * @param s The score.
   * @return The lines.
   */
  @SuppressWarnings("unused")
  @Named("mapLinesToDisplay")
  default List<ScoreLineResponse> mapLinesToDisplay(Score s) {
    if (s.getLines() == null) {
      return List.of();
    }
    Unit unit = s.getWeightDisplayUnit() != null ? s.getWeightDisplayUnit() : Unit.KG;
    return s.getLines().stream()
        .map(
            line -> {
              WodMovement done = LineVersions.done(line.getWodMovement(), line);
              Movement m = line.getMovement();
              return new ScoreLineResponse(
                  line.getWodMovement().getId(),
                  m == null
                      ? null
                      : new MovementSummaryResponse(
                          m.getId(), m.getName(), m.getNameAbbreviation(), m.getCategory(),
                          m.getImageUrl(), List.of(), List.of()),
                  line.getEquipment(),
                  line.getTechniques(),
                  line.getRepsScheme(),
                  line.getWeightKg() != null ? unit.fromBase(line.getWeightKg()) : null,
                  line.getDistanceMeters(),
                  line.getCalories(),
                  line.getHeightMeters(),
                  line.getDurationSeconds(),
                  CatalogRules.display(done));
            })
        .toList();
  }
}
