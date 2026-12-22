package pl.koder95.incydentariusz.common;

/** Tryb pracy instancji (R-FED-1). */
public enum InstanceMode {
  /** Centralny rejestr: rozstrzyga o powiązaniach incydentów z organizacjami. */
  CENTRAL,

  /** Informator: prowadzi incydenty przypisanych organizacji. */
  INFORMANT
}
