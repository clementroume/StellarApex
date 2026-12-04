package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.enums.LineQuantity;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Stores line quantities as space-separated names, in the order written (the first is the usual one). */
@Converter
public class LineQuantityListConverter implements AttributeConverter<List<LineQuantity>, String> {

  @Override
  public String convertToDatabaseColumn(List<LineQuantity> values) {
    return values == null ? "" : values.stream().map(Enum::name).collect(Collectors.joining(" "));
  }

  @Override
  public List<LineQuantity> convertToEntityAttribute(String column) {
    List<LineQuantity> quantities = new ArrayList<>();
    if (column != null && !column.isBlank()) {
      Arrays.stream(column.trim().split("\\s+")).map(LineQuantity::valueOf).forEach(quantities::add);
    }
    return quantities;
  }
}
