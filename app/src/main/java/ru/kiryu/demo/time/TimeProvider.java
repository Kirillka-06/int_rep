package ru.kiryu.demo.time;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Управляемые часы программы: реальное время плюс смещение, которое пользователь
 * может менять из меню. Нигде в коде не вызывайте {@code LocalDateTime.now()} напрямую.
 */
public class TimeProvider {

    private final Clock clock;
    private Duration offset = Duration.ZERO;

    public TimeProvider() {
        this(Clock.systemDefaultZone());
    }

    /** Конструктор для тестов: можно подставить фиксированные часы. */
    public TimeProvider(Clock clock) {
        this.clock = clock;
    }

    /** Текущее время программы с точностью до секунды. */
    public LocalDateTime now() {
        return realNow().plus(offset);
    }

    /** Делает так, чтобы «сейчас» в программе было равно указанному моменту (дальше время идёт как обычно). */
    public void setNow(LocalDateTime target) {
        offset = Duration.between(realNow(), target);
    }

    /** Возвращает реальное время. */
    public void reset() {
        offset = Duration.ZERO;
    }

    public Duration offset() {
        return offset;
    }

    public void setOffset(Duration newOffset) {
        offset = newOffset;
    }

    private LocalDateTime realNow() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}
