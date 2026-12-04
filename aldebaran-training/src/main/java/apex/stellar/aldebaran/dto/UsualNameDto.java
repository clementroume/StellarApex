package apex.stellar.aldebaran.dto;

import apex.stellar.aldebaran.model.entities.PerSet;
import apex.stellar.aldebaran.model.enums.Category.Modality;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.enums.MovementPattern;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A usual name of a movement: techniques and equipment, nothing of its own. A technique of a
 * chain's component is written {@code 1:POWER}.
 *
 * @param nameEn English name.
 * @param nameFr French name, null when identical.
 * @param searchTerms Extra terms of the search box.
 * @param techniques Techniques the name stands for.
 * @param equipment Equipment the name stands for.
 * @param descriptionEn English description, or null.
 * @param descriptionFr French description, or null.
 * @param videoUrl Demonstration video, or null.
 * @param perSet Value of one set of this variant, null values = the movement's (D126).
 * @param modality Modality of this variant, or null = the movement's family (D127).
 * @param patterns Movement patterns of this variant, empty = the movement's (D177).
 */
public record UsualNameDto(
    @NotBlank @Size(max = 80) String nameEn,
    @Size(max = 80) String nameFr,
    @Size(max = 255) String searchTerms,
    Set<String> techniques,
    Set<String> equipment,
    @Size(max = 4000) String descriptionEn,
    @Size(max = 4000) String descriptionFr,
    @Size(max = 512) String videoUrl,
    @Valid PerSet perSet,
    Modality modality,
    Set<MovementPattern> patterns,
    List<LineQuantity> quantities) {

  /** Null patterns or quantities read as none (the movement's). */
  public UsualNameDto {
    patterns = patterns != null ? patterns : EnumSet.noneOf(MovementPattern.class);
    quantities = quantities != null ? quantities : List.of();
  }
}
