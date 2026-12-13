package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.http.HttpServletRequest;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Entity;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;
import ru.kiryu.demo.service.StudyService;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

/** Общие помощники для сервлетов и JSP-страниц. */
public final class Web {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private Web() {
    }

    public static StudyService service() {
        return WebInterface.service();
    }

    // ---- вывод

    /** Экранирует текст для вставки в HTML (в том числе в значения атрибутов). */
    public static String esc(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String fmt(LocalDateTime time) {
        return time.format(TIME);
    }

    public static String fmtDuration(Duration duration) {
        Duration d = duration.isNegative() ? duration.negated() : duration;
        long days = d.toDays();
        List<String> parts = new ArrayList<>();
        if (days > 0) {
            parts.add(days + " д");
        }
        if (d.toHoursPart() > 0) {
            parts.add(d.toHoursPart() + " ч");
        }
        if (d.toMinutesPart() > 0 && days == 0) {
            parts.add(d.toMinutesPart() + " мин");
        }
        return parts.isEmpty() ? "менее минуты" : String.join(" ", parts);
    }

    // ---- адреса и названия видов объектов

    public static String kind(Entity entity) {
        if (entity instanceof Folder) {
            return "folder";
        }
        return entity instanceof Module ? "module" : "card";
    }

    public static String kindLabel(Entity entity) {
        if (entity instanceof Folder) {
            return "Папка";
        }
        return entity instanceof Module ? "Модуль" : "Карта";
    }

    /** Адрес страницы объекта: дерево для папки и модуля, страница карты для карты. */
    public static String url(Entity entity) {
        if (entity instanceof Card card) {
            return "/card?id=" + card.id();
        }
        return "/tree?kind=" + kind(entity) + "&id=" + entity.id();
    }

    // ---- параметры запроса

    /** Значение параметра; отсутствующий параметр считается пустой строкой. */
    public static String param(HttpServletRequest req, String name) {
        String value = req.getParameter(name);
        return value == null ? "" : value;
    }

    public static long id(HttpServletRequest req, String name) {
        String value = param(req, name).trim();
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Не указан или неверен параметр " + name);
        }
    }

    public static Entity find(StudyService service, String kind, long id) {
        return switch (kind) {
            case "folder" -> service.findFolder(id)
                    .orElseThrow(() -> new NoSuchElementException("Папка не найдена (возможно, уже удалена)"));
            case "module" -> service.findModule(id)
                    .orElseThrow(() -> new NoSuchElementException("Модуль не найден (возможно, уже удалён)"));
            case "card" -> service.findCard(id)
                    .orElseThrow(() -> new NoSuchElementException("Карта не найдена (возможно, уже удалена)"));
            default -> throw new IllegalArgumentException("Неизвестный вид объекта: " + kind);
        };
    }

    public static Entity entity(HttpServletRequest req, String kindParam, String idParam) {
        return find(service(), param(req, kindParam), id(req, idParam));
    }

    public static Card card(HttpServletRequest req, String idParam) {
        return (Card) find(service(), "card", id(req, idParam));
    }

    /** Куда вернуться после действия: только адреса внутри этого сайта. */
    public static String back(HttpServletRequest req) {
        String back = param(req, "back");
        boolean local = back.startsWith("/") && !back.startsWith("//") && !back.contains(":")
                && !back.contains("\n") && !back.contains("\r");
        return local ? back : "/tree";
    }

    public static void flash(HttpServletRequest req, String message) {
        req.getSession().setAttribute("flash", message);
    }
}
