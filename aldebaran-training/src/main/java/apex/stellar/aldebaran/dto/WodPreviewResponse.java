package apex.stellar.aldebaran.dto;

import java.util.List;

/**
 * The editor's preview: the WOD as it would be saved, and the points to check (never blocking).
 *
 * @param wod The WOD as it reads, without id.
 * @param advisories The points to check, empty when none.
 */
public record WodPreviewResponse(WodResponse wod, List<WodAdvisory> advisories) {}
