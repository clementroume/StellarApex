package apex.stellar.aldebaran.mapper;

import apex.stellar.aldebaran.dto.LineRulesDto;
import apex.stellar.aldebaran.dto.MovementSummaryResponse;
import apex.stellar.aldebaran.dto.PositionValueDto;
import apex.stellar.aldebaran.dto.WodBlockDto;
import apex.stellar.aldebaran.dto.WodMovementRequest;
import apex.stellar.aldebaran.dto.WodMovementResponse;
import apex.stellar.aldebaran.dto.WodRequest;
import apex.stellar.aldebaran.dto.WodResponse;
import apex.stellar.aldebaran.dto.WodRulesDto;
import apex.stellar.aldebaran.dto.WodScaledLineRequest;
import apex.stellar.aldebaran.dto.WodScaledLineResponse;
import apex.stellar.aldebaran.dto.WodSummaryResponse;
import apex.stellar.aldebaran.dto.WodTeamGroupDto;
import apex.stellar.aldebaran.model.entities.LineRules;
import apex.stellar.aldebaran.model.entities.Movement;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodMovementPositionValue;
import apex.stellar.aldebaran.model.entities.WodRules;
import apex.stellar.aldebaran.model.entities.WodScaledLine;
import apex.stellar.aldebaran.model.entities.WodTeamGroup;
import apex.stellar.aldebaran.repository.projection.WodSummary;
import apex.stellar.aldebaran.service.CatalogRules;
import apex.stellar.aldebaran.service.LineVersions;
import apex.stellar.aldebaran.service.UnitEquivalence;
import java.util.Comparator;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

/**
 * Mapper for {@link Wod} definitions and their prescribed movements.
 *
 * <p><b>Strategy:</b>
 *
 * <ul>
 *   <li><b>Movement Aggregation:</b> Similar to {@link MovementMapper}, the list of movements in a
 *       WOD request is handled by the Service layer to resolve movement IDs and manage the {@link
 *       WodMovement} join entities.
 *   <li><b>Modality Calculation:</b> The Service computes the 'modalities' set based on the
 *       movements added, so it is ignored during mapping.
 * </ul>
 *
 * <p>Uses {@link MovementMapper} to embed movement details in the WOD response.
 */
