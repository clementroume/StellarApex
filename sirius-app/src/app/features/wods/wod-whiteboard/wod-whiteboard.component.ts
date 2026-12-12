import {ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {NgTemplateOutlet} from '@angular/common';
import {RouterLink} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmButton} from '@spartan-ng/helm/button';
import {TeamSplit, WodMovementResponse, WodResponse, WodSegment} from '../../../api/aldebaran/models/wod.model';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {MeasurePair, UnitService} from '../../../core/services/unit.service';
import {AuthService} from '../../../api/antares/services/auth.service';
import {formatDuration, formatTimeCapShort, localizedText} from '../wod.utils';
import {boardName} from '../movement-board-name';
import {ladderValues} from '../wod-editor/wod-editor.utils';
import {MovementRecords} from '../../../api/aldebaran/models/record.model';
import {RecordService} from '../../../api/aldebaran/services/record.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';
import {percentBase, percentLoadKg} from '../../records/record.utils';

// Rep schemes that only restate the format ("AMRAP 20 min", "For time", "Tabata x 4")
const FORMAT_SCHEME = /^(amrap|emom|tabata|for time)\b/i;
// Rep schemes that describe the structure rather than list the movement quantities
const STRUCTURE_SCHEME = /round|tier|window|rm\b| x /i;

/** A framed part of the board: buy-in, a block, a relay group, the linked WOD before this one, the rounds. */
export interface BoardFrame {
  key: string;
  segment: WodSegment;
  // Big header on the left (21-15-9, 3-6-9-12...), the lines then shifted to the right
  scheme: string;
  // Small header on the left (Block 1, Buy-in, the linked WOD's title), with its link
  label: string;
  link: (string | number)[] | null;
  // Rounds, time window or relay place on the right, with the H/F pastilles of a relay group
  right: string;
  sexes: ('MEN' | 'WOMEN')[];
  // The WOD the lines belong to (the linked WOD for its frame) and the reps the header already says
  wod: WodResponse;
  omitScheme: string | null;
  movements: WodMovementResponse[];
  // Texts written under the frame: rest, "Then", time gained, repeat
  after: string[];
}

/** A pastille after a line (CrossFit English): yellow for a rule, blue for the team split. */
export interface LinePill {
  text: string;
  split: boolean;
}

/**
 * The prescription of a WOD as written on the box whiteboard (lot E, mockup v4; lot U charter "Lagon"): format and
 * orange time pastille, neutral badges (team, partition, carried load), then sunken zones of lines (buy-in, blocks, relay groups, the linked
 * WOD before this one, cash-out), each line with its quantity, name in CrossFit English, men/women values and
 * pastilles (Unbroken, Cut-off, +2 / round...). RX / Scaled switch for a WOD with an official Scaled version.
 * Used by the WOD detail (`hero`: the featured card, white on the hero gradient) and by each block of a session.
 */
