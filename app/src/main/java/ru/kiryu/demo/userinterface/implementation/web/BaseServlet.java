package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.NoSuchElementException;

/**
 * Основа всех сервлетов: единая кодировка, один запрос к сервису за раз (сервис рассчитан на один поток)
 * и единая обработка ошибок.
 */
abstract class BaseServlet extends HttpServlet {

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        resp.setCharacterEncoding("UTF-8");
        synchronized (WebInterface.LOCK) {
            try {
                super.service(req, resp);
            } catch (IllegalArgumentException | IllegalStateException | NoSuchElementException e) {
                fail(req, resp, e);
            }
        }
    }

    private static void fail(HttpServletRequest req, HttpServletResponse resp, RuntimeException e)
            throws ServletException, IOException {
        String message = e.getMessage() == null ? "Неизвестная ошибка" : e.getMessage();
        if ("POST".equals(req.getMethod())) {
            // после неудачного действия возвращаем человека на ту же страницу с сообщением
            Web.flash(req, "Ошибка: " + message);
            resp.sendRedirect(Web.back(req));
        } else {
            req.setAttribute("message", message);
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            req.getRequestDispatcher("/error.jsp").forward(req, resp);
        }
    }

    protected static void render(HttpServletRequest req, HttpServletResponse resp, String page)
            throws ServletException, IOException {
        req.getRequestDispatcher(page).forward(req, resp);
    }
}