@Mapper(
    componentModel = "spring",
    unmappedTargetPolicy = ReportingPolicy.IGNORE,
    uses = {MovementMapper.class},
    nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface WodMapper {

  // -------------------------------------------------------------------------
  // WOD Mappings
  // -------------------------------------------------------------------------

  /**
   * Converts a Wod entity to a full Response DTO.
   *
   * @param wod The source entity.
   * @return The complete WOD definition.
   */
  @Mapping(target = "isPublic", source = "public")
  @Mapping(target = "capabilities", ignore = true) // User-dependent, computed per request
  WodResponse toResponse(Wod wod);

  /**
   * Converts a lightweight WOD projection into a corresponding response DTO.
   *
   * @param projection The WodSummary projection containing the source data.
   * @return A WodSummaryResponse DTO with mapped fields for lightweight WOD representation.
   */
  @Mapping(target = "isPublic", source = "public")
  @Mapping(target = "movementNames", ignore = true) // Filled by the service
  WodSummaryResponse toSummary(WodSummary projection);

  /**
   * Maps a creation request to a Wod entity.
   *
   * <p><b>Note:</b> The {@code movements} list is ignored here. The Service layer is responsible
   * for converting the list of {@code WodMovementRequest}, resolving the corresponding {@code
   * Movement} entities, and establishing the parent-child relationship.
   *
   * @param request The creation request.
   * @return The Wod entity.
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "movements", ignore = true) // Handled by Service
  @Mapping(target = "modalities", ignore = true) // Computed by Service based on movements
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "blocks", ignore = true) // Built by the Service (parent link)
  @Mapping(target = "teamGroups", ignore = true) // Built by the Service (parent link)
  Wod toEntity(WodRequest request);

  /**
   * Updates an existing Wod entity.
   *
   * @param request The update payload.
   * @param entity The target Wod entity.
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "movements", ignore = true) // Handled by Service
  @Mapping(target = "modalities", ignore = true) // Re-computed by Service
  @Mapping(target = "public", source = "isPublic") // Admin only (WodService)
  @Mapping(target = "gymId", ignore = true)
  @Mapping(target = "authorId", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  @Mapping(target = "rules", ignore = true) // Replaced as a whole by the Service (toRules)
  @Mapping(target = "blocks", ignore = true) // Built by the Service (parent link)
  @Mapping(target = "teamGroups", ignore = true) // Built by the Service (parent link)
  @Mapping(
      target = "category",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "descriptionEn",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "descriptionFr",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "notesEn",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "notesFr",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "repsPerRound",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "timeCapSeconds",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "emomInterval",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "emomRounds",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "repScheme",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "tiebreakEn",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "tiebreakFr",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "rounds",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "restSeconds",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "workSeconds",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "ladderStart",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "ladderStep",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "carriedLoad",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "carriedLoadFemale",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "carriedLoadUnit",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "structure",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "teamSize",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "teamMode",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  @Mapping(
      target = "repMax",
      nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.SET_TO_NULL)
  void updateEntity(WodRequest request, @MappingTarget Wod entity);

  // -------------------------------------------------------------------------
  // Nested: WodMovement Mappings
  // -------------------------------------------------------------------------

  /**
   * Converts a {@link WodMovement} to its DTO representation.
   *
   * @param wodMovement The source entity.
   * @return The DTO including the prescribed details and the movement definition.
   */
  @SuppressWarnings("unused")
  @Mapping(target = "movement", source = "movement") // Delegates to MovementMapper
  @Mapping(
      target = "display",
      expression = "java(apex.stellar.aldebaran.service.CatalogRules.display(wodMovement))")
  @Mapping(target = "scaled", expression = "java(toScaledResponse(wodMovement))")
  @Mapping(target = "positionValues", expression = "java(toPositionValues(wodMovement))")
  @Mapping(
      target = "equivalents",
      expression = "java(apex.stellar.aldebaran.service.UnitEquivalence.of(wodMovement))")
  WodMovementResponse toWodMovementResponse(WodMovement wodMovement);

  /**
   * The line in the WOD's official Scaled version, every value filled in (D141).
   *
   * @param rx The RX line.
   * @return The Scaled line, or null when the version keeps it RX.
   */
  default WodScaledLineResponse toScaledResponse(WodMovement rx) {
    if (rx.getScaled() == null) {
      return null;
    }
    WodMovement s = LineVersions.scaled(rx);
    return new WodScaledLineResponse(
        movementSummary(s.getMovement()),
        s.getEquipment(),
        s.getTechniques(),
        s.getRepsScheme(),
        s.getWeight(),
        s.getWeightFemale(),
        s.getWeightUnit(),
        s.getDistance(),
        s.getDistanceUnit(),
        s.getCalories(),
        s.getCaloriesFemale(),
        s.getHeight(),
        s.getHeightFemale(),
        s.getHeightUnit(),
        s.getDurationSeconds(),
        CatalogRules.display(s),
        UnitEquivalence.of(s));
  }

  /**
   * A short summary of a movement entity (no composition).
   *
   * @param m The movement.
   * @return The summary, or null.
   */
  default MovementSummaryResponse movementSummary(Movement m) {
    if (m == null) {
      return null;
    }
    return new MovementSummaryResponse(
        m.getId(), m.getName(), m.getNameAbbreviation(), m.getCategory(), m.getImageUrl(),
        List.of(), List.of());
  }

  /**
   * Maps the request of a line in the official Scaled version (movement resolved by the service).
   *
   * @param request The request.
   * @return The entity, without its RX line nor its movement.
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "wodMovement", ignore = true)
  @Mapping(target = "movement", ignore = true)
  WodScaledLine toWodScaledLineEntity(WodScaledLineRequest request);

  /**
   * Maps a movement prescription request to a WodMovement entity.
   *
   * <p>The {@code movement} relationship is ignored because the DTO only provides an ID. The
   * Service must look up the {@code Movement} entity and set it manually.
   *
   * @param request The prescription request.
   * @return The WodMovement entity (prescribed values only).
   */
  @Mapping(target = "id", ignore = true)
  @Mapping(target = "wod", ignore = true) // Set by parent context
  @Mapping(target = "movement", ignore = true) // Resolved by Service via movementId
  @Mapping(target = "scaledLines", ignore = true)
  @Mapping(target = "positionValues", ignore = true) // Built by the Service (parent link)
  WodMovement toWodMovementEntity(WodMovementRequest request);

  /**
   * The rules of a WOD (lot E), a new object: the update replaces them as a whole.
   *
   * @param dto The rules of the request (never null, {@code WodRulesDto.NONE} by default).
   * @return The embedded rules.
   */
  WodRules toRules(WodRulesDto dto);

  /**
   * The rules of a WOD line (lot E), a new object.
   *
   * @param dto The rules of the request (never null, {@code LineRulesDto.NONE} by default).
   * @return The embedded rules.
   */
  LineRules toLineRules(LineRulesDto dto);

  /**
   * A block of the response.
   *
   * @param block The entity.
   * @return The DTO.
   */
  WodBlockDto toBlockDto(WodBlock block);

  /**
   * A relay group of the response.
   *
   * @param group The entity.
   * @return The DTO.
   */
  WodTeamGroupDto toTeamGroupDto(WodTeamGroup group);

  /**
   * The values of a line by place in the relay, by place then field.
   *
   * @param line The line.
   * @return The values, empty when they do not change.
   */
  default List<PositionValueDto> toPositionValues(WodMovement line) {
    if (line.getPositionValues() == null) {
      return List.of();
    }
    return line.getPositionValues().stream()
        .sorted(
            Comparator.comparing(WodMovementPositionValue::getPosition)
                .thenComparing(WodMovementPositionValue::getField))
        .map(v -> new PositionValueDto(v.getPosition(), v.getField(), v.getValue()))
        .toList();
  }
}
