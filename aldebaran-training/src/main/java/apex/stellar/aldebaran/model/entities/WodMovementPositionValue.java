package apex.stellar.aldebaran.model.entities;

import apex.stellar.aldebaran.model.enums.PositionField;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/** A value of a WOD line that changes with the place in the relay (lot E, D198): load ladders in relay. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "wod_movement_position_values")
public class WodMovementPositionValue {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "wod_movement_id", nullable = false)
  @ToString.Exclude
  private WodMovement wodMovement;

  @Column(name = "position", nullable = false)
  private Integer position;

  @Enumerated(EnumType.STRING)
  @Column(name = "field", nullable = false, length = 20)
  private PositionField field;

  @Column(name = "value", nullable = false)
  private Double value;

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    return o instanceof WodMovementPositionValue other && id != null && id.equals(other.id);
  }

  @Override
  public int hashCode() {
    return getClass().hashCode();
  }
}
