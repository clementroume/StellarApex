package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.exception.InvalidWodException;
import apex.stellar.aldebaran.model.entities.LineRules;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.WodBlock;
import apex.stellar.aldebaran.model.entities.WodMovement;
import apex.stellar.aldebaran.model.entities.WodRules;
import apex.stellar.aldebaran.model.entities.WodTeamGroup;
import apex.stellar.aldebaran.model.enums.PerformedBy;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Consistency of the WOD model of lot E (D198): blocks, relay groups, team composition, score
 * mode, carried load and official Scaled flags. Pure: no Spring, no database. Rules that only
 * clear a value that means nothing (a relay without team) normalize silently, like {@code
 * WodService.checkTeam}; contradictions are refused ({@link InvalidWodException}, 400).
 */
final class WodModelRules {

  private WodModelRules() {}

  /**
   * Normalizes and checks a WOD with its lines, blocks and team groups.
   *
   * @param wod The WOD about to be saved.
   * @throws InvalidWodException if the model is inconsistent.
   */
  static void normalizeAndCheck(Wod wod) {
    WodRules rules = wod.getRules();
    normalizeTeam(wod, rules);
    normalizeCarriedLoad(wod, rules);
    if (rules.getFollowsWodId() == null) {
      rules.setFollowsStartOffsetSeconds(null);
      rules.setFollowsSharedCap(false);
    }
    if (rules.getTimeGainSeconds() == null) {
      rules.setTimeGainEveryRounds(null);
    }
    if (rules.isHigherIsBetter() && wod.getScoreType() != ScoreType.TIME) {
      throw new InvalidWodException("error.wod.higher.is.better.time");
    }
    checkBlocks(wod);
    checkGroups(wod);
    for (WodMovement line : wod.getMovements()) {
      LineRules lr = line.getRules();
      if (lr.isScaledRemoved() && lr.isScaledOnly()) {
        throw new InvalidWodException("error.wod.line.scaled.exclusive");
      }
      if (lr.getRepDistance() == null) {
        lr.setRepDistanceUnit(null);
      } else if (lr.getRepDistanceUnit() == null) {
        throw new InvalidWodException("error.wod.line.rep.distance.unit");
      }
      if (lr.getRepsIncrement() == null) {
        lr.setRepsIncrementEveryRounds(null);
      }
    }
  }

  /** Without a team, no composition, group, relay or team score; with one, a coherent count. */
  private static void normalizeTeam(Wod wod, WodRules rules) {
    if (wod.getTeamSize() == null) {
      rules.setTeamMen(null);
      rules.setTeamWomen(null);
      rules.setTeamScoreMode(null);
      rules.setRelayHandover(null);
      wod.getTeamGroups().clear();
      for (WodMovement line : wod.getMovements()) {
        line.getRules().setGroupIndex(null);
        line.getRules().setWorkersAtOnce(null);
        line.getRules().setPerformedBy(null);
        line.getRules().setPartnerHoldLine(null);
      }
      return;
    }
    Integer men = rules.getTeamMen();
    Integer women = rules.getTeamWomen();
    if ((men == null) != (women == null)
        || (men != null && men + women != wod.getTeamSize())) {
      throw new InvalidWodException("error.wod.team.composition");
    }
    for (WodMovement line : wod.getMovements()) {
      LineRules lr = line.getRules();
      if (lr.getWorkersAtOnce() != null && lr.getWorkersAtOnce() > wod.getTeamSize()) {
        throw new InvalidWodException("error.wod.team.workers");
      }
      if (lr.getPerformedBy() != null && men != null) {
        int available = lr.getPerformedBy() == PerformedBy.MEN ? men : women;
        if (available == 0) {
          throw new InvalidWodException("error.wod.team.performed.by");
        }
      }
    }
  }

  /**
   * The carried load's details mean nothing without a load. Each line says whether it carries the
   * load (every line when the load is on all of them), so the balance reads the line alone.
   */
  private static void normalizeCarriedLoad(Wod wod, WodRules rules) {
    boolean load = wod.getCarriedLoad() != null && wod.getCarriedLoad() > 0;
    if (!load) {
      rules.setCarriedLoadType(null);
      rules.setCarriedLoadOptional(false);
      rules.setCarriedLoadAllLines(true);
      wod.getMovements().forEach(line -> line.getRules().setCarriesLoad(false));
    } else if (rules.isCarriedLoadAllLines()) {
      wod.getMovements().forEach(line -> line.getRules().setCarriesLoad(true));
    }
  }

  /**
   * Blocks are numbered 1..n, every line's block exists and the lines of a block are contiguous
   * (block numbers never go down along the order of the lines). Repeating blocks needs blocks.
   */
  private static void checkBlocks(Wod wod) {
    List<WodBlock> blocks = wod.getBlocks();
    Set<Integer> indices = new HashSet<>();
    blocks.forEach(b -> indices.add(b.getBlockIndex()));
    for (int i = 1; i <= blocks.size(); i++) {
      if (!indices.contains(i)) {
        throw new InvalidWodException("error.wod.blocks.numbering");
      }
    }
    if (blocks.isEmpty()) {
      wod.getRules().setBlocksRepeat(false);
    }
    int last = 0;
    List<WodMovement> ordered =
        wod.getMovements().stream()
            .sorted(Comparator.comparing(WodMovement::getOrderIndex, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();
    for (WodMovement line : ordered) {
      Integer block = line.getRules().getBlockIndex();
      if (block == null) {
        continue;
      }
      if (!indices.contains(block)) {
        throw new InvalidWodException("error.wod.blocks.unknown");
      }
      if (block < last) {
        throw new InvalidWodException("error.wod.blocks.contiguous");
      }
      last = block;
    }
  }

  /**
   * Relay groups: numbered 1..n, their sizes add up to the team size, their sexes fit the imposed
   * composition, and every line's group exists.
   */
  private static void checkGroups(Wod wod) {
    List<WodTeamGroup> groups = wod.getTeamGroups();
    if (groups.isEmpty()) {
      wod.getMovements().forEach(line -> line.getRules().setGroupIndex(null));
      return;
    }
    Set<Integer> indices = new HashSet<>();
    int size = 0;
    int men = 0;
    int women = 0;
    for (WodTeamGroup g : groups) {
      indices.add(g.getGroupIndex());
      size += g.getSize();
      int gm = g.getMen() == null ? 0 : g.getMen();
      int gw = g.getWomen() == null ? 0 : g.getWomen();
      if (gm + gw > g.getSize()) {
        throw new InvalidWodException("error.wod.team.groups.composition");
      }
      men += gm;
      women += gw;
    }
    for (int i = 1; i <= groups.size(); i++) {
      if (!indices.contains(i)) {
        throw new InvalidWodException("error.wod.team.groups.numbering");
      }
    }
    if (size != wod.getTeamSize()) {
      throw new InvalidWodException("error.wod.team.groups.size");
    }
    WodRules rules = wod.getRules();
    if (rules.getTeamMen() != null && (men > rules.getTeamMen() || women > rules.getTeamWomen())) {
      throw new InvalidWodException("error.wod.team.groups.composition");
    }
    for (WodMovement line : wod.getMovements()) {
      Integer group = line.getRules().getGroupIndex();
      if (group != null && !indices.contains(group)) {
        throw new InvalidWodException("error.wod.team.groups.unknown");
      }
    }
  }
}
