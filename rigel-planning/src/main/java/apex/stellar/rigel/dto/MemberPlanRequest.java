package apex.stellar.rigel.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * A plan given to a member, or its new days (D294). The plan is ignored on an update.
 *
 * @param planId The plan (required when giving one).
 * @param validFrom First day.
 * @param validUntil Last day included, null for no end (required for a pack).
 */
public record MemberPlanRequest(
    Long planId,
    @NotNull(message = "{validation.memberPlan.validFrom.required}") LocalDate validFrom,
    LocalDate validUntil) {}
