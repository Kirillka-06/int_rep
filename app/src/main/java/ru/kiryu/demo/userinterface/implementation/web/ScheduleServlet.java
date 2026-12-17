package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.kiryu.demo.service.ScheduleEntry;
import ru.kiryu.demo.service.StudyService;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Расписание (GET /schedule?days=7) и управление временем программы (POST /schedule). */
public class ScheduleServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        StudyService service = Web.service();
        int days = 7;
        String text = Web.param(req, "days").trim();
        if (!text.isEmpty()) {
            try {
                days = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Нужно целое число дней");
            }
            if (days < 1 || days > 365) {
                throw new IllegalArgumentException("Число дней должно быть от 1 до 365");
            }
        }
        Map<LocalDate, List<ScheduleEntry>> byDay = new LinkedHashMap<>();
        for (ScheduleEntry entry : service.upcoming(days)) {
            byDay.computeIfAbsent(entry.due().toLocalDate(), d -> new ArrayList<>()).add(entry);
        }
        req.setAttribute("days", days);
        req.setAttribute("byDay", byDay);
        req.setAttribute("nextDue", service.nextDue().orElse(null));
        render(req, resp, "/schedule.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        StudyService service = Web.service();
        switch (Web.param(req, "op")) {
            case "set" -> {
                try {
                    // поле datetime-local присылает «2026-12-12T20:46»
                    service.setNow(LocalDateTime.parse(Web.param(req, "value").trim()));
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("Не удалось разобрать дату и время");
                }
                Web.flash(req, "Время программы: " + Web.fmt(service.now()));
            }
            case "shift" -> {
                long minutes = Web.id(req, "minutes");
                service.setNow(service.now().plusMinutes(minutes));
                Web.flash(req, "Время программы: " + Web.fmt(service.now()));
            }
            case "reset" -> {
                service.resetTime();
                Web.flash(req, "Время программы сброшено на реальное: " + Web.fmt(service.now()));
            }
            default -> throw new IllegalArgumentException("Неизвестное действие");
        }
        resp.sendRedirect("/schedule");
    }
}
