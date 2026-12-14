package apex.stellar.rigel.dto;

/**
 * Books a class.
 *
 * @param userId Member booked by staff, or null to book for oneself.
 */
public record BookingRequest(Long userId) {}
