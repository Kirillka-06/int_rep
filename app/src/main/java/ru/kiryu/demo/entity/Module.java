package ru.kiryu.demo.entity;

/**
 * Модуль: множество карт. Всегда лежит в какой-то папке (даже если это корневая).
 * <p>
 * Внимание: имя совпадает с {@code java.lang.Module}, поэтому в других пакетах
 * импортируйте его явно ({@code import ru.kiryu.demo.entity.Module;}), без {@code ru.kiryu.demo.entity.*}.
 */
public record Module(long id, long folderId, String name) implements Entity {

    public Module {
        if (id < 0 || folderId < 0) {
            throw new IllegalArgumentException("id не может быть отрицательным");
        }
        name = Check.notBlank(name, "Название модуля");
    }

    /** Новый несохранённый модуль в указанной папке. */
    public static Module draft(String name, Folder parent) {
        return new Module(0, parent.id(), name);
    }

    public boolean isNew() {
        return id == 0;
    }

    public Module withId(long newId) {
        return new Module(newId, folderId, name);
    }

    public Module withName(String newName) {
        return new Module(id, folderId, newName);
    }

    public Module withFolderId(long newFolderId) {
        return new Module(id, newFolderId, name);
    }
}
