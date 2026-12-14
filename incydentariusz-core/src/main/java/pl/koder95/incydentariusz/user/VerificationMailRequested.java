package pl.koder95.incydentariusz.user;

/**
 * Trzeba wysłać link potwierdzający adres. Zdarzenie żyje tylko w pamięci, więc może nieść link z
 * jawnym tokenem.
 */
record VerificationMailRequested(String email, String displayName, String link) {}
