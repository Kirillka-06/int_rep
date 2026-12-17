package ru.kiryu.demo.entity;

import ru.kiryu.demo.entity.state.CardReviewState;

/**
 * Карта: единица материала для повторения.
 * <p>
 * Черновик (ещё не сохранён в {@code MemoryConnection}) имеет {@code id == 0};
 * {@code moduleId == 0} и {@code state == null} означают «модуль ещё не выбран» и
 * «состояние повторения ещё не задано». Сохранить можно только полную карту.
 *
 * @param name  название карты: как она отображается в дереве материалов
 * @param topic тема: в общих словах, о чём карта
 * @param body  содержание: то, что нужно повторять (может быть большим)
 * @param state состояние повторения; принадлежит именно этой карте
 */
public record Card(long id, long moduleId, String name, String topic, String body, CardReviewState state)
        implements Entity {

    public Card {
        if (id < 0 || moduleId < 0) {
            throw new IllegalArgumentException("id не может быть отрицательным");
        }
        name = Check.notBlank(name, "Название карты");
        topic = Check.notBlank(topic, "Тема карты");
        body = Check.notBlank(body, "Содержание карты");
    }

    /** Новый черновик без модуля и без состояния повторения. */
    public static Card draft(String name, String topic, String body) {
        return new Card(0, 0, name, topic, body, null);
    }

    public boolean isNew() {
        return id == 0;
    }

    public Card withId(long newId) {
        return new Card(newId, moduleId, name, topic, body, state);
    }

    public Card withName(String newName) {
        return new Card(id, moduleId, newName, topic, body, state);
    }

    public Card withTopic(String newTopic) {
        return new Card(id, moduleId, name, newTopic, body, state);
    }

    public Card withBody(String newBody) {
        return new Card(id, moduleId, name, topic, newBody, state);
    }

    public Card withModuleId(long newModuleId) {
        return new Card(id, newModuleId, name, topic, body, state);
    }

    public Card withState(CardReviewState newState) {
        return new Card(id, moduleId, name, topic, body, newState);
    }
}
