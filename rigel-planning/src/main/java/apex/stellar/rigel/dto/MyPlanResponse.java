package apex.stellar.rigel.dto;

import java.time.LocalDate;

/**
 * The caller's plan in a box and what they used of it (D294).
 *
 * @param gymId Box.
 * @param plansRequired Whether the box requires a plan to book.
 * @param current The plan holding today, or null.
 * @param used Classes booked in today's period (week, month or pack), null without limit.
 * @param periodFrom First day of that period, null without limit.
 * @param periodTo Last day of that period, null without limit.
 * @param next The next plan given, or null.
 */
public record MyPlanResponse(
    Long gymId,
    boolean plansRequired,
    MemberPlanResponse current,
    Long used,
    LocalDate periodFrom,
    LocalDate periodTo,
    MemberPlanResponse next) {}
