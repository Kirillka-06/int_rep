package ru.kiryu.demo.objects.state;

import java.time.LocalDateTime;

/**
 * Состояние повторения одной карты. У каждого алгоритма свой набор полей,
 * поэтому интерфейс закрытый (sealed): допустимы только перечисленные реализации.
 * Общим оставлено то, что нужно вне алгоритма: расписанию и запросам к хранилищу.
 */
public sealed interface CardReviewState permits SM2State, FSRSState {

    /** Когда карту нужно повторить в следующий раз. */
    LocalDateTime due();

    /** Когда карту повторяли в последний раз; {@code null}, если ещё ни разу. */
    LocalDateTime lastReview();
}
