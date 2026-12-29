package kr.ac.dju.timetable.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import kr.ac.dju.timetable.dao.CatalogDao;
import kr.ac.dju.timetable.dao.CatalogImportDao;
import kr.ac.dju.timetable.dao.VisitDao;
import kr.ac.dju.timetable.service.*;

@WebServlet(urlPatterns = "/api/admin/*")
public final class AdminServlet extends HttpServlet {
    private static final String PREVIEW = "admin.catalog.preview";
    private static final int LIMIT = 5 * 1024 * 1024;
    private CatalogImportDao imports;
    private VisitDao visits;
    private VisitTracker tracker;
    private record Pending(String token, long createdAt, String catalog, String plan) implements java.io.Serializable {}
    @Override public void init() throws ServletException {
        imports = (CatalogImportDao) getServletContext().getAttribute(CatalogImportDao.class.getName());
        visits = (VisitDao) getServletContext().getAttribute(VisitDao.class.getName());
        tracker = (VisitTracker) getServletContext().getAttribute(VisitTracker.class.getName());
        if (imports == null || visits == null || tracker == null) throw new ServletException("Administrator services are unavailable");
    }
    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"/visits".equals(request.getPathInfo())) {
            Json.send(response, 404, Map.of("message", "요청한 기능을 찾을 수 없습니다."));
            return;
        }
        try {
            var totals = visits.totals();
            Json.send(response, 200, Map.of("active", tracker.activeCount(), "visits", totals.visits(), "accounts", totals.accounts()));
        }
        catch (SQLException error) {
            getServletContext().log("Visit counts could not be read", error);
            Json.send(response, 503, Map.of("message", "이용 현황을 불러오지 못했습니다."));
        }
    }
    @Override protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            Object result = switch (Objects.toString(request.getPathInfo(), "")) {
                case "/preview" -> preview(request);
                case "/apply" -> apply(request);
                default -> throw new AppException(404, "요청한 기능을 찾을 수 없습니다.");
            };
            Json.send(response, 200, result);
        } catch (AppException error) { Json.send(response, error.status(), Map.of("message", error.getMessage())); }
        catch (JsonParseException | IllegalStateException | UnsupportedOperationException error) { Json.send(response, 400, Map.of("message", "요청 내용을 확인하세요.")); }
        catch (SQLException error) {
            getServletContext().log("Catalog import database operation failed", error);
            Json.send(response, 503, Map.of("message", "개설강좌를 반영하지 못했습니다. 기존 자료는 유지됩니다. 다시 시도하세요."));
        }
    }
    private Object preview(HttpServletRequest request) throws IOException, SQLException {
        synchronized (request.getSession()) { request.getSession().removeAttribute(PREVIEW); }
        if (request.getContentLengthLong() > LIMIT) throw new AppException(413, "5MB 이하의 엑셀 파일을 선택하세요.");
        byte[] bytes = request.getInputStream().readNBytes(LIMIT + 1);
        if (bytes.length > LIMIT) throw new AppException(413, "5MB 이하의 엑셀 파일을 선택하세요.");
        CourseWorkbookReader.Result parsed = new CourseWorkbookReader().read(bytes);
        var plan = imports.preview(parsed.catalog());
        String token = UUID.randomUUID().toString();
        if (parsed.errorCount() == 0) synchronized (request.getSession()) {
            request.getSession().setAttribute(PREVIEW, new Pending(token, Instant.now().getEpochSecond(), Json.GSON.toJson(parsed.catalog()), Json.GSON.toJson(plan)));
        }
        return Map.of("token", token, "canApply", parsed.errorCount() == 0, "sheet", parsed.sheet(), "headerRow", parsed.headerRow(),
                "issues", parsed.issues(), "errorCount", parsed.errorCount(), "warningCount", parsed.warningCount(), "plan", plan);
    }
    private Object apply(HttpServletRequest request) throws IOException, SQLException {
        byte[] bytes = request.getInputStream().readNBytes(4097);
        if (bytes.length > 4096) throw new AppException(413, "요청 크기가 너무 큽니다.");
        JsonObject body = Json.GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), JsonObject.class);
        if (body == null || !body.has("token") || !body.has("mode") || !body.get("token").isJsonPrimitive() || !body.get("mode").isJsonPrimitive()) throw new AppException(400, "파일 미리보기를 먼저 확인하세요.");
        synchronized (request.getSession()) {
            Pending pending = (Pending) request.getSession().getAttribute(PREVIEW);
            if (pending == null || !pending.token().equals(body.get("token").getAsString()) || Instant.now().getEpochSecond() - pending.createdAt() > 20 * 60) throw new AppException(409, "미리보기가 만료됐습니다. 파일을 다시 선택하세요.");
            boolean confirm = body.has("confirmAffected") && body.get("confirmAffected").isJsonPrimitive()
                    && body.getAsJsonPrimitive("confirmAffected").isBoolean() && body.get("confirmAffected").getAsBoolean();
            var result = imports.apply(request.getSession().getAttribute("studentId").toString(),
                    Json.GSON.fromJson(pending.catalog(), CatalogDao.Catalog.class), Json.GSON.fromJson(pending.plan(), CatalogImportDao.Plan.class),
                    body.get("mode").getAsString(), confirm);
            request.getSession().removeAttribute(PREVIEW);
            getServletContext().log("Catalog updated by student " + request.getSession().getAttribute("studentId") + ": " + result.sections() + " sections, " + result.mode());
            return result;
        }
    }
}
