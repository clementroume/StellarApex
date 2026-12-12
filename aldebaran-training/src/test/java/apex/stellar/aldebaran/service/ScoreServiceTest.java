package apex.stellar.aldebaran.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import apex.stellar.aldebaran.client.AntaresClient.AthleteFacts;
import apex.stellar.aldebaran.client.AntaresClient;
import apex.stellar.aldebaran.dto.ScoreComparisonResponse;
import apex.stellar.aldebaran.dto.ScoreRequest;
import apex.stellar.aldebaran.dto.ScoreResponse;
import apex.stellar.aldebaran.dto.WodResponse;
import apex.stellar.aldebaran.dto.WodRulesDto;
import apex.stellar.aldebaran.exception.AntaresUnavailableException;
import apex.stellar.aldebaran.exception.InvalidScoreException;
import apex.stellar.aldebaran.exception.ResourceNotFoundException;
import apex.stellar.aldebaran.mapper.ScoreMapper;
import apex.stellar.aldebaran.model.entities.Score.ScalingLevel;
import apex.stellar.aldebaran.model.entities.Score;
import apex.stellar.aldebaran.model.entities.ScoreTeam;
import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.model.enums.Division;
import apex.stellar.aldebaran.repository.ScoreRepository;
import apex.stellar.aldebaran.repository.ScoreTeamRepository;
import apex.stellar.aldebaran.repository.SessionBlockRepository;
import apex.stellar.aldebaran.repository.SessionLogRepository;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.security.SecurityService;
import apex.stellar.aldebaran.service.BalanceMaintenanceService;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

@ExtendWith(MockitoExtension.class)
class ScoreServiceTest {

  private final Long userId = 123L;
  @Mock private ScoreRepository scoreRepository;
  @Mock private WodRepository wodRepository;
  @Mock private WodService wodService;
  @Mock private ScoreMapper scoreMapper;
  @Mock private SecurityService securityService;
  @Mock private AntaresClient antaresClient;
  @Mock private SessionLogRepository sessionLogRepository;
  @Mock private SessionBlockRepository sessionBlockRepository;
  @Mock private SessionLogService sessionLogService;
  @Mock private MovementRecordService movementRecordService;
  @Mock private BalanceMaintenanceService balanceMaintenance;
  @Mock private ScoreTeamRepository scoreTeamRepository;
  @Mock private ScoreLineService scoreLineService;
  @InjectMocks private ScoreService scoreService;

  private Wod wodProxy;
  private ScoreRequest requestTime;
  private Score scoreEntityTime;

  @BeforeEach
  void setUp() {
    // Athletes logged for by staff: no division nor birth year unless a test states them
    lenient().when(antaresClient.getAthleteFacts(any())).thenReturn(new AthleteFacts(null, null));
    // A time cap: a TIME score may be capped (lot E 9.2)
    wodProxy = Wod.builder().id(1L).scoreType(ScoreType.TIME).timeCapSeconds(1200).build();

    requestTime =
        new ScoreRequest(
            null,
            LocalDate.now(),
            1L,
            5,
            0,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ScalingLevel.RX,
            false, null,
            null, null);

    scoreEntityTime =
        Score.builder()
            .id(50L)
            .wod(wodProxy)
            .userId(userId)
            .timeSeconds(300)
            .scaling(ScalingLevel.RX)
            .personalRecord(false)
            .build();
  }

  // =========================================================================
  // HELPER MOCK
  // =========================================================================

  private void mockWodDetailHit(ScoreType type) {
    WodResponse dto = mock(WodResponse.class);
    when(dto.scoreType()).thenReturn(type);
    // A mock returns 0 for an Integer: an individual WOD has no team size
    lenient().when(dto.teamSize()).thenReturn(null);
    when(wodService.getWodDetail(1L)).thenReturn(dto);
  }

  // =========================================================================
  // READ OPERATIONS
  // =========================================================================

  @Test
  @DisplayName("getMyScores: should return user scores filtered by WOD")
  void testGetMyScores_WithWodId() {
    when(securityService.getCurrentUserId()).thenReturn(userId);
    Pageable pageable = PageRequest.of(0, 20);
    when(scoreRepository.findByUserIdAndWodId(eq(userId), eq(1L), any(Pageable.class)))
        .thenReturn(Page.empty());

    Slice<ScoreResponse> result = scoreService.getMyScores(1L, null, pageable);

    assertNotNull(result);
    verify(scoreRepository).findByUserIdAndWodId(eq(userId), eq(1L), any(Pageable.class));
  }

  @Test
  @DisplayName("getMyScores: should return all user scores when no WOD filter")
  void testGetMyScores_NoFilter() {
    when(securityService.getCurrentUserId()).thenReturn(userId);
    Pageable pageable = PageRequest.of(0, 20);
    when(scoreRepository.findByUserId(eq(userId), any(Pageable.class))).thenReturn(Page.empty());

    Slice<ScoreResponse> result = scoreService.getMyScores(null, null, pageable);

    assertNotNull(result);
    verify(scoreRepository).findByUserId(eq(userId), any(Pageable.class));
  }

