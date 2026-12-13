<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"
         import="java.util.List,
                 ru.kiryu.demo.service.SearchResult,
                 ru.kiryu.demo.userinterface.implementation.web.Web" %>
<%@ include file="/header.jspf" %>
<%
    String q = (String) request.getAttribute("q");
    @SuppressWarnings("unchecked") List<SearchResult> results = (List<SearchResult>) request.getAttribute("results");
%>
<h1>Поиск</h1>
<form method="get" action="/search" class="inline">
    <input type="search" name="q" value="<%= Web.esc(q) %>" placeholder="Что искать" required>
    <button type="submit" class="primary">Найти</button>
</form>
<% if (results != null) { %>
    <% if (results.isEmpty()) { %>
        <div class="panel muted">Ничего не найдено.</div>
    <% } else { %>
        <p class="muted">Найдено: <%= results.size() %></p>
        <table>
            <% for (SearchResult r : results) { %>
            <tr>
                <td class="kind"><%= Web.kindLabel(r.entity()) %></td>
                <td><a href="<%= Web.url(r.entity()) %>"><%= Web.esc(r.name()) %></a></td>
                <td class="muted"><%= Web.esc(r.path()) %></td>
            </tr>
            <% } %>
        </table>
    <% } %>
<% } %>
<%@ include file="/footer.jspf" %>
