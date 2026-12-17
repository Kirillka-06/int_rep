package ru.kiryu.demo.userinterface.implementation.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/** GET /search?q=текст - поиск по названиям, темам и содержанию. */
public class SearchServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String text = Web.param(req, "q").trim();
        req.setAttribute("q", text);
        if (!text.isEmpty()) {
            req.setAttribute("results", Web.service().search(text));
        }
        render(req, resp, "/search.jsp");
    }
}