@Component({
  selector: 'app-wod-whiteboard',
  standalone: true,
  imports: [NgTemplateOutlet, RouterLink, TranslatePipe, HlmButton],
  templateUrl: './wod-whiteboard.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .hero { color: #fff; }
    .hero .text-muted-foreground { color: rgb(255 255 255 / 0.78); }
    .hero .bg-sunken, .hero .bg-track, .hero .choice-track { background: rgb(255 255 255 / 0.12); }
    .hero .zone-line { border-color: rgb(255 255 255 / 0.16); }
    .hero .board-link { color: inherit; text-decoration: underline; text-underline-offset: 3px; }
    .hero .border-dashed { border-color: rgb(255 255 255 / 0.6); }
  `
})
export class WodWhiteboardComponent {
  // --- INJECTIONS ---
  private readonly translate = inject(TranslateService);
  private readonly unitService = inject(UnitService);
  private readonly authService = inject(AuthService);
  private readonly recordService = inject(RecordService);
  private readonly wodService = inject(WodService);
  readonly wod = input.required<WodResponse>();
  /** A title written before the format on the same line ("Fran · For Time"), e.g. in a session block. */
  readonly heading = input<string | null>(null);
  /** The featured WOD of the screen: drawn as the hero card (one per screen). */
  readonly hero = input(false);

  // --- STATE (SIGNALS & VARIABLES) ---
  /** The user's records, loaded only for a WOD prescribing loads as a percentage (D58). */
  readonly myRecords = signal<MovementRecords[] | null>(null);
  /** Version shown when the WOD has an official Scaled version (D154). */
  readonly version = signal<'RX' | 'SCALED'>('RX');
  /** The WOD this one follows (18.2 before 18.2a), written first; failed = not readable. */
  readonly followed = signal<WodResponse | null>(null);
  readonly followedFailed = signal(false);

  // --- COMPUTED STATE ---
  readonly activeLang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  /** Whether the WOD has an official Scaled version (lines or format): a choice RX / Scaled on the board. */
  readonly hasScaled = computed(() => {
    const w = this.wod();
    const r = w.rules;
    return (w.movements ?? []).some(wm => !!wm.scaled || !!wm.rules?.scaledOnly || !!wm.rules?.scaledRemoved)
      || !!r && [r.scaledRepScheme, r.scaledRounds, r.scaledTimeCapSeconds, r.scaledRepsPerRound, r.scaledStructure]
        .some(v => v != null && v !== '');
  });
  /** The WOD in the version shown: Scaled format and lines (a removed line hidden, a Scaled-only line added). */
  readonly board = computed<WodResponse>(() => scaledWod(this.wod(), this.version() === 'SCALED' && this.hasScaled()));
  /** The lines in order, in the version shown. */
  readonly sortedMovements = computed<WodMovementResponse[]>(() => sortLines(this.board().movements));
  /** The team split shared by every line, written once as a badge instead of a pastille per line. */
  readonly commonSplit = computed<TeamSplit | null>(() => {
    const w = this.board();
    const lines = this.sortedMovements().filter(wm => (wm.segment ?? 'MAIN') === 'MAIN');
    if (!w.teamSize || lines.length < 2) return null;
    const splits = new Set(lines.map(wm => this.partnerCarry(wm, w) ? 'PARTNER' : wm.teamSplit ?? 'TOTAL'));
    const [only] = [...splits];
    return splits.size === 1 && only !== 'TOTAL' && only !== 'PARTNER' ? only as TeamSplit : null;
  });
  /** Yellow badges under the format: team, relay, common split, partition, carried load. */
  readonly badges = computed<{id: string; text: string}[]>(() => {
    const w = this.board();
    const r = w.rules ?? {};
    const badges: {id: string; text: string}[] = [];
    if (w.teamSize) {
      const size = this.translate.instant('WOD.TEAM.OF', {count: w.teamSize});
      const composition = r.teamMen != null || r.teamWomen != null
        ? ` · ${this.translate.instant('WOD.BOARD.COMPOSITION', {men: r.teamMen ?? 0, women: r.teamWomen ?? 0})}` : '';
      badges.push({id: 'team-badge', text: size + composition});
      if (w.teamMode) badges.push({id: 'team-mode-badge', text: this.translate.instant('WOD.TEAM.MODES.' + w.teamMode)});
      if (r.relayHandover && r.relayHandover !== 'WHOLE_WOD') {
        badges.push({id: 'handover-badge', text: this.translate.instant('WOD.BOARD.HANDOVER.' + r.relayHandover)});
      }
      const split = this.commonSplit();
      if (split) badges.push({id: 'split-badge', text: this.translate.instant('WOD.BOARD.PILLS.' + this.splitKey(split, false))});
    }
    if (r.partitioned) badges.push({id: 'partition-badge', text: this.translate.instant('WOD.BOARD.PARTITIONED')});
    if (r.rotating && w.wodType === 'EMOM') badges.push({id: 'rotation-badge', text: this.translate.instant('WOD.BOARD.ROTATION')});
    const load = this.carriedLoad(w);
    if (load) {
      const type = this.translate.instant('WOD.BOARD.CARRIED.' + (r.carriedLoadType ?? 'VEST'));
      const optional = r.carriedLoadOptional ? ` · ${this.translate.instant('WOD.BOARD.CARRIED.OPTIONAL')}` : '';
      badges.push({id: 'carried-load-badge', text: `${type} ${load.values.join('/')} ${load.unit}${optional}`});
    }
    return badges;
  });
  /** The framed parts in order: the linked WOD, the buy-in, the rounds (blocks or relay groups), the cash-out. */
  /**
   * The heading, unless the board already says every word of it: a generated title ("Thruster 5RM", "Back Squat
   * 5x5") only repeats the format and the lines, a real name ("Fran") stays.
   */
  /**
   * How the WOD is ranked when it is not the usual way (lot E 10.3): the sum of round or group times, the longest
   * time winning, attempts per lift, a team score computed from the members. Empty for an ordinary WOD.
   */
  readonly scoreRules = computed<string[]>(() => {
    const wod = this.wod();
    // Read again when the language changes
    this.activeLang();
    const rules = wod.rules;
    const texts: string[] = [];
    if (rules?.scoreMode === 'SUM_OF_ROUND_TIMES') texts.push(this.translate.instant('WOD.BOARD.SCORE_RULES.SUM_OF_ROUND_TIMES'));
    if (wod.teamSize && rules?.teamScoreMode) texts.push(this.translate.instant('WOD.BOARD.SCORE_RULES.' + rules.teamScoreMode));
    if (rules?.higherIsBetter) texts.push(this.translate.instant('WOD.BOARD.SCORE_RULES.LONGER_WINS'));
    if (rules?.attemptsPerLift) texts.push(this.translate.instant('WOD.BOARD.SCORE_RULES.ATTEMPTS', {n: rules.attemptsPerLift}));
    return texts;
  });

  readonly shownHeading = computed(() => {
    const heading = this.heading()?.trim();
    if (!heading) return null;
    const w = this.board();
    const squash = (text: string) => text.toLowerCase().replace(/[\s·×]+/g, '');
    const board = squash([this.formatLine(w), ...this.frames().flatMap(f => [f.scheme, f.right,
      ...f.movements.map(wm => `${this.quantity(wm, f.wod, f.omitScheme)} ${wm.sets ? `${wm.sets}x${wm.repsScheme ?? ''}` : ''}
        ${this.movementName(wm, f.wod)} ${wm.movement.name}`)])].join(' '));
    const words = heading.split(/[\s·/,\-]+/).map(squash).filter(Boolean);
    return words.every(word => board.includes(word)) ? null : heading;
  });

  readonly frames = computed<BoardFrame[]>(() => {
    const w = this.board();
    const lines = this.sortedMovements();
    const frames: BoardFrame[] = [];
    const followed = this.followed();
    if (followed && w.rules?.followsWodId === followed.id) frames.push(this.followedFrame(followed, w));
    const segment = (s: WodSegment) => lines.filter(wm => (wm.segment ?? 'MAIN') === s);
    const buyIn = segment('BUY_IN');
    if (buyIn.length) frames.push(this.segmentFrame('BUY_IN', buyIn, w));
    frames.push(...this.mainFrames(segment('MAIN'), w));
    const cashOut = segment('BUY_OUT');
    if (cashOut.length) frames.push(this.segmentFrame('BUY_OUT', cashOut, w));
    return frames;
  });

  /** The line's variant, so the movement page opens on it (Back Squat, not the bare Air Squat). */
  variantQuery(wm: WodMovementResponse): Record<string, string> | null {
    const techniques = [...(wm.techniques ?? []),
      ...(wm.componentTechniques ?? []).map(c => `${c.componentOrder}:${c.technique}`)];
    const equipment = wm.equipment ?? [];
    if (!techniques.length && !equipment.length) return null;
    return {techniques: techniques.join(','), equipment: equipment.join(',')};
  }

  /** Whether a line prescribes its load as a percentage of an RM. */
  readonly hasPercentLoads = computed(() => (this.wod().movements ?? []).some(wm => !!wm.percentOfRm));

  // --- LIFECYCLE ---
  constructor() {
    effect(() => {
      if (!this.hasPercentLoads()) return;
      // A score just logged may have set a new record: reload them
      this.recordService.version();
      untracked(() => this.recordService.getMyRecords(new HttpContext().set(BYPASS_LOADER, true)).subscribe({
        next: records => this.myRecords.set(records),
        error: () => this.myRecords.set([])
      }));
    });
    effect(() => {
      const id = this.wod().rules?.followsWodId;
      untracked(() => {
        this.followed.set(null);
        this.followedFailed.set(false);
        if (!id) return;
        this.wodService.getWod(id).subscribe({
          next: wod => this.followed.set(wod),
          error: () => this.followedFailed.set(true)
        });
      });
    });
  }

  // --- HELPERS ---
  /** "@ 80% 1RM", or nothing for a line without percentage. */
  percentLabel(wm: WodMovementResponse): string {
    if (!wm.percentOfRm) return '';
    return this.translate.instant('RECORDS.PERCENT.OF', {percent: wm.percentOfRm, reps: wm.rmReps ?? 1});
  }

  /**
   * The athlete's load for a percentage line: "96 kg", from the record of the base version (estimated
   * 1RM marked), or null without a base (no fallback to another variant) or while the records load.
   */
  percentLoad(wm: WodMovementResponse): {text: string; estimated: boolean; source: string} | null {
    if (!wm.percentOfRm) return null;
    const base = percentBase(this.myRecords(), wm.movement.id, wm.rmReps, wm.display?.percentBaseKey ?? '');
    if (!base) return null;
    const params = {
      percent: wm.percentOfRm, reps: wm.rmReps ?? 1, movement: wm.movement.name,
      load: this.unitService.formatPercentLoad(base.kg),
      date: base.date ? new Date(`${base.date}T00:00:00`).toLocaleDateString(this.activeLang(), {day: 'numeric', month: 'short'}) : ''
    };
    const key = base.estimated ? 'RECORDS.PERCENT.SOURCE_ESTIMATED'
      : wm.display?.variant ? 'RECORDS.PERCENT.SOURCE_BASE' : 'RECORDS.PERCENT.SOURCE';
    return {
      text: this.unitService.formatPercentLoad(percentLoadKg(base, wm.percentOfRm)),
      estimated: base.estimated,
      source: this.translate.instant(key, params)
    };
  }

  /** On the Scaled version, the RX line a changed line replaces: "RX: 21-15-9 Pull-ups". */
  rxReminder(wm: WodMovementResponse): string {
    if (this.version() !== 'SCALED') return '';
    const rx = (this.wod().movements ?? []).find(m => m.id === wm.id);
    if (!rx?.scaled) return '';
    const division = this.authService.currentUser()?.division;
    const load = this.unitService.lineLoadPair(rx, division);
    const line = [this.quantity(rx, this.wod()), this.movementName(rx, this.wod()),
      load ? `${load.values.join('/')} ${load.unit}` : ''].filter(Boolean).join(' ');
    return this.translate.instant('WOD.SCALED.BOARD_RX', {line});
  }

  /**
   * First line of the whiteboard: "Death by", "For Load · Complex", "5 × AMRAP", the format with its duration
   * when the duration is the workout itself ("EMOM 10 minutes", "EMOM 5 x 2:00"), else the format alone ("For
   * Time", "AMRAP": its duration goes in the time pastille, the rounds of a For Time in the frame).
   */
  formatLine(wod: WodResponse): string {
    const format = this.translate.instant('WOD.WOD_TYPES.' + wod.wodType);
    if (wod.rounds && wod.rounds > 1 && wod.wodType === 'AMRAP') return `${wod.rounds} × ${format}`;
    if (wod.structure === 'DEATH_BY') {
      return this.translate.instant('WOD.STRUCTURES.EMOM.DEATH_BY');
    }
    if (wod.structure === 'COMPLEX') {
      return `${format} · ${this.translate.instant('WOD.STRUCTURES.FOR_LOAD.COMPLEX')}`;
    }
    if (wod.structure === 'LADDER' && wod.ladderStart == null && wod.wodType === 'FOR_TIME') {
      return `${format} · ${this.translate.instant('WOD.STRUCTURES.FOR_TIME.LADDER')}`;
    }
    if (wod.workSeconds) {
      // Tabata 8 x 20s / 10s, Intervals 5 x (3:00 on / 1:00 off)
      const rounds = wod.emomRounds ? `${wod.emomRounds} x ` : '';
      const rest = wod.restSeconds ? ` / ${this.seconds(wod.restSeconds)}` : '';
      return `${format} ${rounds}${this.seconds(wod.workSeconds)}${rest}`;
    }
    if (wod.emomInterval && wod.emomRounds) {
      return wod.emomInterval === 60
        ? `${format} ${this.minutes(wod.emomRounds * 60)}`
        : `${format} ${wod.emomRounds} x ${formatDuration(wod.emomInterval)}`;
    }
    const scheme = wod.repScheme?.trim() ?? '';
    // "EMOM 30 min", "Tabata x 4": the rep scheme already is the format line
    return FORMAT_SCHEME.test(scheme) && !/^for time$/i.test(scheme) ? scheme : format;
  }

  /** For Load › Max: one N RM test or a total of maxes, written "5RM Thruster" line by line. */
  isMaxTest(wod: WodResponse): boolean {
    return wod.wodType === 'FOR_LOAD' && wod.structure === 'MAX';
  }

  /**
   * Rep scheme line, only when it adds something: the structure ("5 rounds", "3 x (15 / 30 / 15)") or
   * reps shared by the movements ("21-15-9"). A restated format or a list of the movement quantities
   * ("1 mile / 100 / 200 / 300 / 1 mile") is left out, the movement lines already say it.
   */
  repSchemeLine(wod: WodResponse): string {
    const scheme = wod.repScheme?.trim() ?? '';
    if (!scheme || FORMAT_SCHEME.test(scheme)) return '';
    const shared = wod.movements.some(wm => wm.repsScheme === wod.repScheme);
    return shared || STRUCTURE_SCHEME.test(scheme) ? scheme : '';
  }

  /**
   * Structure the format line does not say: an ascending ladder ("3-6-9-12..."), the progression
   * of a Death by ("1 rep the 1st minute, +1 each minute").
   */
  structureLine(wod: WodResponse): string {
    if (wod.structure === 'DEATH_BY') {
      const params = {start: wod.ladderStart ?? 1, step: wod.ladderStep ?? 1};
      // Open 14.2: +2 reps every 3 minutes, two rounds in each window (D253)
      const ladder = wod.emomInterval && wod.emomInterval !== 60
        ? this.translate.instant('WOD.BOARD.DEATH_BY_EVERY', {...params, interval: wod.emomInterval % 60 ? formatDuration(wod.emomInterval) : `${wod.emomInterval / 60} min`})
        : this.translate.instant('WOD.BOARD.DEATH_BY', params);
      return wod.rounds && wod.rounds > 1
        ? `${ladder} · ${this.translate.instant('WOD.BOARD.WINDOW_ROUNDS', {rounds: wod.rounds})}`
        : ladder;
    }
    if (wod.ladderStart && wod.ladderStep) {
      const start = wod.ladderStart, step = wod.ladderStep, end = wod.rules?.ladderEnd;
      const count = end && end >= start ? Math.floor((end - start) / step) + 1 : null;
      // Up to 6 rungs written in full ("2-4-6-8-10"), else the first ones and the last ("3-6-9…30"), open: "3-6-9-12…"
      if (count && count <= 6) return Array.from({length: count}, (_, i) => start + i * step).join('-');
      const rungs = [0, 1, 2, ...(count ? [] : [3])].map(i => start + i * step);
      return `${rungs.join('-')}…${count ? start + (count - 1) * step : ''}`;
    }
    return '';
  }

  /**
   * Rest between rounds ("Rest 2:00 between rounds"), between sets for strength and max reps (audit 10.2); not for
   * intervals whose rest is on the format line.
   */
  restLabel(wod: WodResponse): string {
    // Rest as long as needed (D244)
    if (wod.rules?.restAsNeeded && !wod.workSeconds) return this.translate.instant('WOD.BOARD.REST_AS_NEEDED');
    if (!wod.restSeconds || wod.workSeconds) return '';
    const sets = wod.wodType === 'FOR_LOAD' || wod.structure === 'MAX_REPS';
    return this.translate.instant(sets ? 'WOD.BOARD.REST_SETS' : 'WOD.BOARD.REST', {rest: this.seconds(wod.restSeconds)});
  }

  /** Carried load (vest, backpack), men's / women's in the user's units. */
  carriedLoad(wod: WodResponse): MeasurePair | null {
    return this.unitService.loadPair(wod.carriedLoad, wod.carriedLoadFemale, wod.carriedLoadUnit,
      this.authService.currentUser()?.division);
  }

  /**
   * The orange time pastille: the duration of an AMRAP ("20 minutes", "7'05"), else the time cap ("Time cap
   * 15'", men's / women's when they differ).
   */
  timePill(wod: WodResponse): string {
    if (!wod.timeCapSeconds) return '';
    // A duration for an AMRAP or a practice, a window for strength (audit 4.4)
    if (wod.wodType === 'AMRAP' || wod.wodType === 'FOR_QUALITY') return this.minutes(wod.timeCapSeconds);
    if (wod.wodType === 'FOR_LOAD') {
      return this.translate.instant('WOD.BOARD.WINDOW_PILL', {time: formatTimeCapShort(wod.timeCapSeconds)});
    }
    const female = wod.rules?.timeCapSecondsFemale;
    const caps = [wod.timeCapSeconds, female && female !== wod.timeCapSeconds ? female : null]
      .map(formatTimeCapShort).filter(Boolean);
    return `${this.translate.instant('WOD.FIELDS.TIME_CAP')} ${caps.join('/')}`;
  }

  /**
   * Quantity written before the movement on the whiteboard: its sets and reps ("5 x 5"; reps omitted
   * when they repeat the WOD's rep scheme, as in "21-15-9 / Thruster / Pull-up"), men's/women's
   * calories or distance; the duration only when nothing else is given.
   */
  quantity(wm: WodMovementResponse, wod: WodResponse, omitScheme: string | null | undefined = wod.repScheme): string {
    // For Load › Max: "5RM Thruster", N from the WOD (repMax), else the line's reps (CrossFit Total: "1RM Back Squat")
    if (this.isMaxTest(wod)) {
      const n = wod.repMax ?? (/^\d+$/.test(wm.repsScheme?.trim() ?? '') ? Number(wm.repsScheme) : null);
      return n ? `${n}RM` : '';
    }
    // "max" is written "Max" on the board; women's reps after the men's ("20/15")
    const female = wm.rules?.repsSchemeFemale;
    const scheme = wm.repsScheme && female && female !== wm.repsScheme ? `${wm.repsScheme}/${female}` : wm.repsScheme;
    const reps = scheme && wm.repsScheme !== omitScheme ? scheme.replace(/^max\b/, 'Max') : this.positionReps(wm);
    const calories = [wm.calories, wm.caloriesFemale].filter(v => v != null).join('/');
    // A hold or a work time in sets: "3 x 30 s" (audit 10.1)
    const duration = !reps && wm.durationSeconds ? formatDuration(wm.durationSeconds) : '';
    const parts = [
      wm.sets ? (reps ? `${wm.sets} x ${reps}` : duration ? `${wm.sets} x ${duration}` : `${wm.sets} x`) : reps,
      calories ? `${calories} cal` : '',
      this.distanceQuantity(wm)
    ].filter(Boolean);
    if (parts.length === 0 && duration) parts.push(duration);
    return parts.join(' ');
  }

  /**
   * Movement name in CrossFit English jargon, variants built in, plural for a number of reps:
   * "9 Hang Power Cleans", "9 Bar Muscle-Ups"; "Partner Barbell Carry" when a team carries together.
   */
  movementName(wm: WodMovementResponse, wod: WodResponse): string {
    const reps = wm.repsScheme?.trim() || (ladderValues(wod.repScheme ?? '') ? wod.repScheme ?? '' : '');
    const measured = wm.distance != null || wm.calories != null || (!reps && wm.durationSeconds != null);
    const plural = !!reps && !measured && !this.isMaxTest(wod) && !/^1(?![\d-])/.test(reps);
    const name = boardName(
      {name: wm.movement.name, allowed: wm.movement.equipment, equipment: wm.equipment, techniques: wm.techniques, display: wm.display}, plural);
    return this.partnerCarry(wm, wod) ? `${this.translate.instant('WOD.BOARD.SPLITS.PARTNER')} ${name}` : name;
  }

  /**
   * Team WOD: "Each", "Synchro" for reps done together, "Together" for a run; the total is the default, a
   * carry together is a partner carry, a split shared by every line is a badge.
   */
  teamSplit(wm: WodMovementResponse, wod: WodResponse): string {
    if (!wod.teamSize || !wm.teamSplit || wm.teamSplit === 'TOTAL' || this.partnerCarry(wm, wod)) return '';
    if (wod === this.board() && this.commonSplit()) return '';
    const moving = wm.distance != null || wm.calories != null || wm.durationSeconds != null;
    return this.translate.instant('WOD.BOARD.PILLS.' + this.splitKey(wm.teamSplit, moving));
  }

  /**
   * Pastilles after a line, in CrossFit English: team split, Unbroken, Max, Cut-off, "+2 / round", "1 rep = 5
   * ft", workers at once, performed by, carried load on some lines, group, Scaled only.
   */
  linePills(wm: WodMovementResponse, wod: WodResponse): LinePill[] {
    const r = wm.rules ?? {};
    const pill = (key: string, params?: object): LinePill => ({text: this.translate.instant('WOD.BOARD.PILLS.' + key, params), split: false});
    const pills: LinePill[] = [];
    const split = this.teamSplit(wm, wod);
    if (split) pills.push({text: split, split: true});
    if (r.unbroken) pills.push(pill('UNBROKEN'));
    if (r.maxReps) pills.push(pill('MAX'));
    if (r.cutoffSeconds) {
      const female = r.cutoffSecondsFemale && r.cutoffSecondsFemale !== r.cutoffSeconds ? r.cutoffSecondsFemale : null;
      pills.push(pill('CUTOFF', {time: [r.cutoffSeconds, female].filter(v => v != null).map(formatDuration).join('/')}));
    }
    if (r.repsIncrement) {
      pills.push(r.repsIncrementEveryRounds && r.repsIncrementEveryRounds > 1
        ? pill('INCREMENT_ROUNDS', {count: r.repsIncrement, rounds: r.repsIncrementEveryRounds})
        : pill('INCREMENT', {count: r.repsIncrement}));
    }
    if (r.repDistance) pills.push(pill('REP_DISTANCE', {distance: this.unitService.formatDistance(r.repDistance, null, r.repDistanceUnit)}));
    if (r.workersAtOnce) pills.push(pill('AT_ONCE', {count: r.workersAtOnce}));
    if (r.athletesOnImplement) pills.push(pill('ON_IMPLEMENT', {count: r.athletesOnImplement}));
    if (r.partnerHoldLine) pills.push(pill('PARTNER_HOLD', {line: r.partnerHoldLine}));
    if (r.performedBy) pills.push(pill(r.performedBy));
    if (r.carriesLoad && wod.carriedLoad != null && wod.rules?.carriedLoadAllLines === false) {
      pills.push(pill('WITH_' + (wod.rules?.carriedLoadType ?? 'VEST')));
    }
    if (r.groupIndex && wod.blocks?.length) pills.push(pill('GROUP', {index: r.groupIndex}));
    if (r.scaledOnly && this.version() === 'SCALED') pills.push(pill('SCALED_ONLY'));
    return pills;
  }

  /**
   * Men's / women's load and height, then the shuttle length, in the user's units, written after the
   * movement: "61/43 kg", "60/50 cm", "25 ft", the value of the user's division highlighted (D31).
   */
  measures(wm: WodMovementResponse): MeasurePair[] {
    const division = this.authService.currentUser()?.division;
    const ratio = wm.rules?.bodyweightRatio;
    const bodyweight: MeasurePair | null = ratio
      ? {values: [ratio, wm.rules?.bodyweightRatioFemale].filter(v => v != null).map(v => this.decimal(v as number)),
         unit: this.translate.instant('WOD.BOARD.BODYWEIGHT'), mine: null}
      : null;
    const load = this.unitService.lineLoadPair(wm, division);
    return [
      // Two dumbbells or kettlebells: "2 × 22.5/15 kg", the load being per implement (audit 2.10)
      load && wm.display?.implementCount === 2 ? {...load, prefix: '2 ×'} : load,
      bodyweight,
      this.unitService.lineHeightPair(wm, division),
      this.unitService.distancePair(wm.length, null, wm.lengthUnit, division)
    ].filter((pair): pair is MeasurePair => pair != null);
  }

  movementNotes(wm: WodMovementResponse): string {
    return localizedText(this.activeLang(), wm.notesEn, wm.notesFr);
  }

  /**
   * The interval of a station of an EMOM in rotation (audit 10.4): "Min 2" every minute, "Int. 2" every X; empty
   * otherwise, and for a buy-in or cash-out line.
   */
  rotationSlot(wm: WodMovementResponse, wod: WodResponse): string {
    if (!wod.rules?.rotating || wod.wodType !== 'EMOM' || (wm.segment ?? 'MAIN') !== 'MAIN') return '';
    const stations = this.sortedMovements().filter(m => (m.segment ?? 'MAIN') === 'MAIN');
    const n = stations.findIndex(m => m.id === wm.id) + 1;
    if (n === 0) return '';
    const everyMinute = (wod.emomInterval ?? 60) === 60 && wod.structure !== 'INTERVALS';
    return this.translate.instant(everyMinute ? 'WOD.BOARD.ROTATION_MINUTE' : 'WOD.BOARD.ROTATION_INTERVAL', {n});
  }

  /** The line's standard (D198), its Scaled standard on the Scaled board when it has one. */
  lineStandard(wm: WodMovementResponse): string {
    const r = wm.rules ?? {};
    const scaled = this.version() === 'SCALED' ? localizedText(this.activeLang(), r.scaledStandardEn, r.scaledStandardFr) : '';
    return scaled || localizedText(this.activeLang(), r.standardEn, r.standardFr);
  }

  /** The WOD's standard (D198): rules too rare for a field, written once for the whole WOD. */
  wodStandard(): string {
    const r = this.wod().rules ?? {};
    return localizedText(this.activeLang(), r.standardEn, r.standardFr);
  }

  /** The frames of the rounds: one per block, else one per relay group, else a single frame. */
  private mainFrames(lines: WodMovementResponse[], w: WodResponse): BoardFrame[] {
    if (!lines.length) return [];
    const blocks = [...(w.blocks ?? [])].sort((a, b) => a.blockIndex - b.blockIndex);
    if (blocks.length) return this.blockFrames(lines, w, blocks);
    const groups = [...(w.teamGroups ?? [])].sort((a, b) => a.groupIndex - b.groupIndex);
    if (groups.length && lines.some(wm => wm.rules?.groupIndex)) return this.groupFrames(lines, w, groups);
    const r = w.rules ?? {};
    const after = [this.restLabel(w)];
    // Lifting ladders: a bar every N seconds (D244)
    if (r.barIntervalSeconds) after.push(this.translate.instant('WOD.BOARD.BAR_INTERVAL', {time: this.seconds(r.barIntervalSeconds)}));
    if (r.timeGainSeconds && r.timeGainEveryRounds) {
      after.push(this.translate.instant('WOD.BOARD.TIME_GAIN_ROUNDS', {count: r.timeGainEveryRounds, gain: this.minutes(r.timeGainSeconds)}));
    }
    return [{
      ...this.frame('main', 'MAIN', w, lines),
      scheme: this.isMaxTest(w) ? '' : this.repSchemeLine(w) || this.structureLine(w),
      right: w.wodType === 'FOR_TIME' && w.rounds && w.rounds > 1 ? this.translate.instant('WOD.BOARD.ROUNDS', {count: w.rounds}) : '',
      after: after.filter(Boolean)
    }];
  }

  /** "Block 1" on the left, its rounds or time window on the right; "Then" or the time gained between blocks. */
  private blockFrames(lines: WodMovementResponse[], w: WodResponse, blocks: NonNullable<WodResponse['blocks']>): BoardFrame[] {
    const r = w.rules ?? {};
    const frames: BoardFrame[] = [];
    const loose = lines.filter(wm => !wm.rules?.blockIndex);
    if (loose.length) frames.push(this.frame('loose', 'MAIN', w, loose));
    let start = 0;
    blocks.forEach((block, i) => {
      const cap = block.timeCapSeconds;
      const right = block.rounds && block.rounds > 1
        ? this.translate.instant('WOD.BOARD.ROUNDS', {count: block.rounds})
        : cap ? `${formatDuration(start)} – ${formatDuration(start + cap)}` : '';
      if (cap) start += cap;
      const after: string[] = [];
      if (block.restAfterSeconds) after.push(this.translate.instant('WOD.BOARD.REST_AFTER', {rest: this.seconds(block.restAfterSeconds)}));
      if (i < blocks.length - 1) {
        after.push(r.timeGainSeconds && !r.timeGainEveryRounds
          ? this.translate.instant('WOD.BOARD.TIME_GAIN', {gain: this.minutes(r.timeGainSeconds)})
          : this.translate.instant('WOD.BOARD.THEN'));
      } else if (r.blocksRepeat) {
        after.push(this.translate.instant('WOD.BOARD.REPEAT_BLOCKS'));
      }
      frames.push({
        ...this.frame('block-' + block.blockIndex, 'MAIN', w, lines.filter(wm => wm.rules?.blockIndex === block.blockIndex)),
        label: this.translate.instant('WOD.BOARD.BLOCK', {index: block.blockIndex}),
        right, after
      });
    });
    return frames;
  }

  /** One frame per relay group: "Athlete N" and its H/F pastilles on the right, the group's shared scheme on the left. */
  private groupFrames(lines: WodMovementResponse[], w: WodResponse, groups: NonNullable<WodResponse['teamGroups']>): BoardFrame[] {
    const frames: BoardFrame[] = [];
    const loose = lines.filter(wm => !wm.rules?.groupIndex);
    if (loose.length) frames.push(this.frame('loose', 'MAIN', w, loose));
    for (const group of groups) {
      const own = lines.filter(wm => wm.rules?.groupIndex === group.groupIndex);
      if (!own.length) continue;
      const schemes = new Set(own.map(wm => wm.repsScheme ?? ''));
      const shared = own.length > 1 && schemes.size === 1 && !schemes.has('') ? own[0].repsScheme! : '';
      frames.push({
        ...this.frame('group-' + group.groupIndex, 'MAIN', w, own),
        scheme: shared,
        omitScheme: shared || w.repScheme || null,
        right: this.translate.instant(group.size === 1 ? 'WOD.BOARD.RELAY' : 'WOD.BOARD.GROUP', {index: group.groupIndex}),
        sexes: [...Array(group.men ?? 0).fill('MEN'), ...Array(group.women ?? 0).fill('WOMEN')]
      });
    }
    return frames;
  }

  /** The linked WOD before this one (18.2 before 18.2a), titled with a link, then "in the remaining time". */
  private followedFrame(followed: WodResponse, w: WodResponse): BoardFrame {
    const lines = sortLines(scaledWod(followed, false).movements).filter(wm => (wm.segment ?? 'MAIN') === 'MAIN');
    return {
      ...this.frame('followed', 'MAIN', followed, lines),
      label: followed.title,
      link: ['/wods', followed.id],
      after: [
        this.translate.instant(w.rules?.followsSharedCap ? 'WOD.BOARD.FOLLOWS_SHARED' : 'WOD.BOARD.THEN'),
        // Ties broken by the score of the WOD followed (18.2a by 18.2), M2
        w.rules?.followsTiebreak ? this.translate.instant('WOD.BOARD.FOLLOWS_TIEBREAK', {title: followed.title}) : ''
      ].filter(Boolean)
    };
  }

  private segmentFrame(segment: WodSegment, lines: WodMovementResponse[], w: WodResponse): BoardFrame {
    return {...this.frame(segment, segment, w, lines), label: this.translate.instant('WOD.SEGMENTS.' + segment)};
  }

  private frame(key: string, segment: WodSegment, wod: WodResponse, movements: WodMovementResponse[]): BoardFrame {
    return {key, segment, scheme: '', label: '', link: null, right: '', sexes: [], wod, omitScheme: wod.repScheme ?? null,
      movements, after: []};
  }

  /** Reps per round or relay place given position by position ("15-13-11"), when the line has no scheme. */
  private positionReps(wm: WodMovementResponse): string {
    const reps = (wm.positionValues ?? []).filter(v => v.field === 'REPS').sort((a, b) => a.position - b.position);
    return reps.map(v => v.value).join('-');
  }

  /** "400 m", or a distance scheme in the user's units ("50-40-30 ft"). */
  private distanceQuantity(wm: WodMovementResponse): string {
    const scheme = wm.rules?.distanceScheme?.split('-').map(Number).filter(v => !Number.isNaN(v) && v > 0) ?? [];
    if (scheme.length < 2) {
      // Men's / women's distance (D242): "800/400 m"
      const men = this.unitService.formatDistance(wm.distance, null, wm.distanceUnit);
      const female = wm.rules?.distanceFemale;
      if (female == null || female === wm.distance || !men) return men;
      const women = this.unitService.formatDistance(female, null, wm.distanceUnit);
      const [value, ...unit] = men.split(' ');
      return `${value}/${women.split(' ')[0]} ${unit.join(' ')}`.trim();
    }
    const parts = scheme.map(v => this.unitService.formatDistance(v, null, wm.distanceUnit));
    const unit = parts[parts.length - 1].split(' ').slice(1).join(' ');
    return `${parts.map(p => p.split(' ')[0]).join('-')} ${unit}`.trim();
  }

  private splitKey(split: TeamSplit, moving: boolean): string {
    return split === 'TOGETHER' && moving ? 'ALONGSIDE' : split;
  }

  /** "1.5" or "1,5" in the language shown. */
  private decimal(value: number): string {
    return value.toLocaleString(this.activeLang());
  }

  private partnerCarry(wm: WodMovementResponse, wod: WodResponse): boolean {
    return !!wod.teamSize && wm.teamSplit === 'TOGETHER' && ['CARRY', 'SLED'].includes(wm.movement.category ?? '');
  }

  /** "20s" under a minute, "3:00" from a minute. */
  private seconds(value: number): string {
    return value < 60 ? `${value}s` : formatDuration(value);
  }

  /** "20 minutes", or "7'05" for a duration that is not a whole number of minutes. */
  private minutes(seconds: number): string {
    return seconds % 60 === 0
      ? this.translate.instant('WOD.FIELDS.DURATION_MINUTES', {count: seconds / 60})
      : formatTimeCapShort(seconds);
  }
}

/** Lines by order, unordered ones last. */
function sortLines(lines: WodMovementResponse[]): WodMovementResponse[] {
  return [...lines].sort((a, b) => (a.orderIndex ?? Number.MAX_SAFE_INTEGER) - (b.orderIndex ?? Number.MAX_SAFE_INTEGER));
}

/**
 * The WOD in one version: RX hides the Scaled-only lines; Scaled hides the lines removed in Scaled, shows each
 * line's Scaled version and the official Scaled format (rep scheme, rounds, time cap, sub-category).
 */
function scaledWod(w: WodResponse, scaled: boolean): WodResponse {
  const r = w.rules ?? {};
  const scaledScheme = scaled ? r.scaledRepScheme || null : null;
  const movements = (w.movements ?? [])
    .filter(wm => scaled ? !wm.rules?.scaledRemoved : !wm.rules?.scaledOnly)
    .map(wm => {
      const line = scaled && wm.scaled ? scaledView(wm) : wm;
      // A line following the WOD's scheme follows the Scaled scheme
      return scaledScheme && line.repsScheme === w.repScheme ? {...line, repsScheme: scaledScheme} : line;
    });
  if (!scaled) return {...w, movements};
  return {
    ...w, movements,
    repScheme: scaledScheme ?? w.repScheme,
    rounds: r.scaledRounds ?? w.rounds,
    repsPerRound: r.scaledRepsPerRound ?? w.repsPerRound,
    timeCapSeconds: r.scaledTimeCapSeconds ?? w.timeCapSeconds,
    structure: r.scaledStructure ?? w.structure
  };
}

/** A line of the official Scaled version shown as a WOD line (the response carries every value of the version). */
function scaledView(wm: WodMovementResponse): WodMovementResponse {
  const s = wm.scaled!;
  return {
    ...wm,
    movement: {...wm.movement, id: s.movement.id, name: s.movement.name, category: s.movement.category,
      equipment: s.movement.id === wm.movement.id ? wm.movement.equipment : []},
    equipment: s.equipment,
    techniques: s.techniques,
    componentTechniques: s.movement.id === wm.movement.id ? wm.componentTechniques : [],
    repsScheme: s.repsScheme ?? undefined,
    weight: s.weight ?? undefined,
    weightFemale: s.weightFemale ?? undefined,
    weightUnit: s.weightUnit ?? undefined,
    distance: s.distance ?? undefined,
    distanceUnit: s.distanceUnit ?? undefined,
    calories: s.calories ?? undefined,
    caloriesFemale: s.caloriesFemale ?? undefined,
    height: s.height ?? undefined,
    heightFemale: s.heightFemale ?? undefined,
    heightUnit: s.heightUnit ?? undefined,
    durationSeconds: s.durationSeconds ?? undefined,
    percentOfRm: s.weight != null || s.weightFemale != null ? null : wm.percentOfRm,
    display: s.display ?? null,
    equivalents: s.equivalents ?? null,
    scaled: null
  };
}
