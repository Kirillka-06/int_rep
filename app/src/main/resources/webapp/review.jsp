<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"
         import="java.time.Duration,
                 java.time.LocalDateTime,
                 ru.kiryu.demo.entity.Card,
                 ru.kiryu.demo.userinterface.implementation.web.Web" %>
<%@ include file="/header.jspf" %>
<%
    Card card = (Card) request.getAttribute("card");
    int queueSize = (Integer) request.getAttribute("queueSize");
%>
<h1>Повторение</h1>
<% if (card == null) { %>
    <div class="panel">
        <% LocalDateTime nextDue = (LocalDateTime) request.getAttribute("nextDue");
           Duration untilNext = (Duration) request.getAttribute("untilNext"); %>
        <% if (nextDue == null) { %>
            Карт пока нет. <a href="/tree">Создайте первую</a>.
        <% } else { %>
            Время повторения ещё не подошло. Ближайшее - <%= Web.fmt(nextDue) %>
            (через <%= Web.fmtDuration(untilNext) %>).
            <a href="/schedule">Расписание</a>
        <% } %>
    </div>
<% } else {
       boolean show = (Boolean) request.getAttribute("show");
       Duration late = (Duration) request.getAttribute("late"); %>
    <p class="muted">В очереди карт: <%= queueSize %> · <%= Web.esc(request.getAttribute("modulePath")) %>
        <%= late.compareTo(Duration.ofHours(1)) >= 0 ? " · опоздание " + Web.fmtDuration(late) : "" %></p>
    <h2>Тема</h2>
    <div class="panel"><%= Web.esc(card.topic()) %> <span class="muted">(карта: <%= Web.esc(card.name()) %>)</span></div>
    <% if (!show) { %>
        <p><a class="button primary" href="/review?show=1">Показать содержание</a></p>
    <% } else { %>
        <h2>Содержание</h2>
        <div class="body"><%= Web.esc(card.body()) %></div>
        <h2>Как вспомнили?</h2>
        <div class="ratings">
            <% String[][] ratings = {{"1", "Снова"}, {"2", "Трудно"}, {"3", "Хорошо"}, {"4", "Легко"}};
               for (String[] r : ratings) { %>
            <form method="post" action="/review">
                <input type="hidden" name="id" value="<%= card.id() %>">
                <input type="hidden" name="back" value="/review">
                <button type="submit" name="rating" value="<%= r[0] %>"><%= r[0] %> - <%= r[1] %></button>
            </form>
            <% } %>
        </div>
    <% } %>
<% } %>
<%@ include file="/footer.jspf" %>
