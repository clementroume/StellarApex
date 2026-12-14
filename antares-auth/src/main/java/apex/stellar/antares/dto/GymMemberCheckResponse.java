package apex.stellar.antares.dto;

import apex.stellar.sol.identity.GymRole;

/**
 * Answer of the internal membership check used by Aldebaran and Rigel.
 *
 * @param member Whether the user holds a usable membership in the gym.
 * @param role The member's role when {@code member} is true, null otherwise (Rigel checks that a
 *     class's coach is staff).
 */
public record GymMemberCheckResponse(boolean member, GymRole role) {}
