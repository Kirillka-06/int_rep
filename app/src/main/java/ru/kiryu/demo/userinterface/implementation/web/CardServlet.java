package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.service.StudyService;

import java.io.IOException;

/** GET /card?id=N - страница карты. */
public class CardServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        StudyService service = Web.service();
        Card card = Web.card(req, "id");
        req.setAttribute("card", card);
        req.setAttribute("modulePath", service.modulePathOf(card));
        req.setAttribute("module", service.parentOf(card).orElseThrow());
        req.setAttribute("untilDue", java.time.Duration.between(service.now(), card.state().due()));
        render(req, resp, "/card.jsp");
    }
}
