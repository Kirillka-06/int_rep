package ru.kiryu.demo.service;

import ru.kiryu.demo.objects.Card;

import java.time.LocalDateTime;

/**
 * Одна строка расписания.
 *
 * @param due        когда карту нужно повторить
 * @param card       сама карта
 * @param modulePath путь к модулю карты, например "/Языки/Английский"
 * @param alreadyDue время повторения уже наступило (карта в очереди прямо сейчас)
 */
public record ScheduleEntry(LocalDateTime due, Card card, String modulePath, boolean alreadyDue) {
}
