package apex.stellar.rigel.mapper;

import apex.stellar.rigel.model.entities.MemberPlan;
import apex.stellar.rigel.model.entities.Plan;
import apex.stellar.rigel.dto.MemberPlanResponse;
import apex.stellar.rigel.dto.PlanResponse;
import apex.stellar.rigel.dto.MissedClassResponse;
import apex.stellar.rigel.model.enums.MissedKind;

import apex.stellar.rigel.dto.BookingResponse;
import apex.stellar.rigel.dto.RecurringSlotResponse;
import apex.stellar.rigel.dto.TrackResponse;
import apex.stellar.rigel.model.entities.Booking;
import apex.stellar.rigel.model.entities.RecurringSlot;
import apex.stellar.rigel.model.entities.Slot;
import apex.stellar.rigel.model.entities.Track;
import java.time.Instant;

/** Entities to responses (capabilities computed by the services). */
public final class PlanningMapper {

  private PlanningMapper() {}

  /**
   * @param track The track.
   * @param canModify Whether the caller manages the schedule.
   * @return Its response.
   */
  public static TrackResponse toResponse(Track track, boolean canModify) {
    return new TrackResponse(
        track.getId(),
        track.getGymId(),
        track.getName(),
        track.getSessionType(),
        track.getDiscipline(),
        track.getColor(),
        track.getSortOrder(),
        new TrackResponse.Capabilities(canModify));
  }

  /**
   * @param row The recurring-week row.
   * @param canModify Whether the caller manages the schedule.
   * @return Its response.
   */
  public static RecurringSlotResponse toResponse(RecurringSlot row, boolean canModify) {
    return new RecurringSlotResponse(
        row.getId(),
        row.getGymId(),
        row.getTrack().getId(),
        row.getDayOfWeek(),
        row.getStartTime(),
        row.getDurationMinutes(),
        row.getCapacity(),
        row.getCoachId(),
        row.getValidFrom(),
        row.getValidUntil(),
        new TrackResponse.Capabilities(canModify));
  }

  /**
   * @param booking The booking.
   * @param slot Its class.
   * @param now The current instant.
   * @return Its response.
   */
  public static BookingResponse toResponse(Booking booking, Slot slot, Instant now) {
    return toResponse(booking, slot, now, null);
  }

  /**
   * @param booking The booking.
   * @param slot Its class.
   * @param now The current instant.
   * @param waitlistPosition Its rank in the waitlist, or null.
   * @return Its response.
   */
  public static BookingResponse toResponse(
      Booking booking, Slot slot, Instant now, Integer waitlistPosition) {
    return new BookingResponse(
        booking.getUserId(),
        booking.getStatus(),
        booking.getCancelReason(),
        booking.getSource(),
        booking.getAttendance(),
        booking.isBooked() && booking.getAttendance() == null && slot.hasStarted(now),
        booking.isWaitlisted() ? waitlistPosition : null,
        booking.isLateCancel(),
        booking.isExcused(),
        booking.isLeftWaitlist());
  }

  /**
   * @param booking A missed class (absent or cancelled late), with its class and track.
   * @return Its response.
   */
  public static MissedClassResponse toMissed(Booking booking) {
    Slot slot = booking.getSlot();
    return new MissedClassResponse(
        slot.getId(),
        slot.getLocalDate(),
        slot.getStartTime(),
        slot.getTrack().getName(),
        booking.isLateCancel() && !booking.isBooked() ? MissedKind.LATE_CANCEL : MissedKind.ABSENT,
        booking.isExcused());
  }

  /**
   * @param plan A plan.
   * @param manage Whether the caller manages the plans.
   * @return Its response.
   */
  public static PlanResponse toResponse(Plan plan, boolean manage) {
    return new PlanResponse(
        plan.getId(),
        plan.getGymId(),
        plan.getName(),
        plan.getKind(),
        plan.getMaxBookings(),
        plan.getTrackIds().stream().sorted().toList(),
        plan.getSortOrder(),
        plan.getArchivedAt() != null,
        new PlanResponse.Capabilities(manage));
  }

  /**
   * @param given A plan given (with its plan).
   * @param give Whether the caller gives plans.
   * @return Its response.
   */
  public static MemberPlanResponse toResponse(MemberPlan given, boolean give) {
    return new MemberPlanResponse(
        given.getId(),
        given.getGymId(),
        given.getUserId(),
        toResponse(given.getPlan(), false),
        given.getValidFrom(),
        given.getValidUntil(),
        new MemberPlanResponse.Capabilities(give));
  }
}
