package ru.kiryu.demo.repetitionmodel;

import ru.kiryu.demo.objects.state.CardReviewState;

import java.time.LocalDateTime;

/**
 * Алгоритм интервального повторения. Работает только с состоянием карты,
 * ничего не знает ни о хранилище, ни об интерфейсе.
 */
public interface RepetitionModel {

    /** Короткое имя модели, оно же хранится в настройках ("SM2", "FSRS"). */
    String name();

    /** Состояние только что созданной карты. */
    CardReviewState initialState(LocalDateTime now);

    /** Новое состояние после ответа. Старое состояние не изменяется. */
    CardReviewState review(CardReviewState current, Rating rating, LocalDateTime now);

    /**
     * Приводит состояние к типу этой модели (нужно при переключении алгоритма).
     * Если состояние уже нужного типа, возвращает его как есть, поэтому операцию можно повторять.
     * Время следующего повторения ({@code due}) сохраняется.
     */
    CardReviewState convert(CardReviewState from, LocalDateTime now);
}
