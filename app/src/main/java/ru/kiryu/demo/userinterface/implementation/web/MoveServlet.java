package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.kiryu.demo.entity.Entity;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;
import ru.kiryu.demo.service.StudyService;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** GET /move?kind=...&id=N - выбор места, куда переместить папку, модуль или карту. */
public class MoveServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        StudyService service = Web.service();
        Entity entity = Web.entity(req, "kind", "id");

        // id -> путь; для карты подходят модули, для папки и модуля - папки
        Map<Long, String> targets = new LinkedHashMap<>();
        collect(service, service.rootFolder(), entity, targets);

        req.setAttribute("entity", entity);
        req.setAttribute("targets", targets);
        render(req, resp, "/move.jsp");
    }

    private static void collect(StudyService service, Folder folder, Entity moving, Map<Long, String> targets) {
        boolean cardMoves = !(moving instanceof Folder) && !(moving instanceof Module);
        if (cardMoves) {
            for (Module module : service.modules(folder)) {
                targets.put(module.id(), service.pathOf(module));
            }
        } else if (!service.isInside(folder, moving)) {
            // саму папку и её вложенные папки выбрать нельзя
            targets.put(folder.id(), service.pathOf(folder));
        }
        for (Folder child : service.subfolders(folder)) {
            collect(service, child, moving, targets);
        }
    }
}
