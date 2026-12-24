package pl.koder95.incydentariusz.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RequestThrottleTest {

  private final AtomicReference<Instant> now = new AtomicReference<>(Instant.EPOCH);
  private final Clock clock =
      new Clock() {
        @Override
        public ZoneOffset getZone() {
          return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
          return this;
        }

        @Override
        public Instant instant() {
          return now.get();
        }
      };
  private final RequestThrottle throttle = new RequestThrottle(3, Duration.ofMinutes(15), clock);

  @Test
  void blocksAfterLimitUntilWindowPasses() {
    for (int i = 0; i < 3; i++) {
      assertThat(throttle.isBlocked("a")).isFalse();
      throttle.record("a");
    }
    assertThat(throttle.isBlocked("a")).isTrue();
    assertThat(throttle.isBlocked("b")).isFalse();

    now.set(Instant.EPOCH.plus(Duration.ofMinutes(16)));
    assertThat(throttle.isBlocked("a")).isFalse();
  }

  @Test
  void refusedAttemptsAreNotRecorded() {
    for (int i = 0; i < 3; i++) {
      assertThat(throttle.tryRecord("a")).isTrue();
    }
    now.set(Instant.EPOCH.plus(Duration.ofMinutes(10)));
    assertThat(throttle.tryRecord("a")).isFalse();
    now.set(Instant.EPOCH.plus(Duration.ofMinutes(16)));
    assertThat(throttle.tryRecord("a")).isTrue();
  }

  @Test
  void resetForgetsFailures() {
    throttle.record("a");
    throttle.record("a");
    throttle.record("a");
    throttle.reset("a");
    assertThat(throttle.isBlocked("a")).isFalse();
  }
}
