<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"
         import="java.time.LocalDate,
                 java.time.LocalDateTime,
                 java.util.List,
                 java.util.Map,
                 ru.kiryu.demo.service.ScheduleEntry,
                 ru.kiryu.demo.userinterface.implementation.web.Web" %>
<%@ include file="/header.jspf" %>
<%
    int days = (Integer) request.getAttribute("days");
    @SuppressWarnings("unchecked") Map<LocalDate, List<ScheduleEntry>> byDay =
            (Map<LocalDate, List<ScheduleEntry>>) request.getAttribute("byDay");
    LocalDateTime nextDue = (LocalDateTime) request.getAttribute("nextDue");
%>
<h1>Расписание</h1>
<form method="get" action="/schedule" class="inline">
    <label>На сколько дней вперёд <input type="number" name="days" min="1" max="365" value="<%= days %>"></label>
    <button type="submit">Показать</button>
</form>

<% if (byDay.isEmpty()) { %>
    <div class="panel muted">На ближайшие <%= days %> дн. повторений нет.
        <%= nextDue == null ? "Карт пока нет." : "Ближайшее повторение: " + Web.fmt(nextDue) + "." %></div>
<% } else { %>
    <% for (Map.Entry<LocalDate, List<ScheduleEntry>> day : byDay.entrySet()) { %>
        <h2><%= day.getKey() %> (<%= day.getValue().size() %>)</h2>
        <table>
            <% for (ScheduleEntry e : day.getValue()) { %>
            <tr>
                <td style="width:90px"><%= e.due().toLocalTime().withSecond(0).withNano(0) %></td>
                <td><a href="<%= Web.url(e.card()) %>"><%= Web.esc(e.card().name()) %></a></td>
                <td class="muted"><%= Web.esc(e.modulePath()) %><%= e.alreadyDue() ? " · уже пора" : "" %></td>
            </tr>
            <% } %>
        </table>
    <% } %>
<% } %>

<h2>Время программы</h2>
<p class="muted">Можно сдвигать время, чтобы проверить, как работают интервалы. Сейчас: <%= Web.fmt(headerService.now()) %></p>
<div class="panel">
    <form method="post" action="/schedule" class="inline">
        <input type="hidden" name="op" value="set">
        <input type="datetime-local" name="value" required>
        <button type="submit">Установить</button>
    </form>
    <p>
        <% String[][] shifts = {{"-1 день", "-1440"}, {"+1 час", "60"}, {"+1 день", "1440"}, {"+7 дней", "10080"}};
           for (String[] s : shifts) { %>
        <form method="post" action="/schedule" class="inline">
            <input type="hidden" name="op" value="shift">
            <input type="hidden" name="minutes" value="<%= s[1] %>">
            <button type="submit"><%= s[0] %></button>
        </form>
        <% } %>
        <form method="post" action="/schedule" class="inline">
            <input type="hidden" name="op" value="reset">
            <button type="submit">Реальное время</button>
        </form>
    </p>
</div>
<%@ include file="/footer.jspf" %>
