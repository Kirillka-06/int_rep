package ru.kiryu.demo.repetitionmodel.implementation;

import ru.kiryu.demo.objects.state.CardReviewState;
import ru.kiryu.demo.objects.state.FSRSState;
import ru.kiryu.demo.objects.state.SM2State;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Алгоритм SM-2.
 * <p>
 * Оценки соответствуют качеству ответа: AGAIN = 1, HARD = 3, GOOD = 4, EASY = 5.
 * При качестве ниже 3 повторения начинаются заново: карта вернётся через 10 минут,
 * следующие успешные ответы дадут интервалы 1 и 6 дней. EF при провале немного снижается.
 * Интервал отсчитывается от момента ответа, а не от запланированной даты.
 */
public class SM2 implements RepetitionModel {

    public static final String NAME = "SM2";

    private static final double START_EASE = 2.5;
    private static final double MIN_EASE = 1.3;
    private static final double MAX_CONVERTED_EASE = 2.9;
    private static final double LAPSE_EASE_PENALTY = 0.2;
    private static final Duration RELEARN_DELAY = Duration.ofMinutes(10);

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public CardReviewState initialState(LocalDateTime now) {
        return new SM2State(now, null, START_EASE, 0, 0);
    }

    @Override
    public CardReviewState review(CardReviewState current, Rating rating, LocalDateTime now) {
        SM2State s = toSm2(current);
        int quality = quality(rating);

        if (quality < 3) {
            double ease = round2(Math.max(MIN_EASE, s.easeFactor() - LAPSE_EASE_PENALTY));
            return new SM2State(now.plus(RELEARN_DELAY), now, ease, 1, 0);
        }

        double delta = 0.1 - (5 - quality) * (0.08 + (5 - quality) * 0.02);
        double ease = round2(Math.max(MIN_EASE, s.easeFactor() + delta));
        int repetitions = s.repetitions() + 1;
        int interval = switch (repetitions) {
            case 1 -> 1;
            case 2 -> 6;
            default -> (int) Math.round(s.intervalDays() * ease);
        };
        interval = Math.max(1, interval);
        return new SM2State(now.plusDays(interval), now, ease, interval, repetitions);
    }

    @Override
    public CardReviewState convert(CardReviewState from, LocalDateTime now) {
        return toSm2(from);
    }

    /** Приближённый перевод: интервал берётся из стабильности, EF линейно из сложности. */
    private static SM2State toSm2(CardReviewState from) {
        if (from instanceof SM2State s) {
            return s;
        }
        if (from instanceof FSRSState f) {
            double difficulty = Math.min(10.0, Math.max(1.0, f.difficulty()));
            double ease = MIN_EASE + (10.0 - difficulty) * (MAX_CONVERTED_EASE - MIN_EASE) / 9.0;
            int interval = (int) Math.max(1, Math.round(f.stability()));
            return new SM2State(f.due(), f.lastReview(), round2(ease), interval, 2);
        }
        throw new IllegalArgumentException("Неизвестное состояние повторения: " + from);
    }

    private static int quality(Rating rating) {
        return switch (rating) {
            case AGAIN -> 1;
            case HARD -> 3;
            case GOOD -> 4;
            case EASY -> 5;
        };
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
