package apex.stellar.aldebaran.service;

import apex.stellar.aldebaran.dto.WodBenchmark;
import apex.stellar.sol.problem.ResourceNotFoundException;
import apex.stellar.aldebaran.model.entities.Wod;
import apex.stellar.aldebaran.repository.WodRepository;
import apex.stellar.aldebaran.service.WodSignature.Signature;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recognizes the public WOD a WOD reads as (A12, D320): « C'est Fran ». Its scores stay on its own
 * WOD (copies rule). The public WODs are indexed in memory by skeleton ({@link WodSignature}), built
 * on first use and dropped after a public WOD is written; the catalog migrations run before any use.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BenchmarkService {

  private final WodRepository wodRepository;
  private final TransactionTemplate transactionTemplate;

  private volatile Map<String, List<Candidate>> index;

  /** Bumped by every invalidation: an index built across one is never kept. */
  private final AtomicLong generation = new AtomicLong();

  /** A public WOD of the index. */
  private record Candidate(Long id, String title, Signature signature) {}

  /**
   * The public WOD a WOD reads as.
   *
   * @param wod The WOD, with its lines (saved or only built, for the preview).
   * @return The oldest public WOD with the same signature, none for a public WOD.
   */
  public Optional<WodBenchmark> of(Wod wod) {
    if (wod.isPublic()) {
      return Optional.empty();
    }
    Signature signature = WodSignature.of(wod);
    return index().getOrDefault(signature.skeleton(), List.of()).stream()
        .filter(c -> !Objects.equals(c.id(), wod.getId()))
        .filter(c -> c.signature().matches(signature))
        .findFirst()
        .map(c -> new WodBenchmark(c.id(), c.title()));
  }

  /**
   * The public WOD a saved WOD reads as.
   *
   * @param wodId The WOD.
   * @return The benchmark, empty when none.
   * @throws ResourceNotFoundException if the WOD does not exist.
   */
  public Optional<WodBenchmark> of(Long wodId) {
    return transactionTemplate.execute(
        status ->
            of(
                wodRepository
                    .findByIdWithMovements(wodId)
                    .orElseThrow(
                        () -> new ResourceNotFoundException("error.wod.not.found", wodId))));
  }

  /** Drops the index once the current transaction commits (a public WOD was written). */
  public void invalidateAfterCommit() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              invalidate();
            }
          });
    } else {
      invalidate();
    }
  }

  private void invalidate() {
    generation.incrementAndGet();
    index = null;
  }

  private Map<String, List<Candidate>> index() {
    Map<String, List<Candidate>> current = index;
    if (current != null) {
      return current;
    }
    synchronized (this) {
      if (index == null) {
        long start = System.nanoTime();
        long built0 = generation.get();
        Map<String, List<Candidate>> built = new HashMap<>();
        transactionTemplate.executeWithoutResult(
            status -> {
              for (Wod wod : wodRepository.findPublicForBenchmarks()) {
                Signature s = WodSignature.of(wod);
                built
                    .computeIfAbsent(s.skeleton(), k -> new ArrayList<>())
                    .add(new Candidate(wod.getId(), wod.getTitle(), s));
              }
            });
        log.info(
            "Benchmark index: {} public WODs in {} ms",
            built.values().stream().mapToInt(List::size).sum(),
            (System.nanoTime() - start) / 1_000_000);
        if (generation.get() != built0) {
          return built; // a public WOD was written meanwhile: used once, built again next time
        }
        index = built;
      }
      return index;
    }
  }
}
