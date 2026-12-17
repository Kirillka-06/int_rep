package ru.kiryu.demo.entity;

/**
 * Папка: объединяет модули и другие папки.
 * У корневой папки {@code parentId == null}, у всех остальных он задан.
 */
public record Folder(long id, Long parentId, String name) implements Entity {

    public Folder {
        if (id < 0 || (parentId != null && parentId < 0)) {
            throw new IllegalArgumentException("id не может быть отрицательным");
        }
        name = Check.notBlank(name, "Название папки");
    }

    /** Новая несохранённая папка внутри указанной. */
    public static Folder draft(String name, Folder parent) {
        return new Folder(0, parent.id(), name);
    }

    public boolean isNew() {
        return id == 0;
    }

    public boolean isRoot() {
        return parentId == null;
    }

    public Folder withId(long newId) {
        return new Folder(newId, parentId, name);
    }

    public Folder withName(String newName) {
        return new Folder(id, parentId, newName);
    }

    public Folder withParentId(Long newParentId) {
        return new Folder(id, newParentId, name);
    }
}
