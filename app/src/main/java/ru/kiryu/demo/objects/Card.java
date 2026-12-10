package ru.kiryu.demo.objects;

import ru.kiryu.demo.objects.state.CardReviewState;

/**
 * Карта: единица материала для повторения.
 * <p>
 * Черновик (ещё не сохранён в {@code MemoryConnection}) имеет {@code id == 0};
 * {@code moduleId == 0} и {@code state == null} означают «модуль ещё не выбран» и
 * «состояние повторения ещё не задано». Сохранить можно только полную карту.
 *
 * @param name  название карты (вопрос)
 * @param body  содержимое карты (ответ)
 * @param state состояние повторения; принадлежит именно этой карте
 */
public record Card(long id, long moduleId, String name, String body, CardReviewState state) {

    public Card {
        if (id < 0 || moduleId < 0) {
            throw new IllegalArgumentException("id не может быть отрицательным");
        }
        name = Check.notBlank(name, "Название карты");
        body = Check.notBlank(body, "Содержимое карты");
    }

    /** Новый черновик без модуля и без состояния повторения. */
    public static Card draft(String name, String body) {
        return new Card(0, 0, name, body, null);
    }

    public boolean isNew() {
        return id == 0;
    }

    public Card withId(long newId) {
        return new Card(newId, moduleId, name, body, state);
    }

    public Card withModuleId(long newModuleId) {
        return new Card(id, newModuleId, name, body, state);
    }

    public Card withState(CardReviewState newState) {
        return new Card(id, moduleId, name, body, newState);
    }
}