  @Test
  @DisplayName("getLeaderboard: should return PRs for WOD")
  void testGetLeaderboard_Success() {
    Pageable pageable = PageRequest.of(0, 20);
    mockWodDetailHit(ScoreType.TIME);
    when(scoreRepository.findLeaderboard(eq(1L), eq(ScalingLevel.RX), any(Pageable.class)))
        .thenReturn(Page.empty());

    Slice<ScoreResponse> result =
        scoreService.getLeaderboard(1L, ScalingLevel.RX, null, false, null, null, null, pageable);

    assertNotNull(result);
  }

  // =========================================================================
  // WRITE OPERATIONS (logScore, updateScore, deleteScore)
  // =========================================================================

  private ScoreRequest timeRequest(Long wodId, boolean capped) {
    return new ScoreRequest(
        null, LocalDate.now(), wodId, 5, 0, null, null, null, null, null, null, null, null,
        ScalingLevel.RX, capped, null, null, null);
  }

  private Score score(long id, ScalingLevel scaling) {
    return Score.builder().id(id).wod(wodProxy).userId(userId).scaling(scaling).build();
  }

  @Test
  @DisplayName("logScore: should save new score and trigger PR check")
  void testLogScore_Success() {
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(requestTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.save(scoreEntityTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(scoreEntityTime));
    when(scoreMapper.toResponse(scoreEntityTime)).thenReturn(mock(ScoreResponse.class));

    scoreService.logScore(requestTime);

    verify(scoreRepository, atLeastOnce()).save(scoreEntityTime);
    assertSame(wodProxy, scoreEntityTime.getWod());
    assertTrue(scoreEntityTime.isPersonalRecord(), "Only score should be PR");
  }

  @Test
  @DisplayName("logScore: unknown WOD -> 404, nothing saved")
  void testLogScore_WodNotFound() {
    when(wodRepository.findById(1L)).thenReturn(Optional.empty());

    assertThrows(ResourceNotFoundException.class, () -> scoreService.logScore(requestTime));
    verify(scoreRepository, never()).save(any());
  }

  @Test
  @DisplayName("logScore: should use explicit userId if provided (admin)")
  void testLogScore_ExplicitUser() {
    Long targetUser = 999L;
    ScoreRequest requestForOther =
        new ScoreRequest(
            targetUser, LocalDate.now(), 1L, 5, 0, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null);
    Score scoreForOther =
        Score.builder().id(60L).userId(targetUser).timeSeconds(300).scaling(ScalingLevel.RX).build();

    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(requestForOther)).thenReturn(scoreForOther);
    when(scoreRepository.save(any())).thenReturn(scoreForOther);
    when(scoreRepository.findByWodIdAndUserId(1L, targetUser)).thenReturn(List.of(scoreForOther));
    when(scoreMapper.toResponse(scoreForOther)).thenReturn(mock(ScoreResponse.class));

    scoreService.logScore(requestForOther);

    ArgumentCaptor<Score> captor = ArgumentCaptor.forClass(Score.class);
    verify(scoreRepository, atLeastOnce()).save(captor.capture());
    assertEquals(targetUser, captor.getValue().getUserId());
  }

