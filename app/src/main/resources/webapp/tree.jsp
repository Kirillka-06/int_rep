<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"
         import="java.util.List,
                 ru.kiryu.demo.entity.Entity,
                 ru.kiryu.demo.entity.Folder,
                 ru.kiryu.demo.entity.Module,
                 ru.kiryu.demo.service.ContentSummary,
                 ru.kiryu.demo.userinterface.implementation.web.Web" %>
<%@ include file="/header.jspf" %>
<%
    Entity container = (Entity) request.getAttribute("container");
    @SuppressWarnings("unchecked") List<Entity> crumbs = (List<Entity>) request.getAttribute("crumbs");
    @SuppressWarnings("unchecked") List<Entity> children = (List<Entity>) request.getAttribute("children");
    ContentSummary summary = (ContentSummary) request.getAttribute("summary");
    boolean isModule = container instanceof Module;
    boolean isRoot = crumbs.size() == 1;
    String here = Web.url(container);
%>
<div class="crumbs">
    <% for (int i = 0; i < crumbs.size(); i++) { Entity c = crumbs.get(i); %>
        <%= i == 0 ? "" : " / " %><a href="<%= Web.url(c) %>"><%= i == 0 ? "Корень" : Web.esc(c.name()) %></a>
    <% } %>
</div>
<h1><%= isRoot ? "Корень" : Web.esc(container.name()) %></h1>
<p class="muted"><%= isModule ? "Модуль" : "Папка" %>:
    папок <%= summary.folders() %>, модулей <%= summary.modules() %>, карт <%= summary.cards() %></p>

<% if (!isRoot) { %>
<p>
    <details>
        <summary>Переименовать</summary>
        <form method="post" action="/action" class="inline">
            <input type="hidden" name="op" value="rename">
            <input type="hidden" name="kind" value="<%= Web.kind(container) %>">
            <input type="hidden" name="id" value="<%= container.id() %>">
            <input type="hidden" name="back" value="<%= here %>">
            <input type="text" name="name" value="<%= Web.esc(container.name()) %>" required>
            <button type="submit">Сохранить</button>
        </form>
    </details>
    · <a href="/move?kind=<%= Web.kind(container) %>&id=<%= container.id() %>">Переместить</a>
    <form method="post" action="/action" class="inline"
          onsubmit="return confirm('Удалить вместе со всем содержимым? Восстановить будет нельзя.')">
        <input type="hidden" name="op" value="delete">
        <input type="hidden" name="kind" value="<%= Web.kind(container) %>">
        <input type="hidden" name="id" value="<%= container.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <button type="submit" class="danger">Удалить</button>
    </form>
</p>
<% } %>

<% if (children.isEmpty()) { %>
    <div class="panel muted">Здесь пока пусто.</div>
<% } else { %>
<table>
    <% for (Entity child : children) { %>
    <tr>
        <td class="kind"><%= Web.kindLabel(child) %></td>
        <td><a href="<%= Web.url(child) %>"><%= Web.esc(child.name()) %></a></td>
        <td class="actions">
            <details>
                <summary>Переименовать</summary>
                <form method="post" action="/action" class="inline">
                    <input type="hidden" name="op" value="rename">
                    <input type="hidden" name="kind" value="<%= Web.kind(child) %>">
                    <input type="hidden" name="id" value="<%= child.id() %>">
                    <input type="hidden" name="back" value="<%= here %>">
                    <input type="text" name="name" value="<%= Web.esc(child.name()) %>" required>
                    <button type="submit">OK</button>
                </form>
            </details>
            <a href="/move?kind=<%= Web.kind(child) %>&id=<%= child.id() %>">Переместить</a>
            <form method="post" action="/action" class="inline"
                  onsubmit="return confirm('Удалить? Содержимое тоже будет удалено без возможности восстановления.')">
                <input type="hidden" name="op" value="delete">
                <input type="hidden" name="kind" value="<%= Web.kind(child) %>">
                <input type="hidden" name="id" value="<%= child.id() %>">
                <input type="hidden" name="back" value="<%= here %>">
                <button type="submit" class="danger">Удалить</button>
            </form>
        </td>
    </tr>
    <% } %>
</table>
<% } %>

<% if (!isModule) { %>
<h2>Создать здесь</h2>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="createFolder">
        <input type="hidden" name="parent" value="<%= container.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <label>Новая папка <input type="text" name="name" required></label>
        <div><button type="submit">Создать папку</button></div>
    </form>
</div>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="createModule">
        <input type="hidden" name="parent" value="<%= container.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <label>Новый модуль <input type="text" name="name" required></label>
        <div><button type="submit">Создать модуль</button></div>
    </form>
</div>
<% } else { %>
<h2>Новая карта</h2>
<div class="panel">
    <form method="post" action="/action" class="stack">
        <input type="hidden" name="op" value="createCard">
        <input type="hidden" name="module" value="<%= container.id() %>">
        <input type="hidden" name="back" value="<%= here %>">
        <label>Название (в дереве) <input type="text" name="name" required></label>
        <label>Тема (о чём карта) <input type="text" name="topic" required></label>
        <label>Содержание (что повторять) <textarea name="body" required></textarea></label>
        <div><button type="submit" class="primary">Создать карту</button></div>
    </form>
</div>
<% } %>
<%@ include file="/footer.jspf" %>
