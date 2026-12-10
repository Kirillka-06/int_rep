package ru.kiryu.demo.objects.state;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Состояние алгоритма SM-2.
 *
 * @param easeFactor  «лёгкость» карты (не меньше 1.3)
 * @param intervalDays текущий интервал в днях
 * @param repetitions сколько раз подряд карту вспомнили
 */
public record SM2State(
        LocalDateTime due,
        LocalDateTime lastReview,
        double easeFactor,
        int intervalDays,
        int repetitions) implements CardReviewState {

    public SM2State {
        Objects.requireNonNull(due, "due");
    }
}
