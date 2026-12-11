package ru.kiryu.demo.service;

/**
 * Сколько объектов лежит внутри папки или модуля (на всех уровнях вложенности).
 * Нужно, чтобы предупредить пользователя перед удалением.
 */
public record ContentSummary(int folders, int modules, int cards) {

    public boolean isEmpty() {
        return folders == 0 && modules == 0 && cards == 0;
    }
}
