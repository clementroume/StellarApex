package apex.stellar.aldebaran.dto;

import java.util.List;
import java.util.Map;

/**
 * DTO representing reference data used to organize and group movements.
 *
 * <p>Encapsulates mappings for categorizing related elements into groups.
 */
public record MovementReferenceData(
    // --- Modalities and Catégories ---
    Map<String, List<String>> categoryGroups,
    // --- Equipment
    Map<String, List<String>> equipmentGroups,
    // --- Techniques ---
    Map<String, List<String>> techniqueGroups,
    // --- Technique types a line can only hold one value of ---
    List<List<String>> exclusiveTechniqueSets,
    // --- Role of each equipment on a line (one load, one apparatus, one machine; lot E, 5 ter) ---
    Map<String, String> equipmentSlots,
    // --- Loads a technique needs (load positions, swings, two implements) ---
    Map<String, List<String>> techniqueLoads,
    // --- Loads a technique accepts when the line holds one (one arm: bells; weighted: none; 5 quater) ---
    Map<String, List<String>> techniqueLoadLimits,
    // --- Equipment a technique cannot be done with (hand release on rings...; 5 quater) ---
    Map<String, List<String>> techniqueExcludedEquipment,
    // --- Families whose bars and dumbbells are obstacles, never a load (burpees; 5 quinquies) ---
    List<String> obstacleCategories,
    // --- Height kinds that need a value on the line: BOX -> BOX, DEFICIT -> DEFICIT... (5 quinquies) ---
    Map<String, String> heightConditions) {}
