package apex.stellar.aldebaran.dto;

/**
 * Rights of the current user on a WOD, computed by the backend so that clients do not duplicate
 * authorization rules.
 *
 * @param canModify Whether the user may update or delete the WOD.
 * @param locked Whether the WOD is locked because scores have been logged against it (updates and
 *     deletions are then rejected even when {@code canModify} is true).
 * @param canJudge Whether the user judges this competition WOD: logs scores for the gym's members
 *     and verifies scores (SCORE_VERIFY in its gym, or admin). Always false outside competitions.
 * @param followedScored For a WOD that follows another (18.2a after 18.2): whether the user has a
 *     score on the WOD followed, required before their own score here; null when it follows none.
 * @param followingWodId A WOD the user can read that follows this one (18.2a for 18.2), offered
 *     right after the score is saved; null when none.
 * @param canPublish Whether the user may make the WOD public or private again (platform admin).
 * @param inProgram For whoever may edit it: the WOD belongs to a virtual program, which takes no
 *     team (the editor hides it, also for an admin who is not a member). False otherwise.
 */
public record WodCapabilities(
    boolean canModify,
    boolean locked,
    boolean canJudge,
    Boolean followedScored,
    Long followingWodId,
    boolean canPublish,
    boolean inProgram) {}
