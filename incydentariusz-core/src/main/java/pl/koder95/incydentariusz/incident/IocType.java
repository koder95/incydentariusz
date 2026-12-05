package pl.koder95.incydentariusz.incident;

/** Rodzaj wskaźnika kompromitacji (IoC). */
public enum IocType {
  IP,
  DOMAIN,
  URL,
  HASH_SHA256,
  EMAIL,
  FILE,
  OTHER
}
