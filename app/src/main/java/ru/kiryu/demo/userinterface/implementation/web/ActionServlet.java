package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Entity;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;
import ru.kiryu.demo.service.ContentSummary;
import ru.kiryu.demo.service.StudyService;

import java.io.IOException;

/**
 * POST /action - все изменения материалов. Поле {@code op} выбирает действие, поле {@code back}
 * - куда вернуться после него. После любого действия браузер перенаправляется (шаблон Post/Redirect/Get),
 * поэтому обновление страницы не повторяет действие.
 */
public class ActionServlet extends BaseServlet {

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        StudyService service = Web.service();
        String next = Web.back(req);
        String name = Web.param(req, "name");

        switch (Web.param(req, "op")) {
            case "createFolder" -> {
                Folder parent = (Folder) Web.find(service, "folder", Web.id(req, "parent"));
                Folder created = service.createFolder(name, parent);
                Web.flash(req, "Папка создана: " + service.pathOf(created));
            }
            case "createModule" -> {
                Folder parent = (Folder) Web.find(service, "folder", Web.id(req, "parent"));
                Module created = service.createModule(name, parent);
                Web.flash(req, "Модуль создан: " + service.pathOf(created));
            }
            case "createCard" -> {
                Module module = (Module) Web.find(service, "module", Web.id(req, "module"));
                Card created = service.createCard(name, Web.param(req, "topic"), Web.param(req, "body"), module);
                Web.flash(req, "Карта «" + created.name() + "» создана в " + service.pathOf(module));
            }
            case "rename" -> {
                Entity renamed = service.rename(Web.entity(req, "kind", "id"), name);
                Web.flash(req, "Название изменено: «" + renamed.name() + "»");
            }
            case "cardTopic" -> {
                service.changeCardTopic(Web.card(req, "id"), Web.param(req, "topic"));
                Web.flash(req, "Тема изменена. Прогресс запоминания не затронут.");
            }
            case "cardBody" -> {
                boolean reset = req.getParameter("reset") != null;
                service.changeCardBody(Web.card(req, "id"), Web.param(req, "body"), reset);
                Web.flash(req, "Содержание изменено. " + (reset ? "Прогресс обнулён." : "Прогресс сохранён."));
            }
            case "move" -> {
                Entity entity = Web.entity(req, "kind", "id");
                String targetKind = entity instanceof Card ? "module" : "folder";
                Entity target = Web.find(service, targetKind, Web.id(req, "target"));
                String before = service.pathOf(entity);
                Entity moved = service.move(entity, target);
                Web.flash(req, "Перемещено: " + before + " -> " + service.pathOf(moved));
                next = Web.url(moved);
            }
            case "delete" -> {
                Entity entity = Web.entity(req, "kind", "id");
                // после удаления возвращаемся на уровень выше
                next = service.parentOf(entity).map(Web::url).orElse("/tree");
                String message = deletedMessage(service, entity);
                service.delete(entity);
                Web.flash(req, message);
            }
            default -> throw new IllegalArgumentException("Неизвестное действие");
        }
        resp.sendRedirect(next);
    }

    private static String deletedMessage(StudyService service, Entity entity) {
        String path = service.pathOf(entity);
        if (entity instanceof Card) {
            return "Карта удалена.";
        }
        ContentSummary summary = service.summarize(entity);
        String what = entity instanceof Folder ? "Папка " : "Модуль ";
        return what + path + " удалена(-ён) вместе с содержимым: папок " + summary.folders()
                + ", модулей " + summary.modules() + ", карт " + summary.cards() + ".";
    }
}
