package apex.stellar.aldebaran.dto;

import java.util.List;
import java.util.Map;

/** DTO containing structural reference data for WOD creation forms. */
public record WodReferenceData(
    // --- Wod Formats and Categories ---
    List<String> wodTypes,
    // Sub-categories of each format
    Map<String, List<String>> structures,
    List<String> categories,
    // --- Score Types ---
    List<String> scoreTypes,
    // --- Units ---
    Map<String, List<String>> unitGroups,
    // --- Real sizes of the weighted implements (D155) ---
    ImplementSizes implementSizes,
    // --- What makes sense in each format, keyed FOR_TIME:ROUNDS (lot E, phase 5 bis) ---
    Map<String, FormatProfile> formatProfiles,
    // --- Whether the current user may make a new WOD public (admin only) ---
    boolean canPublish) {}
