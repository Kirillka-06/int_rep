package ru.kiryu.demo.service;

import ru.kiryu.demo.entity.Entity;

/**
 * Найденный объект вместе с его расположением. Одинаковые названия в разных папках и модулях
 * различаются по {@link #path()}.
 *
 * @param entity найденная папка, модуль или карта
 * @param path   для папки и модуля их полный путь, для карты путь её модуля
 */
public record SearchResult(Entity entity, String path) {

    public String name() {
        return entity.name();
    }
}
