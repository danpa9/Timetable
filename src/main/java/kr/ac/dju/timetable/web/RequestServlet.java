package kr.ac.dju.timetable.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Map;
import java.util.Objects;
import kr.ac.dju.timetable.dao.RequestDao;
import kr.ac.dju.timetable.dao.RequestDao.Status;
import kr.ac.dju.timetable.service.AppException;

/** AuthFilter requires a login for every path here and the administrator role for /api/admin/. */
@WebServlet(urlPatterns = {"/api/requests/*", "/api/admin/requests/*"})
public final class RequestServlet extends HttpServlet {
    private static final int MAX_BODY_BYTES = 32_768;
    private RequestDao requests;

    @Override
    public void init() throws ServletException {
        requests = (RequestDao) getServletContext().getAttribute(RequestDao.class.getName());
        if (requests == null) throw new ServletException("Student requests are unavailable");
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        handle(response, () -> switch (path(request)) {
            case "/api/requests" -> requests.findByStudent(studentId(request));
            case "/api/admin/requests" -> requests.findAll(studentId(request));
            default -> throw notFound();
        });
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        handle(response, () -> {
            JsonObject body = body(request);
            switch (path(request)) {
                case "/api/requests/create" -> requests.create(studentId(request),
                        text(body, "title", 80, false), text(body, "body", 2000, true));
                case "/api/requests/delete" -> requests.delete(studentId(request), requestId(body));
                case "/api/admin/requests/status" -> requests.changeStatus(requestId(body),
                        status(body, "status"), status(body, "expectedStatus"));
                default -> throw notFound();
            }
            return Map.of("ok", true);
        });
    }

    private void handle(HttpServletResponse response, Action action) throws IOException {
        try {
            Json.send(response, 200, action.run());
        } catch (AppException error) {
            Json.send(response, error.status(), Map.of("message", error.getMessage()));
        } catch (JsonParseException error) {
            Json.send(response, 400, Map.of("message", "입력 내용을 확인하세요."));
        } catch (SQLException error) {
            getServletContext().log("Student request database operation failed", error);
            Json.send(response, 503, Map.of("message", "요청을 처리하지 못했습니다. 잠시 후 다시 시도하세요."));
        }
    }

    private AppException notFound() { return new AppException(404, "요청한 기능을 찾을 수 없습니다."); }

    private String path(HttpServletRequest request) {
        return request.getServletPath() + Objects.toString(request.getPathInfo(), "");
    }

    private String studentId(HttpServletRequest request) {
        Object value = request.getSession().getAttribute("studentId");
        if (value == null) throw new AppException(401, "로그인 후 이용하세요.");
        return value.toString();
    }

    private JsonObject body(HttpServletRequest request) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) throw new AppException(413, "요청 크기가 너무 큽니다.");
        JsonObject body = Json.GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), JsonObject.class);
        if (body == null) throw new AppException(400, "입력 내용을 확인하세요.");
        return body;
    }

    private String string(JsonObject body, String key) {
        var value = body.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new AppException(400, "입력 내용을 확인하세요.");
        }
        return value.getAsString();
    }

    private String text(JsonObject body, String key, int max, boolean multiline) {
        String value = string(body, key).replace("\r\n", "\n").strip();
        String label = multiline ? "내용은" : "제목은";
        if (value.isEmpty() || value.codePointCount(0, value.length()) > max) {
            throw new AppException(400, label + " 1자 이상 " + max + "자 이하로 입력하세요.");
        }
        if (value.codePoints().anyMatch(point -> Character.isISOControl(point)
                && !(multiline && (point == '\n' || point == '\t')))) {
            throw new AppException(400, "저장할 수 없는 문자가 있습니다.");
        }
        return value;
    }

    private long requestId(JsonObject body) {
        String value = string(body, "id");
        if (!value.matches("[1-9][0-9]{0,17}")) throw new AppException(400, "요청 번호를 확인하세요.");
        return Long.parseLong(value);
    }

    private Status status(JsonObject body, String key) {
        String value = string(body, key);
        for (Status status : Status.values()) if (status.name().equals(value)) return status;
        throw new AppException(400, "처리 상태를 확인하세요.");
    }

    @FunctionalInterface
    private interface Action { Object run() throws IOException, SQLException; }
}
