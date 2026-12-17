package ru.kiryu.demo.entity;

/** Общие проверки полей объектов. Виден только внутри пакета entity. */
final class Check {

    private Check() {
    }

    /** Возвращает строку без пробелов по краям; бросает исключение, если она пустая. */
    static String notBlank(String value, String what) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(what + " не может быть пустым");
        }
        return value.strip();
    }
}
