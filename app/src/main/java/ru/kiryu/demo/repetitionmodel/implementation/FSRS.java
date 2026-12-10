package ru.kiryu.demo.repetitionmodel.implementation;

import ru.kiryu.demo.objects.state.CardReviewState;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;

import java.time.LocalDateTime;

/** Заглушка под будущую реализацию алгоритма FSRS. */
public class FSRS implements RepetitionModel {

    public static final String NAME = "FSRS";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public CardReviewState initialState(LocalDateTime now) {
        throw notImplemented();
    }

    @Override
    public CardReviewState review(CardReviewState current, Rating rating, LocalDateTime now) {
        throw notImplemented();
    }

    @Override
    public CardReviewState convert(CardReviewState from, LocalDateTime now) {
        throw notImplemented();
    }

    private static UnsupportedOperationException notImplemented() {
        return new UnsupportedOperationException("FSRS ещё не реализован");
    }
}
