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
import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kr.ac.dju.timetable.dao.CatalogDao;
import kr.ac.dju.timetable.dao.StudentDao;
import kr.ac.dju.timetable.dao.WorkspaceDao;
import kr.ac.dju.timetable.model.Student;
import kr.ac.dju.timetable.service.AppException;

@WebServlet(urlPatterns = "/api/*", loadOnStartup = 1)
public final class ApiServlet extends HttpServlet {
    private StudentDao students;
    private WorkspaceDao workspaces;
    private CatalogDao catalog;

    @Override
    public void init() throws ServletException {
        students = (StudentDao) getServletContext().getAttribute(StudentDao.class.getName());
        workspaces = (WorkspaceDao) getServletContext().getAttribute(WorkspaceDao.class.getName());
        catalog = (CatalogDao) getServletContext().getAttribute(CatalogDao.class.getName());
        if (students == null || workspaces == null || catalog == null) throw new ServletException("Application services are unavailable");
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            Object result = switch (path(request)) {
                case "/session" -> sessionInfo(request);
                case "/workspace" -> workspaces.load(studentId(request));
                case "/catalog" -> catalog.load();
                default -> throw new AppException(404, "요청한 기능을 찾을 수 없습니다.");
            };
            Json.send(response, 200, result);
        } catch (AppException error) {
            Json.send(response, error.status(), Map.of("message", error.getMessage()));
        } catch (SQLException error) {
            getServletContext().log("Database read failed", error);
            Json.send(response, 503, Map.of("message", "DB에서 자료를 읽지 못했습니다. 잠시 후 다시 시도하세요."));
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            JsonObject body = body(request);
            String path = path(request);
            Object result = switch (path) {
                case "/login" -> login(request, students.authenticate(studentNumber(body), password(body, false)));
                case "/register" -> login(request, students.register(studentNumber(body), password(body, true),
                        text(body, "name", 40), grade(body), text(body, "major", 120)));
                case "/logout" -> logout(request);
                case "/timetables/create" -> workspaces.create(studentId(request), text(body, "name", 40));
                case "/timetables/rename" -> workspaces.rename(studentId(request), tableId(body),
                        text(body, "name", 40), text(body, "expectedName", 40));
                case "/timetables/delete" -> workspaces.delete(studentId(request), tableId(body));
                case "/items/select" -> workspaces.selectCourse(studentId(request), tableId(body),
                        text(body, "code", 32), text(body, "section", 16), optionalText(body, "expectedSection", 16));
                case "/items/remove" -> workspaces.removeCourse(studentId(request), tableId(body),
                        text(body, "code", 32), text(body, "expectedSection", 16));
                case "/completed" -> workspaces.saveCompleted(studentId(request), codes(body), text(body, "expectedVersion", 64));
                default -> throw new AppException(404, "요청한 기능을 찾을 수 없습니다.");
            };
            Json.send(response, 200, result);
        } catch (AppException error) {
            Json.send(response, error.status(), Map.of("message", error.getMessage()));
        } catch (JsonParseException | IllegalStateException | NumberFormatException error) {
            Json.send(response, 400, Map.of("message", "입력 내용을 확인하세요."));
        } catch (SQLException error) {
            getServletContext().log("Database write failed", error);
            Json.send(response, 503, Map.of("message", "DB 저장에 실패했습니다. 잠시 후 다시 시도하세요."));
        } catch (GeneralSecurityException error) {
            getServletContext().log("Password processing failed", error);
            Json.send(response, 500, Map.of("message", "로그인 처리에 실패했습니다. 잠시 후 다시 시도하세요."));
        }
    }

    private String path(HttpServletRequest request) {
        return java.util.Objects.toString(request.getPathInfo(), "");
    }

    private JsonObject body(HttpServletRequest request) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(1_048_577);
        if (bytes.length > 1_048_576) throw new AppException(413, "요청 크기가 너무 큽니다.");
        JsonObject body = Json.GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), JsonObject.class);
        if (body == null) throw new AppException(400, "입력 내용을 확인하세요.");
        return body;
    }

    private Object sessionInfo(HttpServletRequest request) throws SQLException {
        var session = request.getSession();
        Object id = session.getAttribute("studentId");
        Student student = id == null ? null : students.findById(id.toString());
        if (student == null) { session.removeAttribute("studentId"); session.removeAttribute("student"); }
        else session.setAttribute("student", student);
        return Map.of("authenticated", student != null, "user", student == null ? Map.of() : student,
                "csrfToken", AuthFilter.token(session));
    }

    private Object login(HttpServletRequest request, Student student) throws SQLException {
        request.changeSessionId();
        var session = request.getSession();
        session.setAttribute("studentId", student.studentId());
        session.setAttribute("student", student);
        session.removeAttribute("csrfToken");
        return sessionInfo(request);
    }

    private Object logout(HttpServletRequest request) {
        request.getSession().invalidate();
        return Map.of("ok", true);
    }

    private String studentId(HttpServletRequest request) {
        Object value = request.getSession().getAttribute("studentId");
        if (value == null) throw new AppException(401, "로그인 후 이용하세요.");
        return value.toString();
    }

    private String text(JsonObject body, String key, int max) {
        if (!body.has(key) || body.get(key).isJsonNull() || !body.get(key).isJsonPrimitive()
                || !body.get(key).getAsJsonPrimitive().isString()) throw new AppException(400, "입력 내용을 확인하세요.");
        String value = body.get(key).getAsString().strip();
        if (value.isEmpty() || value.codePointCount(0, value.length()) > max
                || value.codePoints().anyMatch(Character::isISOControl)) throw new AppException(400, "입력 길이와 내용을 확인하세요.");
        return value;
    }

    private String optionalText(JsonObject body, String key, int max) {
        return !body.has(key) || body.get(key).isJsonNull() ? null : text(body, key, max);
    }

    private String studentNumber(JsonObject body) {
        String value = text(body, "studentId", 20);
        if (!value.matches("[0-9]{1,20}")) throw new AppException(400, "학번은 숫자로 입력하세요.");
        return value;
    }

    private String password(JsonObject body, boolean registering) {
        if (!body.has("password") || !body.get("password").isJsonPrimitive()
                || !body.get("password").getAsJsonPrimitive().isString()) throw new AppException(400, "비밀번호를 입력하세요.");
        String value = body.get("password").getAsString();
        if (value.length() > 128 || value.length() < (registering ? 8 : 1)) {
            throw new AppException(400, registering ? "비밀번호는 8자 이상 128자 이하로 입력하세요." : "비밀번호를 확인하세요.");
        }
        return value;
    }

    private int grade(JsonObject body) {
        if (!body.has("grade") || !body.get("grade").isJsonPrimitive()) throw new AppException(400, "학년을 선택하세요.");
        String value = body.get("grade").getAsString();
        if (!value.matches("[1-6]")) throw new AppException(400, "학년을 확인하세요.");
        return Integer.parseInt(value);
    }

    private long tableId(JsonObject body) {
        String value = text(body, "id", 20);
        try {
            long id = Long.parseLong(value);
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException error) {
            throw new AppException(400, "시간표 번호를 확인하세요.");
        }
    }

    private List<String> codes(JsonObject body) {
        if (!body.has("codes") || !body.get("codes").isJsonArray() || body.getAsJsonArray("codes").size() > 10_000) {
            throw new AppException(400, "이수 과목 목록을 확인하세요.");
        }
        List<String> codes = new ArrayList<>();
        for (var code : body.getAsJsonArray("codes")) {
            JsonObject item = new JsonObject();
            item.add("code", code);
            codes.add(text(item, "code", 32));
        }
        return codes;
    }
}
