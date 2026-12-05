package apex.stellar.aldebaran.dto;

import apex.stellar.aldebaran.model.entities.Wod.ScoreType;
import apex.stellar.aldebaran.model.entities.Wod.WodStructure;
import apex.stellar.aldebaran.model.entities.Wod.WodType;
import apex.stellar.aldebaran.model.enums.FormatField;
import apex.stellar.aldebaran.model.enums.LineLoad;
import apex.stellar.aldebaran.model.enums.LineQuantity;
import apex.stellar.aldebaran.model.enums.LineReps;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What makes sense in a WOD format (category and sub-category, lot E phase 5 bis): checked by
 * Aldebaran on every write (400) and sent to Sirius so the editor shows only these fields.
 *
 * @param structure The sub-category.
 * @param wodType Its format.
 * @param scoreTypes The score types allowed, the default first.
 * @param requiredFields Structure fields the WOD must fill.
 * @param allowedFields Structure fields the WOD may fill (required ones included).
 * @param lineReps Where the reps of a line come from.
 * @param quantities What a line may ask.
 * @param loads How a line may prescribe its load (empty: no load, e.g. the result of an N RM).
 * @param team Whether a team may do it.
 * @param segments Whether buy-in / cash-out lines are allowed.
 * @param carriedLoad Whether a vest / backpack may be worn.
 * @param blocks Whether the WOD may have blocks.
 * @param cutoff Whether a line may have a cut-off.
 * @param minLines Fewest lines.
 * @param maxLines Most lines, or null.
 */
public record FormatProfile(
    WodStructure structure,
    WodType wodType,
    List<ScoreType> scoreTypes,
    Set<FormatField> requiredFields,
    Set<FormatField> allowedFields,
    LineReps lineReps,
    Set<LineQuantity> quantities,
    Set<LineLoad> loads,
    boolean team,
    boolean segments,
    boolean carriedLoad,
    boolean blocks,
    boolean cutoff,
    int minLines,
    @Nullable Integer maxLines) {}
