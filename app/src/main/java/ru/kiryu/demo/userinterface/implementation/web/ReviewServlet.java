package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.service.StudyService;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * Повторение. GET /review показывает первую карту очереди (самую давнюю); ?show=1 раскрывает содержание.
 * POST /review принимает оценку; оценённая карта уходит из очереди сама (меняется её время повторения),
 * поэтому хранить сессию повторения не нужно.
 */
public class ReviewServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        StudyService service = Web.service();
        List<Card> queue = service.dueCards();
        req.setAttribute("queueSize", queue.size());
        if (queue.isEmpty()) {
            req.setAttribute("nextDue", service.nextDue().orElse(null));
            req.setAttribute("untilNext", service.nextDue()
                    .map(next -> Duration.between(service.now(), next)).orElse(null));
        } else {
            Card card = queue.get(0);
            req.setAttribute("card", card);
            req.setAttribute("modulePath", service.modulePathOf(card));
            req.setAttribute("late", service.overdue(card));
            req.setAttribute("show", "1".equals(req.getParameter("show")));
        }
        render(req, resp, "/review.jsp");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        StudyService service = Web.service();
        Card card = Web.card(req, "id");
        Rating rating = switch (Web.param(req, "rating")) {
            case "1" -> Rating.AGAIN;
            case "2" -> Rating.HARD;
            case "3" -> Rating.GOOD;
            case "4" -> Rating.EASY;
            default -> throw new IllegalArgumentException("Оценка должна быть от 1 до 4");
        };
        Card saved = service.answer(card, rating);
        Duration until = Duration.between(service.now(), saved.state().due());
        Web.flash(req, "Карта «" + saved.name() + "»: следующее повторение " + Web.fmt(saved.state().due())
                + (until.isNegative() || until.isZero() ? " (сразу)" : " (через " + Web.fmtDuration(until) + ")"));
        resp.sendRedirect("/review");
    }
}
