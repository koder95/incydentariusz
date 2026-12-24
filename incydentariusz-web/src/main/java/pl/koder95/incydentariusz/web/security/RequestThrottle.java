package pl.koder95.incydentariusz.web.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ogranicza liczbę zdarzeń (np. nieudanych logowań) na klucz w przesuwanym oknie czasu. Stan jest w
 * pamięci jednej instancji aplikacji i znika po restarcie.
 */
class RequestThrottle {

  /** Górna granica liczby śledzonych kluczy; po jej przekroczeniu usuwane są wygasłe wpisy. */
  private static final int MAX_KEYS = 10_000;

  private final int limit;
  private final Duration window;
  private final Clock clock;
  private final Map<String, Deque<Instant>> events = new ConcurrentHashMap<>();

  RequestThrottle(int limit, Duration window, Clock clock) {
    this.limit = limit;
    this.window = window;
    this.clock = clock;
  }

  /** Czy klucz wyczerpał limit w bieżącym oknie. */
  boolean isBlocked(String key) {
    Deque<Instant> recent = events.get(key);
    if (recent == null) {
      return false;
    }
    synchronized (recent) {
      prune(recent);
      return recent.size() >= limit;
    }
  }

  /** Zapisuje zdarzenie dla klucza. */
  void record(String key) {
    if (events.size() > MAX_KEYS) {
      events.values().removeIf(this::pruneAndCheckEmpty);
    }
    Deque<Instant> recent = events.computeIfAbsent(key, k -> new ArrayDeque<>());
    synchronized (recent) {
      prune(recent);
      recent.addLast(clock.instant());
    }
  }

  /**
   * Zapisuje zdarzenie, jeśli limit na to pozwala. Sprawdzenie i zapis są jedną operacją, więc
   * równoczesne żądania nie przekroczą limitu.
   *
   * @return czy zdarzenie mieści się w limicie
   */
  boolean tryRecord(String key) {
    if (events.size() > MAX_KEYS) {
      events.values().removeIf(this::pruneAndCheckEmpty);
    }
    Deque<Instant> recent = events.computeIfAbsent(key, k -> new ArrayDeque<>());
    synchronized (recent) {
      prune(recent);
      if (recent.size() >= limit) {
        return false;
      }
      recent.addLast(clock.instant());
      return true;
    }
  }

  /** Zapomina zdarzenia klucza (np. po udanym logowaniu). */
  void reset(String key) {
    events.remove(key);
  }

  private boolean pruneAndCheckEmpty(Deque<Instant> recent) {
    synchronized (recent) {
      prune(recent);
      return recent.isEmpty();
    }
  }

  private void prune(Deque<Instant> recent) {
    Instant oldest = clock.instant().minus(window);
    while (!recent.isEmpty() && recent.peekFirst().isBefore(oldest)) {
      recent.removeFirst();
    }
  }
}
