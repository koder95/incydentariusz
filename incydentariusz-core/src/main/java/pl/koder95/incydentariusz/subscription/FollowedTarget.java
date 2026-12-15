package pl.koder95.incydentariusz.subscription;

/**
 * Subskrypcja z opisem celu do wyświetlenia.
 *
 * @param subscription subskrypcja
 * @param name nazwa celu (organizacja, projekt, grupa, tytuł incydentu); dla usuniętego celu opis
 *     zastępczy
 * @param path ścieżka strony celu, np. {@code /orgs/acme}; {@code null}, gdy celu już nie ma
 */
public record FollowedTarget(Subscription subscription, String name, String path) {}
