package apex.stellar.rigel.model.enums;

/** Limit of a plan (D294). */
public enum PlanKind {
  /** No limit. */
  UNLIMITED,
  /** N classes per week, Monday to Sunday in the box's zone. */
  WEEKLY,
  /** N classes per calendar month. */
  MONTHLY,
  /** N classes over the days the plan is given for. */
  PACK
}