  @Test
  @DisplayName("logScore: time-capped TIME score keeps the reps and drops the time")
  void testLogScore_TimeCapped() {
    ScoreRequest request = timeRequest(1L, true);
    Score capped =
        Score.builder().timeSeconds(300).reps(45).timeCapped(true).scaling(ScalingLevel.RX).build();
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(request)).thenReturn(capped);
    when(scoreRepository.save(capped)).thenReturn(capped);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(capped));

    scoreService.logScore(request);

    assertNull(capped.getTimeSeconds());
    assertTrue(capped.getTimeCapped());
    assertEquals(45, capped.getReps());
  }

  @Test
  @DisplayName("logScore: time-capped score without reps -> 400")
  void testLogScore_TimeCappedWithoutReps() {
    ScoreRequest request = timeRequest(1L, true);
    Score capped = Score.builder().timeSeconds(300).timeCapped(true).scaling(ScalingLevel.RX).build();
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(request)).thenReturn(capped);

    InvalidScoreException ex =
        assertThrows(InvalidScoreException.class, () -> scoreService.logScore(request));
    assertEquals("error.score.capped.reps.required", ex.getMessageKey());
    verify(scoreRepository, never()).save(any());
  }

  @Test
  @DisplayName("logScore: missing value for the WOD's score type -> 400")
  void testLogScore_MissingValue() {
    Wod weightWod = Wod.builder().id(1L).scoreType(ScoreType.WEIGHT).build();
    Score empty = Score.builder().reps(5).timeCapped(true).scaling(ScalingLevel.RX).build();
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(weightWod));
    when(scoreMapper.toEntity(requestTime)).thenReturn(empty);

    InvalidScoreException ex =
        assertThrows(InvalidScoreException.class, () -> scoreService.logScore(requestTime));
    assertEquals("error.score.value.required.WEIGHT", ex.getMessageKey());
    assertFalse(empty.getTimeCapped(), "Only TIME scores can be time-capped");
  }

  @Test
  @DisplayName("updateScore: should update fields and trigger PR check")
  void testUpdateScore_Success() {
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));
    when(scoreRepository.save(scoreEntityTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(scoreEntityTime));
    when(scoreMapper.toResponse(scoreEntityTime)).thenReturn(mock(ScoreResponse.class));

    scoreService.updateScore(50L, requestTime);

    verify(scoreMapper).updateEntity(requestTime, scoreEntityTime);
    verify(scoreRepository, atLeastOnce()).save(scoreEntityTime);
  }

  @Test
  @DisplayName("updateScore: request pointing at another WOD -> 400, nothing changed")
  void testUpdateScore_WodMismatch() {
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));

    InvalidScoreException ex =
        assertThrows(
            InvalidScoreException.class, () -> scoreService.updateScore(50L, timeRequest(2L, false)));
    assertEquals("error.score.wod.mismatch", ex.getMessageKey());
    verify(scoreMapper, never()).updateEntity(any(), any());
    verify(scoreRepository, never()).findByWodIdAndUserId(any(), any());
  }

  @Test
  @DisplayName("updateScore: should throw exception if Score not found")
  void testUpdateScore_NotFound() {
    when(scoreRepository.findById(99L)).thenReturn(Optional.empty());
    assertThrows(ResourceNotFoundException.class, () -> scoreService.updateScore(99L, requestTime));
  }

  @Test
  @DisplayName("deleteScore: should delete and flush before PR check")
  void testDeleteScore_Success() {
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of());

    scoreService.deleteScore(50L);

    verify(scoreRepository).delete(scoreEntityTime);
    verify(scoreRepository).flush();
  }

  @Test
  @DisplayName("deleteScore: a member leaving a team marks the weeks of the members who stay (D128)")
  void testDeleteScore_MemberLeavesTeam() {
    var team =
        ScoreTeam.builder()
            .id(9L)
            .createdBy(7L)
            .memberIds(new LinkedHashSet<>(List.of(userId, 7L, 8L)))
            .build();
    scoreEntityTime.setTeam(team);
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of());

    scoreService.deleteScore(50L);

    verify(balanceMaintenance)
        .scoreChanged(
            argThat(ids -> ids.containsAll(List.of(userId, 7L, 8L)) && ids.size() == 3),
            any(),
            any());
  }

  @Test
  @DisplayName("deleteScore: should throw exception if Score not found")
  void testDeleteScore_NotFound() {
    when(scoreRepository.findById(99L)).thenReturn(Optional.empty());
    assertThrows(ResourceNotFoundException.class, () -> scoreService.deleteScore(99L));
  }

  // =========================================================================
  // PR CALCULATION ENGINE (Tested via deleteScore to trigger recalculation)
  // =========================================================================

  private void deleteTriggeringPr(ScoreType type, List<Score> remaining) {
    wodProxy.setScoreType(type);
    when(scoreRepository.findById(99L)).thenReturn(Optional.of(score(99L, ScalingLevel.RX)));
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(remaining);
    scoreService.deleteScore(99L);
  }

  @Test
  @DisplayName("PR Calculation: Time (Lower is Better)")
  void testPrCalculation_Time() {
    Score s1 = score(10L, ScalingLevel.RX);
    s1.setTimeSeconds(100);
    s1.setPersonalRecord(true);
    Score s2 = score(11L, ScalingLevel.RX);
    s2.setTimeSeconds(90); // Better
    Score s3 = score(12L, ScalingLevel.RX);
    s3.setTimeSeconds(110);

    deleteTriggeringPr(ScoreType.TIME, List.of(s1, s2, s3));

    assertFalse(s1.isPersonalRecord(), "Score 10 should lose PR status");
    assertTrue(s2.isPersonalRecord(), "Score 11 should gain PR status");
    assertFalse(s3.isPersonalRecord());
    verify(scoreRepository).saveAll(List.of(s1, s2, s3));
  }

  @Test
  @DisplayName("PR Calculation: a finished time beats a time-capped score")
  void testPrCalculation_TimeCapped() {
    Score capped = score(10L, ScalingLevel.RX);
    capped.setTimeCapped(true);
    capped.setReps(200);
    Score slow = score(11L, ScalingLevel.RX);
    slow.setTimeSeconds(1199);

    deleteTriggeringPr(ScoreType.TIME, List.of(capped, slow));

    assertTrue(slow.isPersonalRecord());
    assertFalse(capped.isPersonalRecord());
  }

  @Test
  @DisplayName("PR Calculation: time-capped scores rank by reps at the cap")
  void testPrCalculation_TimeCappedReps() {
    Score fewer = score(10L, ScalingLevel.RX);
    fewer.setTimeCapped(true);
    fewer.setReps(40);
    Score more = score(11L, ScalingLevel.RX);
    more.setTimeCapped(true);
    more.setReps(45);

    deleteTriggeringPr(ScoreType.TIME, List.of(fewer, more));

    assertTrue(more.isPersonalRecord());
    assertFalse(fewer.isPersonalRecord());
  }

  @Test
  @DisplayName("PR Calculation: RX beats any Scaled, the official Scaled beats a free one")
  void testPrCalculation_ScalingTier() {
    Score scaled = score(10L, ScalingLevel.SCALED);
    scaled.setTimeSeconds(200);
    Score rx = score(11L, ScalingLevel.RX);
    rx.setTimeSeconds(400);

    deleteTriggeringPr(ScoreType.TIME, List.of(scaled, rx));
    assertTrue(rx.isPersonalRecord());
    assertFalse(scaled.isPersonalRecord());

    Score official = score(12L, ScalingLevel.SCALED);
    official.setScaledOfficial(true);
    official.setTimeSeconds(500);
    official.setRxPlus(false);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(scaled, official));
    scoreService.deleteScore(99L);
    assertTrue(official.isPersonalRecord());
    assertFalse(scaled.isPersonalRecord());
  }

  @Test
  @DisplayName("PR Calculation: total reps (Higher is Better)")
  void testPrCalculation_TotalReps() {
    Score s1 = score(10L, ScalingLevel.RX);
    s1.setReps(160);
    Score s2 = score(11L, ScalingLevel.RX);
    s2.setReps(170); // Better
    Score s3 = score(12L, ScalingLevel.RX);
    s3.setReps(150);

    deleteTriggeringPr(ScoreType.REPS, List.of(s1, s2, s3));

    assertTrue(s2.isPersonalRecord());
    assertFalse(s3.isPersonalRecord());
  }

  @Test
  @DisplayName("PR Calculation: Weight (Higher is Better)")
  void testPrCalculation_Weight() {
    Score s1 = score(10L, ScalingLevel.RX);
    s1.setMaxWeightKg(100.0);
    Score s2 = score(11L, ScalingLevel.RX);
    s2.setMaxWeightKg(105.5); // Better

    deleteTriggeringPr(ScoreType.WEIGHT, List.of(s1, s2));

    assertFalse(s1.isPersonalRecord());
    assertTrue(s2.isPersonalRecord());
  }

  @Test
  @DisplayName("PR Calculation: ScoreType NONE short-circuits")
  void testPrCalculation_ScoreTypeNone() {
    wodProxy.setScoreType(ScoreType.NONE);
    when(scoreRepository.findById(99L)).thenReturn(Optional.of(score(99L, ScalingLevel.RX)));

    scoreService.deleteScore(99L);

    verify(scoreRepository, never()).findByWodIdAndUserId(any(), any());
  }

  @Test
  @DisplayName("PR Calculation: Empty list does nothing")
  void testPrCalculation_Empty() {
    deleteTriggeringPr(ScoreType.TIME, List.of());

    verify(scoreRepository, never()).saveAll(any());
  }

  // =========================================================================
  // ANALYTICS
  // =========================================================================

  private Score otherPr(long id, long athleteId) {
    Score s = Score.builder().id(id).wod(wodProxy).userId(athleteId).scaling(ScalingLevel.RX).build();
    s.setPersonalRecord(true);
    return s;
  }

  @Test
  @DisplayName("compareScore: ranks among other athletes' PRs (TIME, capped last)")
  void testCompareScore_Time() {
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime)); // 300 s
    Score faster = otherPr(1L, 1L);
    faster.setTimeSeconds(250);
    Score slower = otherPr(2L, 2L);
    slower.setTimeSeconds(350);
    Score capped = otherPr(3L, 3L);
    capped.setTimeCapped(true);
    capped.setReps(500);
    Score mine = otherPr(4L, userId); // the athlete's own PR is not a rival
    mine.setTimeSeconds(100);
    when(scoreRepository.findByWodIdAndScalingAndPersonalRecordTrue(1L, ScalingLevel.RX))
        .thenReturn(List.of(faster, slower, capped, mine));

    ScoreComparisonResponse response = scoreService.compareScore(50L);

    assertEquals(2L, response.rank());
    assertEquals(4L, response.totalScores());
    assertEquals(66.66, response.percentile(), 0.01);
  }

  @Test
  @DisplayName("compareScore: REPS compares total reps")
  void testCompareScore_Reps() {
    wodProxy.setScoreType(ScoreType.REPS);
    Score score = score(51L, ScalingLevel.RX);
    score.setReps(160);
    Score better = otherPr(1L, 1L);
    better.setReps(161);
    Score worse = otherPr(2L, 2L);
    worse.setReps(150);
    when(scoreRepository.findById(51L)).thenReturn(Optional.of(score));
    when(scoreRepository.findByWodIdAndScalingAndPersonalRecordTrue(1L, ScalingLevel.RX))
        .thenReturn(List.of(better, worse));

    assertEquals(2L, scoreService.compareScore(51L).rank());
  }

  @Test
  @DisplayName("compareScore: Single entry should handle division by zero safely")
  void testCompareScore_SingleEntry() {
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));
    when(scoreRepository.findByWodIdAndScalingAndPersonalRecordTrue(1L, ScalingLevel.RX))
        .thenReturn(List.of());

    ScoreComparisonResponse response = scoreService.compareScore(50L);

    assertEquals(1L, response.rank());
    assertEquals(1L, response.totalScores());
    assertEquals(100.0, response.percentile(), "Percentile for lone score should be 100%");
  }

  // =========================================================================
  // ROUNDS (EMOM) AND TIEBREAK
  // =========================================================================

  private ScoreRequest anyRequest(Long wodId) {
    return new ScoreRequest(
        null, LocalDate.now(), wodId, null, null, null, null, null, null, null, null, null, null,
        ScalingLevel.RX, false, null, null, null);
  }

  private Score saveThroughLog(Wod wod, Score entity) {
    ScoreRequest request = anyRequest(wod.getId());
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(wod.getId())).thenReturn(Optional.of(wod));
    when(scoreMapper.toEntity(request)).thenReturn(entity);
    lenient().when(scoreRepository.save(entity)).thenReturn(entity);
    lenient().when(scoreRepository.findByWodIdAndUserId(wod.getId(), userId)).thenReturn(List.of(entity));
    scoreService.logScore(request);
    return entity;
  }

  @Test
  @DisplayName("ROUNDS: rounds on the minute required, at most the EMOM rounds")
  void testRounds_Bounds() {
    Wod chelsea = Wod.builder().id(3L).scoreType(ScoreType.ROUNDS).emomRounds(30).build();

    Score ok = saveThroughLog(chelsea, Score.builder().rounds(24).scaling(ScalingLevel.RX).build());
    assertTrue(ok.isPersonalRecord());

    Score tooMany = Score.builder().rounds(31).scaling(ScalingLevel.RX).build();
    InvalidScoreException ex =
        assertThrows(InvalidScoreException.class, () -> saveThroughLog(chelsea, tooMany));
    assertEquals("error.score.rounds.max", ex.getMessageKey());

    Score missing = Score.builder().reps(10).scaling(ScalingLevel.RX).build();
    ex = assertThrows(InvalidScoreException.class, () -> saveThroughLog(chelsea, missing));
    assertEquals("error.score.value.required.ROUNDS", ex.getMessageKey());
  }

  @Test
  @DisplayName("Tiebreak: dropped when the WOD defines none, or when a TIME WOD is finished")
  void testTiebreak_Dropped() {
    Wod noTiebreak = Wod.builder().id(4L).scoreType(ScoreType.REPS).build();
    Score reps = saveThroughLog(
        noTiebreak, Score.builder().reps(120).tiebreakSeconds(300).scaling(ScalingLevel.RX).build());
    assertNull(reps.getTiebreakSeconds());

    Wod open = Wod.builder().id(5L).scoreType(ScoreType.TIME).tiebreakEn("Last full set").build();
    Score finished = saveThroughLog(
        open, Score.builder().timeSeconds(500).tiebreakSeconds(300).scaling(ScalingLevel.RX).build());
    assertNull(finished.getTiebreakSeconds(), "A finished WOD has no tiebreak");
  }

  @Test
  @DisplayName("Tiebreak: kept for a time-capped score and for an AMRAP of a WOD that has one")
  void testTiebreak_Kept() {
    Wod open =
        Wod.builder().id(5L).scoreType(ScoreType.TIME).timeCapSeconds(900).tiebreakFr("Dernière série").build();
    Score capped = saveThroughLog(
        open,
        Score.builder().timeCapped(true).reps(150).tiebreakSeconds(640).scaling(ScalingLevel.RX).build());
    assertEquals(640, capped.getTiebreakSeconds());
  }

  @Test
  @DisplayName("compareScore: equal reps ranked by tiebreak")
  void testCompareScore_Tiebreak() {
    Wod amrap = Wod.builder().id(6L).scoreType(ScoreType.REPS).tiebreakEn("Last set").build();
    Score mine = Score.builder().id(70L).wod(amrap).userId(userId).scaling(ScalingLevel.RX)
        .reps(200).tiebreakSeconds(600).build();
    Score fasterTb = otherPr(71L, 1L);
    fasterTb.setWod(amrap);
    fasterTb.setReps(200);
    fasterTb.setTiebreakSeconds(590);
    Score noTb = otherPr(72L, 2L);
    noTb.setWod(amrap);
    noTb.setReps(200);
    when(scoreRepository.findById(70L)).thenReturn(Optional.of(mine));
    when(scoreRepository.findByWodIdAndScalingAndPersonalRecordTrue(6L, ScalingLevel.RX))
        .thenReturn(List.of(fasterTb, noTb));

    assertEquals(2L, scoreService.compareScore(70L).rank());
  }

  @Test
  @DisplayName("REPS: rounds + reps entered on a fixed-round WOD are stored as total reps")
  void testReps_RoundsToTotal() {
    Wod cindy = Wod.builder().id(8L).scoreType(ScoreType.REPS).repsPerRound(30).build();
    Score entered = Score.builder().rounds(10).reps(12).scaling(ScalingLevel.RX).build();

    saveThroughLog(cindy, entered);

    assertEquals(312, entered.getReps());
    assertNull(entered.getRounds());
  }

  @Test
  @DisplayName("REPS: rounds on a WOD without a fixed round -> 400, total reps accepted")
  void testReps_RoundsWithoutRepsPerRound() {
    Wod ladder = Wod.builder().id(9L).scoreType(ScoreType.REPS).build();

    InvalidScoreException ex =
        assertThrows(
            InvalidScoreException.class,
            () -> saveThroughLog(ladder, Score.builder().rounds(8).scaling(ScalingLevel.RX).build()));
    assertEquals("error.score.rounds.unknown", ex.getMessageKey());

    Score total = saveThroughLog(ladder, Score.builder().reps(150).scaling(ScalingLevel.RX).build());
    assertEquals(150, total.getReps());
  }

  @Test
  @DisplayName("Gym: a gym WOD score takes the WOD's gym, a public WOD score the chosen gym")
  void testGymOfScore() {
    Wod gymWod = Wod.builder().id(20L).scoreType(ScoreType.TIME).gymId(100L).build();
    ScoreRequest otherGym =
        new ScoreRequest(
            null, LocalDate.now(), 20L, 5, 0, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, 300L);
    Score entity = Score.builder().timeSeconds(300).scaling(ScalingLevel.RX).build();
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(20L)).thenReturn(Optional.of(gymWod));
    when(scoreMapper.toEntity(otherGym)).thenReturn(entity);
    when(scoreRepository.save(entity)).thenReturn(entity);
    when(scoreRepository.findByWodIdAndUserId(20L, userId)).thenReturn(List.of(entity));

    scoreService.logScore(otherGym);
    assertEquals(100L, entity.getGymId(), "A gym WOD is always scored in its gym");

    Wod open = Wod.builder().id(21L).scoreType(ScoreType.TIME).isPublic(true).build();
    ScoreRequest inMyBox =
        new ScoreRequest(
            null, LocalDate.now(), 21L, 5, 0, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, 300L);
    Score openScore = Score.builder().timeSeconds(300).scaling(ScalingLevel.RX).build();
    when(wodRepository.findById(21L)).thenReturn(Optional.of(open));
    when(scoreMapper.toEntity(inMyBox)).thenReturn(openScore);
    when(scoreRepository.save(openScore)).thenReturn(openScore);
    when(scoreRepository.findByWodIdAndUserId(21L, userId)).thenReturn(List.of(openScore));

    scoreService.logScore(inMyBox);
    assertEquals(300L, openScore.getGymId());
  }

  @Test
  @DisplayName("getLeaderboard gym filter: each athlete ranked by their best score in those gyms")
  void testGetLeaderboard_Gym_BestScoreInGyms() {
    mockWodDetailHit(ScoreType.TIME);
    // Athlete 7: PR 230 s done elsewhere, 270 s in gym 300; only the latter is returned
    Score inMyBox = verified(1L, 7L, 270, ScalingLevel.RX);
    when(scoreRepository.findFilteredByWod(
            eq(1L), eq(true), eq(List.of(300L)), eq(false), isNull(), isNull(), eq(ScoreRepository.NO_SESSION)))
        .thenReturn(List.of(inMyBox));

    Slice<ScoreResponse> result =
        scoreService.getLeaderboard(
            1L, ScalingLevel.RX, List.of(300L), false, null, null, null, PageRequest.of(0, 20));

    assertEquals(1, result.getNumberOfElements());
    verify(scoreMapper).toResponse(inMyBox);
    verify(scoreRepository, never()).findLeaderboard(any(), any(), any(Pageable.class));
  }

  @Test
  @DisplayName("getLeaderboard of a WOD breaking ties by the WOD followed: the best score at that level, PR or not")
  void testGetLeaderboard_FollowedTiebreak_ReadsEveryScoreOfTheLevel() {
    WodResponse dto = mock(WodResponse.class);
    when(dto.scoreType()).thenReturn(ScoreType.TIME);
    lenient().when(dto.teamSize()).thenReturn(null);
    WodRulesDto rules = mock(WodRulesDto.class);
    when(rules.followsTiebreak()).thenReturn(true);
    when(rules.followsWodId()).thenReturn(2L);
    when(dto.rules()).thenReturn(rules);
    when(wodService.getWodDetail(1L)).thenReturn(dto);
    // Equal on the WOD; on the WOD followed athlete 7 (Scaled 200 s, not a PR: an RX score is) beats athlete 8 (300 s)
    Score tied8 = verified(1L, 8L, 400, ScalingLevel.SCALED);
    Score tied7 = verified(2L, 7L, 400, ScalingLevel.SCALED);
    // The Scaled leaderboard ranks the official version only (D141)
    tied8.setScaledOfficial(true);
    tied7.setScaledOfficial(true);
    when(scoreRepository.findFilteredByWod(eq(1L), eq(false), any(), eq(false), isNull(), isNull(), eq(ScoreRepository.NO_SESSION)))
        .thenReturn(List.of(tied8, tied7));
    when(wodRepository.findById(2L))
        .thenReturn(Optional.of(Wod.builder().id(2L).scoreType(ScoreType.TIME).build()));
    when(scoreRepository.findByWodIdAndScaling(2L, ScalingLevel.SCALED))
        .thenReturn(List.of(verified(3L, 8L, 300, ScalingLevel.SCALED), verified(4L, 7L, 200, ScalingLevel.SCALED)));

    scoreService.getLeaderboard(1L, ScalingLevel.SCALED, null, false, null, null, null, PageRequest.of(0, 20));

    var order = inOrder(scoreMapper);
    order.verify(scoreMapper).toResponse(tied7);
    order.verify(scoreMapper).toResponse(tied8);
  }

  private Score verified(long id, long athlete, int seconds, ScalingLevel scaling) {
    return Score.builder()
        .id(id)
        .userId(athlete)
        .timeSeconds(seconds)
        .scaling(scaling)
        .timeCapped(false)
        .build();
  }

  @Test
  @DisplayName("getLeaderboard verifiedOnly: each athlete ranked by their best verified score")
  void testGetLeaderboard_VerifiedOnly_BestVerifiedPerAthlete() {
    mockWodDetailHit(ScoreType.TIME);
    // Athlete 7: two verified RX scores, the best one (290 s) counts, whatever the PR flag says
    Score slow7 = verified(1L, 7L, 320, ScalingLevel.RX);
    Score best7 = verified(2L, 7L, 290, ScalingLevel.RX);
    // Athlete 8: verified RX 300 s
    Score only8 = verified(3L, 8L, 300, ScalingLevel.RX);
    // Athlete 9: only a free Scaled score (never ranked, D141), however fast
    Score rx9 = verified(4L, 9L, 250, ScalingLevel.SCALED);
    Score elite9 = verified(5L, 9L, 200, ScalingLevel.SCALED);
    when(scoreRepository.findFilteredByWod(
            eq(1L), eq(true), eq(List.of(300L)), eq(true), isNull(), isNull(), eq(ScoreRepository.NO_SESSION)))
        .thenReturn(List.of(slow7, only8, best7, rx9, elite9));

    Slice<ScoreResponse> result =
        scoreService.getLeaderboard(
            1L, ScalingLevel.RX, List.of(300L), true, null, null, null, PageRequest.of(0, 20));

    assertEquals(2, result.getNumberOfElements());
    assertFalse(result.hasNext());
    var order = inOrder(scoreMapper);
    order.verify(scoreMapper).toResponse(best7);
    order.verify(scoreMapper).toResponse(only8);
    verify(scoreMapper, never()).toResponse(slow7);
    verify(scoreRepository, never()).findLeaderboard(any(), any(), any(Pageable.class));
  }

  @Test
  @DisplayName("getLeaderboard verifiedOnly: paginated in memory")
  void testGetLeaderboard_VerifiedOnly_Pagination() {
    mockWodDetailHit(ScoreType.TIME);
    Score first = verified(1L, 7L, 290, ScalingLevel.RX);
    Score second = verified(2L, 8L, 300, ScalingLevel.RX);
    Score third = verified(3L, 9L, 310, ScalingLevel.RX);
    when(scoreRepository.findFilteredByWod(eq(1L), eq(false), any(), eq(true), isNull(), isNull(), eq(ScoreRepository.NO_SESSION)))
        .thenReturn(List.of(third, first, second));

    Slice<ScoreResponse> page0 =
        scoreService.getLeaderboard(1L, ScalingLevel.RX, null, true, null, null, null, PageRequest.of(0, 2));
    Slice<ScoreResponse> page1 =
        scoreService.getLeaderboard(1L, ScalingLevel.RX, null, true, null, null, null, PageRequest.of(1, 2));

    assertEquals(2, page0.getNumberOfElements());
    assertTrue(page0.hasNext());
    assertEquals(1, page1.getNumberOfElements());
    assertFalse(page1.hasNext());
    verify(scoreMapper, times(1)).toResponse(third);
  }

  @Test
  @DisplayName("logScore: a score logged by staff for an athlete on a competition WOD is verified")
  void testLogScore_CompetitionStaffForAthlete_Verified() {
    Long coachId = 2L;
    Long athleteId = 99L;
    Wod competition =
        Wod.builder().id(1L).gymId(100L).competition(true).scoreType(ScoreType.TIME).build();
    ScoreRequest request =
        new ScoreRequest(
            athleteId, LocalDate.now(), 1L, 5, 0, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null);
    Score entity = Score.builder().timeSeconds(300).scaling(ScalingLevel.RX).build();
    when(securityService.getCurrentUserId()).thenReturn(coachId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(competition));
    when(scoreMapper.toEntity(request)).thenReturn(entity);
    when(scoreRepository.save(entity)).thenReturn(entity);
    when(scoreRepository.findByWodIdAndUserId(1L, athleteId)).thenReturn(List.of(entity));

    scoreService.logScore(request);

    assertEquals(athleteId, entity.getUserId());
    assertEquals(coachId, entity.getLoggedBy());
    assertEquals(coachId, entity.getVerifiedBy());
    assertTrue(entity.isVerified());
  }

  @Test
  @DisplayName("logScore: own score copies the logger's division and classifies older scores")
  void testLogScore_CopiesOwnDivision() {
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(securityService.getCurrentUserDivision()).thenReturn(Division.WOMEN);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(requestTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.save(scoreEntityTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(scoreEntityTime));

    scoreService.logScore(requestTime);

    assertEquals(Division.WOMEN, scoreEntityTime.getDivision());
    verify(scoreRepository).assignDivisionToUnclassified(userId, Division.WOMEN);
    verifyNoInteractions(antaresClient);
  }

  @Test
  @DisplayName("logScore: without a division, nothing is classified")
  void testLogScore_NoDivision() {
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(requestTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.save(scoreEntityTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(scoreEntityTime));

    scoreService.logScore(requestTime);

    assertNull(scoreEntityTime.getDivision());
    verify(scoreRepository, never()).assignDivisionToUnclassified(any(), any());
  }

  @Test
  @DisplayName("logScore: a judge logging for an athlete copies the athlete's division, not theirs")
  void testLogScore_StaffUsesAthleteDivision() {
    Long coachId = 2L;
    Long athleteId = 99L;
    Wod competition =
        Wod.builder().id(1L).gymId(100L).competition(true).scoreType(ScoreType.TIME).build();
    ScoreRequest request =
        new ScoreRequest(
            athleteId, LocalDate.now(), 1L, 5, 0, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null);
    Score entity = Score.builder().timeSeconds(300).scaling(ScalingLevel.RX).build();
    when(securityService.getCurrentUserId()).thenReturn(coachId);
    when(antaresClient.getAthleteFacts(athleteId)).thenReturn(new AthleteFacts(Division.MEN, null));
    when(wodRepository.findById(1L)).thenReturn(Optional.of(competition));
    when(scoreMapper.toEntity(request)).thenReturn(entity);
    when(scoreRepository.save(entity)).thenReturn(entity);
    when(scoreRepository.findByWodIdAndUserId(1L, athleteId)).thenReturn(List.of(entity));

    scoreService.logScore(request);

    assertEquals(Division.MEN, entity.getDivision());
    verify(securityService, never()).getCurrentUserDivision();
    verify(scoreRepository).assignDivisionToUnclassified(athleteId, Division.MEN);
  }

  @Test
  @DisplayName("logScore: Antares unreachable for the athlete's division -> 503, nothing saved")
  void testLogScore_StaffDivisionUnavailable() {
    Long athleteId = 99L;
    Wod competition =
        Wod.builder().id(1L).gymId(100L).competition(true).scoreType(ScoreType.TIME).build();
    ScoreRequest request =
        new ScoreRequest(
            athleteId, LocalDate.now(), 1L, 5, 0, null, null, null, null, null, null, null, null,
            ScalingLevel.RX, false, null, null, null);
    when(securityService.getCurrentUserId()).thenReturn(2L);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(competition));
    when(scoreMapper.toEntity(request)).thenReturn(Score.builder().build());
    when(antaresClient.getAthleteFacts(athleteId))
        .thenThrow(new AntaresUnavailableException("down", null));

    assertThrows(AntaresUnavailableException.class, () -> scoreService.logScore(request));
    verify(scoreRepository, never()).save(any());
  }

  @Test
  @DisplayName("getLeaderboard division: only the scores logged in that division, best per athlete")
  void testGetLeaderboard_Division() {
    mockWodDetailHit(ScoreType.TIME);
    Score women = verified(1L, 7L, 290, ScalingLevel.RX);
    when(scoreRepository.findFilteredByWod(
            eq(1L), eq(false), any(), eq(false), eq(Division.WOMEN), isNull(), eq(ScoreRepository.NO_SESSION)))
        .thenReturn(List.of(women));

    Slice<ScoreResponse> result =
        scoreService.getLeaderboard(
            1L, ScalingLevel.RX, null, false, Division.WOMEN, null, null, PageRequest.of(0, 20));

    assertEquals(1, result.getNumberOfElements());
    verify(scoreRepository, never()).findLeaderboard(any(), any(), any(Pageable.class));
  }

  @Test
  @DisplayName("logScore: an athlete's own score on a competition WOD waits for verification")
  void testLogScore_CompetitionSelf_NotVerified() {
    wodProxy.setCompetition(true);
    wodProxy.setGymId(100L);
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(wodRepository.findById(1L)).thenReturn(Optional.of(wodProxy));
    when(scoreMapper.toEntity(requestTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.save(scoreEntityTime)).thenReturn(scoreEntityTime);
    when(scoreRepository.findByWodIdAndUserId(1L, userId)).thenReturn(List.of(scoreEntityTime));

    scoreService.logScore(requestTime);

    assertEquals(userId, scoreEntityTime.getLoggedBy());
    assertFalse(scoreEntityTime.isVerified());
  }

  @Test
  @DisplayName("setVerified: verifies then withdraws the verification of a competition score")
  void testSetVerified() {
    wodProxy.setCompetition(true);
    scoreEntityTime.setVerificationRequested(true);
    when(securityService.getCurrentUserId()).thenReturn(2L);
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));
    when(scoreRepository.save(scoreEntityTime)).thenReturn(scoreEntityTime);

    scoreService.setVerified(50L, true);
    assertEquals(2L, scoreEntityTime.getVerifiedBy());
    assertNotNull(scoreEntityTime.getVerifiedAt());

    scoreService.setVerified(50L, false);
    assertNull(scoreEntityTime.getVerifiedBy());
    assertFalse(scoreEntityTime.isVerified());
  }

  @Test
  @DisplayName("setVerified: only competition scores can be verified (400)")
  void testSetVerified_NotCompetition() {
    when(scoreRepository.findById(50L)).thenReturn(Optional.of(scoreEntityTime));

    assertThrows(InvalidScoreException.class, () -> scoreService.setVerified(50L, true));
    verify(scoreRepository, never()).save(any());
  }

  @Test
  @DisplayName("getLeaderboard session filter: only the scores of the session's journals")
  void testGetLeaderboard_SessionFilter() {
    mockWodDetailHit(ScoreType.TIME);
    Score inSession = verified(1L, 7L, 270, ScalingLevel.RX);
    when(scoreRepository.findFilteredByWod(eq(1L), eq(false), any(), eq(false), isNull(), isNull(), eq(42L)))
        .thenReturn(List.of(inSession));

    Slice<ScoreResponse> result =
        scoreService.getLeaderboard(
            1L, ScalingLevel.RX, null, false, null, null, 42L, PageRequest.of(0, 20));

    assertEquals(1, result.getNumberOfElements());
    verify(scoreRepository, never()).findLeaderboard(any(), any(), any(Pageable.class));
  }

  @Test
  @DisplayName("getMyScores in a session: only the scores of the user's journal of that session")
  void testGetMyScores_InSession() {
    when(securityService.getCurrentUserId()).thenReturn(userId);
    when(scoreRepository.findByUserIdAndWodIdInSession(eq(userId), eq(1L), eq(42L), any(Pageable.class)))
        .thenReturn(Page.empty());

    scoreService.getMyScores(1L, 42L, PageRequest.of(0, 20));

    verify(scoreRepository, never()).findByUserIdAndWodId(any(), any(), any(Pageable.class));
  }
}
