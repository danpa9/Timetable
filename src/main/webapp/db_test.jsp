<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8"
    import="kr.ac.dju.timetable.config.Database" %>
<!DOCTYPE html>
<html lang="ko"><head><meta charset="UTF-8"><title>DB 연결 확인</title></head><body>
<%
    Database database = (Database) application.getAttribute(Database.class.getName());
    try (var connection = database.open()) {
        out.print("<h1>MySQL 연결 성공!</h1>");
    } catch (Exception error) {
        application.log("Database connection check failed", error);
        response.setStatus(503);
        out.print("<h1>MySQL 연결 실패</h1>");
    }
%>
</body></html>
