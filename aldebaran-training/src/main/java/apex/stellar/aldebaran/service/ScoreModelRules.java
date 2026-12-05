package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.exception.InvalidScoreException;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodMovementPositionValue;
import apex.stellar.aldebaran.model.enums.PositionField;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Scores of the WOD model of lot E (D198), pure: total reps of a WOD with tiers (block reached +
 * reps in it), sum of round or group times. No Spring, no database.
 */
final class ScoreModelRules {

  private static final Pattern REP_SCHEME = Pattern.compile("\\d+(-\\d+)*");

  private ScoreModelRules() {}

  /**
   * Total reps of a WOD with tiers (16.2, 17.2): the reps of every block done before the block
   * reached, then the reps done in it. Blocks repeated until the time cap count again (17.2); the
   * k-th time a block is done, a line takes its value of position k when it has one.
   *
   * @param wod The WOD, with its blocks and lines.
   * @param blockReached Block reached, counted from 1 (past the last block when they repeat).
   * @param repsInBlock Reps done in the block reached.
   * @param women Whether the women's reps apply.
   * @return The total reps.
   * @throws InvalidScoreException if the WOD has no such block or a block's reps are not numbers.
   */
  static int tiersTotal(Wod wod, int blockReached, int repsInBlock, boolean women) {
    List<WodBlock> blocks =
        wod.getBlocks().stream().sorted(Comparator.comparing(WodBlock::getBlockIndex)).toList();
    if (blocks.isEmpty() || (blockReached > blocks.size() && !wod.getRules().isBlocksRepeat())) {
      throw new InvalidScoreException("error.score.block.unknown");
    }
    int total = 0;
    for (int done = 1; done < blockReached; done++) {
      WodBlock block = blocks.get((done - 1) % blocks.size());
      int occurrence = (done - 1) / blocks.size() + 1;
      total += blockReps(wod, block, occurrence, women);
    }
    return total + repsInBlock;
  }

  /** Reps of one block done once: its rounds times the reps of its lines. */
  private static int blockReps(Wod wod, WodBlock block, int occurrence, boolean women) {
    int round = 0;
    for (WodMovement line : wod.getMovements()) {
      if (block.getBlockIndex().equals(line.getRules().getBlockIndex())) {
        round += lineReps(line, occurrence, women);
      }
    }
    return round * (block.getRounds() == null ? 1 : block.getRounds());
  }

  private static int lineReps(WodMovement line, int occurrence, boolean women) {
    for (WodMovementPositionValue v : line.getPositionValues()) {
      if (v.getField() == PositionField.REPS && v.getPosition() == occurrence) {
        return v.getValue().intValue();
      }
    }
    String female = line.getRules().getRepsSchemeFemale();
    String scheme = women && female != null ? female : line.getRepsScheme();
    if (scheme == null || !REP_SCHEME.matcher(scheme.strip()).matches()) {
      throw new InvalidScoreException("error.score.block.reps.unknown");
    }
    int sum = 0;
    for (String part : scheme.strip().split("-")) {
      sum += Integer.parseInt(part);
    }
    return sum;
  }

  /**
   * Whether the WOD's blocks are independent AMRAP windows (The Chief, Nukes): an AMRAP whose blocks
   * do not repeat, every round of a block being its own window. Their reps add up; the blocks of any
   * other WOD are tiers (a block reached).
   *
   * @param wod The WOD.
   * @return The number of windows, or 0 when the WOD has none.
   */
  static int windows(Wod wod) {
    if (wod.getWodType() != Wod.WodType.AMRAP
        || wod.getBlocks().isEmpty()
        || wod.getRules().isBlocksRepeat()) {
      return 0;
    }
    return wod.getBlocks().stream()
        .mapToInt(b -> b.getRounds() == null ? 1 : Math.max(b.getRounds(), 1))
        .sum();
  }

  /**
   * Whether a score of the WOD may stop before the end: a time cap (the WOD's, the women's or a
   * block's) or a line's cut-off (the WOD then stops there, lot E).
   *
   * @param wod The WOD.
   * @return True when the WOD can be capped.
   */
  static boolean canBeCapped(Wod wod) {
    return wod.getTimeCapSeconds() != null
        || wod.getRules().getTimeCapSecondsFemale() != null
        || wod.getBlocks().stream().anyMatch(b -> b.getTimeCapSeconds() != null)
        || wod.getMovements().stream()
            .anyMatch(
                l ->
                    l.getRules().getCutoffSeconds() != null
                        || l.getRules().getCutoffSecondsFemale() != null);
  }

  /**
   * Sum of round (or relay group) times.
   *
   * @param seconds The times.
   * @return Their sum.
   */
  static int sum(List<Integer> seconds) {
    return seconds.stream().mapToInt(Integer::intValue).sum();
  }
}
