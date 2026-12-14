package apex.stellar.rigel.dto;

import java.util.List;

/**
 * A member's planning sheet in a box (staff, D298): their classes of the last weeks and the coming
 * ones, and their missed classes (excused from the class page). Plans: {@code GET
 * /gyms/{gymId}/members/{userId}/plans}.
 *
 * @param userId The member.
 * @param classes Their classes, latest first.
 * @param missed Their missed classes and whether they are blocked.
 */
public record MemberPlanningResponse(
    Long userId, List<MemberClassResponse> classes, MissedClassesResponse missed) {}
