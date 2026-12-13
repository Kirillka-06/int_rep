package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.kiryu.demo.entity.Entity;
import ru.kiryu.demo.service.StudyService;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** GET /tree?kind=folder|module&id=N - содержимое папки или модуля (без параметров - корень). */
public class TreeServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        StudyService service = Web.service();
        Entity container;
        if (req.getParameter("id") == null) {
            container = service.rootFolder();
        } else {
            String kind = Web.param(req, "kind").isEmpty() ? "folder" : Web.param(req, "kind");
            if (kind.equals("card")) {
                resp.sendRedirect("/card?id=" + Web.id(req, "id"));
                return;
            }
            container = Web.find(service, kind, Web.id(req, "id"));
        }

        // цепочка от корня до текущего объекта для «хлебных крошек»
        List<Entity> crumbs = new ArrayList<>();
        Optional<Entity> current = Optional.of(container);
        while (current.isPresent()) {
            crumbs.add(0, current.get());
            current = service.parentOf(current.get());
        }

        req.setAttribute("container", container);
        req.setAttribute("crumbs", crumbs);
        req.setAttribute("children", service.children(container));
        req.setAttribute("summary", service.summarize(container));
        render(req, resp, "/tree.jsp");
    }
}
