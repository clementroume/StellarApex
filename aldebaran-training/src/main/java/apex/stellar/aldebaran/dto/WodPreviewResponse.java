package apex.stellar.aldebaran.dto;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The editor's preview: the WOD as it would be saved, and the points to check (never blocking).
 *
 * @param wod The WOD as it reads, without id.
 * @param advisories The points to check, empty when none.
 * @param benchmark The public WOD it reads as (A12), null when none.
 */
public record WodPreviewResponse(
    WodResponse wod, List<WodAdvisory> advisories, @Nullable WodBenchmark benchmark) {}
