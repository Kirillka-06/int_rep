<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"
         import="java.util.Map,
                 ru.kiryu.demo.entity.Card,
                 ru.kiryu.demo.entity.Entity,
                 ru.kiryu.demo.userinterface.implementation.web.Web" %>
<%@ include file="/header.jspf" %>
<%
    Entity entity = (Entity) request.getAttribute("entity");
    @SuppressWarnings("unchecked") Map<Long, String> targets = (Map<Long, String>) request.getAttribute("targets");
    boolean cardMoves = entity instanceof Card;
%>
<h1>Переместить: <%= Web.esc(entity.name()) %></h1>
<p class="muted"><%= cardMoves ? "Выберите модуль, в который переложить карту." : "Выберите папку, в которую переложить объект." %></p>
<% if (targets.isEmpty()) { %>
    <div class="panel">Подходящих мест нет.<%= cardMoves ? " Сначала создайте ещё один модуль." : "" %></div>
<% } else { %>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="move">
        <input type="hidden" name="kind" value="<%= Web.kind(entity) %>">
        <input type="hidden" name="id" value="<%= entity.id() %>">
        <input type="hidden" name="back" value="<%= Web.url(entity) %>">
        <label><%= cardMoves ? "Модуль" : "Папка" %>
            <select name="target" size="<%= Math.min(targets.size(), 12) %>" required>
                <% for (Map.Entry<Long, String> target : targets.entrySet()) { %>
                    <option value="<%= target.getKey() %>"><%= Web.esc(target.getValue()) %></option>
                <% } %>
            </select>
        </label>
        <div><button type="submit" class="primary">Переместить</button>
            <a class="button" href="<%= Web.url(entity) %>">Отмена</a></div>
    </form>
</div>
<% } %>
<%@ include file="/footer.jspf" %>
