package ru.kiryu.demo.objects.state;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Состояние алгоритма FSRS (пока без логики: поля зарезервированы под будущую реализацию).
 *
 * @param stability  стабильность памяти (в днях)
 * @param difficulty сложность карты (1..10)
 * @param lapses     сколько раз карту забывали
 */
public record FSRSState(
        LocalDateTime due,
        LocalDateTime lastReview,
        double stability,
        double difficulty,
        int lapses) implements CardReviewState {

    public FSRSState {
        Objects.requireNonNull(due, "due");
    }
}
