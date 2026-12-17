<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"
         import="java.time.Duration,
                 ru.kiryu.demo.entity.Card,
                 ru.kiryu.demo.entity.Entity,
                 ru.kiryu.demo.userinterface.implementation.web.Web" %>
<%@ include file="/header.jspf" %>
<%
    Card card = (Card) request.getAttribute("card");
    Entity module = (Entity) request.getAttribute("module");
    Duration until = (Duration) request.getAttribute("untilDue");
    String here = Web.url(card);
%>
<div class="crumbs"><a href="<%= Web.url(module) %>">&larr; <%= Web.esc(request.getAttribute("modulePath")) %></a></div>
<h1><%= Web.esc(card.name()) %></h1>
<p class="muted">Следующее повторение: <%= Web.fmt(card.state().due()) %>
    <%= until.isNegative() || until.isZero() ? "(время пришло)" : "(через " + Web.fmtDuration(until) + ")" %></p>

<h2>Тема</h2>
<div class="panel"><%= Web.esc(card.topic()) %></div>
<h2>Содержание</h2>
<div class="body"><%= Web.esc(card.body()) %></div>

<h2>Изменить</h2>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="rename">
        <input type="hidden" name="kind" value="card">
        <input type="hidden" name="id" value="<%= card.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <label>Название <input type="text" name="name" value="<%= Web.esc(card.name()) %>" required></label>
        <div><button type="submit">Сохранить название</button></div>
    </form>
</div>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="cardTopic">
        <input type="hidden" name="id" value="<%= card.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <label>Тема <input type="text" name="topic" value="<%= Web.esc(card.topic()) %>" required></label>
        <div><button type="submit">Сохранить тему</button></div>
    </form>
</div>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="cardBody">
        <input type="hidden" name="id" value="<%= card.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <label>Содержание <textarea name="body" required><%= Web.esc(card.body()) %></textarea></label>
        <label><input type="checkbox" name="reset" value="1"> Обнулить прогресс запоминания</label>
        <div><button type="submit">Сохранить содержание</button></div>
    </form>
</div>

<p>
    <a class="button" href="/move?kind=card&id=<%= card.id() %>">Переместить в другой модуль</a>
    <form method="post" action="/action" class="inline" onsubmit="return confirm('Удалить карту?')">
        <input type="hidden" name="op" value="delete">
        <input type="hidden" name="kind" value="card">
        <input type="hidden" name="id" value="<%= card.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <button type="submit" class="danger">Удалить карту</button>
    </form>
</p>
<%@ include file="/footer.jspf" %>
