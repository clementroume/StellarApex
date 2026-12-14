package apex.stellar.rigel.dto;

import java.util.List;

/**
 * A class with who is booked: the list is for staff only (D282), null for the others.
 *
 * @param slot The class.
 * @param bookings Its bookings (booked and cancelled), or null.
 */
public record SlotDetailResponse(SlotResponse slot, List<BookingResponse> bookings) {}
