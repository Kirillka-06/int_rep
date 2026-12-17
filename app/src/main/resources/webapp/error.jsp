<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ include file="/header.jspf" %>
<h1>Не получилось</h1>
<div class="panel"><%= ru.kiryu.demo.userinterface.implementation.web.Web.esc(request.getAttribute("message")) %></div>
<p><a class="button" href="/tree">К материалам</a></p>
<%@ include file="/footer.jspf" %>
