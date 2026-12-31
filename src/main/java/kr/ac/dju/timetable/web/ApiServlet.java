package kr.ac.dju.timetable.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import kr.ac.dju.timetable.dao.CatalogDao;
import kr.ac.dju.timetable.dao.StudentDao;
import kr.ac.dju.timetable.dao.VisitDao;
import kr.ac.dju.timetable.dao.WorkspaceDao;
import kr.ac.dju.timetable.dao.WorkspaceDao.EventTime;
import kr.ac.dju.timetable.dao.WorkspaceDao.ManualEvent;
import kr.ac.dju.timetable.model.AdditionalMajor;
import kr.ac.dju.timetable.model.Department;
import kr.ac.dju.timetable.model.Student;
import kr.ac.dju.timetable.service.AppException;
import kr.ac.dju.timetable.service.CatalogFilters;
import kr.ac.dju.timetable.service.LoginLimiter;
import kr.ac.dju.timetable.service.VisitTracker;

@WebServlet(urlPatterns = "/api/*", loadOnStartup = 1)
public final class ApiServlet extends HttpServlet {
    private static final int MAX_ADDITIONAL_MAJORS = 4;
    // Imports replace the copy at once. The age limit covers changes made directly in the database.
    private static final long CATALOG_COPY_AGE = TimeUnit.MINUTES.toNanos(5);
    private static final int MAX_MEMO_LENGTH = 1000;
    private static final int EVENT_DAYS = 7;
    private static final int EVENT_PERIODS = 20;
    private static final BigDecimal MAX_EVENT_CREDITS = new BigDecimal("999.9");
    private static final Pattern PASSWORD_LETTER = Pattern.compile("\\p{L}");
    private static final Pattern PASSWORD_DIGIT = Pattern.compile("\\p{Nd}");
    private static final Pattern PASSWORD_SYMBOL = Pattern.compile("[\\p{P}\\p{S}]");

    /** The catalog response, which is the same for everyone. */
    private record CatalogCopy(byte[] gzip, long revision, long createdAt) {}

    private final Object catalogLock = new Object();
    private volatile CatalogCopy catalogCopy;
    private final LoginLimiter loginLimiter = new LoginLimiter();
    private StudentDao students;
    private WorkspaceDao workspaces;
    private CatalogDao catalog;
    private VisitTracker visits;
    private Map<String, List<String>> departmentAliases;

    @Override
    public void init() throws ServletException {
        students = (StudentDao) getServletContext().getAttribute(StudentDao.class.getName());
        workspaces = (WorkspaceDao) getServletContext().getAttribute(WorkspaceDao.class.getName());
        catalog = (CatalogDao) getServletContext().getAttribute(CatalogDao.class.getName());
        visits = (VisitTracker) getServletContext().getAttribute(VisitTracker.class.getName());
        if (students == null || workspaces == null || catalog == null || visits == null) throw new ServletException("Application services are unavailable");
        try (var input = getServletContext().getResourceAsStream("/WEB-INF/data/department-aliases.json")) {
            if (input == null) throw new ServletException("Department aliases are unavailable");
            var aliasesType = new TypeToken<Map<String, List<String>>>() {};
            var reader = new InputStreamReader(input, StandardCharsets.UTF_8);
            departmentAliases = Json.GSON.fromJson(reader, aliasesType);
        } catch (IOException | JsonParseException error) {
            throw new ServletException("Department aliases could not be read", error);
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            if (path(request).equals("/catalog")) {
                sendCatalog(request, response);
                return;
            }
            Object result = switch (path(request)) {
                case "/session" -> sessionInfo(request);
                case "/workspace" -> workspaces.load(studentId(request));
                case "/departments" -> catalog.loadDepartments();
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

    private void sendCatalog(HttpServletRequest request, HttpServletResponse response) throws SQLException, IOException {
        CatalogCopy copy = catalogCopy;
        if (outdated(copy)) {
            synchronized (catalogLock) {
                copy = catalogCopy;
                if (outdated(copy)) {
                    // Read the revision first: an import that finishes during the load makes this copy outdated.
                    long revision = catalog.revision();
                    byte[] json = Json.GSON.toJson(catalogWithFilters()).getBytes(StandardCharsets.UTF_8);
                    copy = new CatalogCopy(gzip(json), revision, System.nanoTime());
                    catalogCopy = copy;
                }
            }
        }
        response.setContentType("application/json; charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Vary", "Accept-Encoding");
        String accepted = request.getHeader("Accept-Encoding");
        if (accepted != null && accepted.contains("gzip")) {
            response.setHeader("Content-Encoding", "gzip");
            response.setContentLength(copy.gzip().length);
            response.getOutputStream().write(copy.gzip());
        } else {
            try (var json = new GZIPInputStream(new ByteArrayInputStream(copy.gzip()))) {
                json.transferTo(response.getOutputStream());
            }
        }
    }

    private boolean outdated(CatalogCopy copy) {
        return copy == null || copy.revision() != catalog.revision()
                || System.nanoTime() - copy.createdAt() >= CATALOG_COPY_AGE;
    }

    private static byte[] gzip(byte[] content) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new GZIPOutputStream(bytes)) { output.write(content); }
        return bytes.toByteArray();
    }

    private JsonObject catalogWithFilters() throws SQLException {
        var snapshot = catalog.loadWithDepartments();
        var data = snapshot.catalog();
        var filters = new CatalogFilters(snapshot.departments(), departmentAliases);
        JsonObject response = Json.GSON.toJsonTree(data).getAsJsonObject();
        var courses = response.getAsJsonArray("courses");
        for (int i = 0; i < courses.size(); i++) {
            courses.get(i).getAsJsonObject().add("filters", Json.GSON.toJsonTree(filters.classify(data.courses().get(i))));
        }
        return response;
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            JsonObject body = body(request);
            String path = path(request);
            Object result = switch (path) {
                case "/login" -> login(request, authenticate(request.getRemoteAddr(), accountId(body), password(body, "password", false)));
                case "/register" -> login(request, students.register(newAccountId(body), password(body, "password", true),
                        text(body, "name", 20), grade(body), affiliation(body)));
                case "/affiliation" -> {
                    students.saveAffiliation(studentId(request), affiliation(body));
                    yield sessionInfo(request);
                }
                case "/profile" -> {
                    students.saveProfile(studentId(request), grade(body), affiliation(body), additionalMajors(body));
                    yield sessionInfo(request);
                }
                case "/password" -> changePassword(request, password(body, "currentPassword", false),
                        password(body, "newPassword", true));
                case "/session/refresh" -> {
                    studentId(request);
                    yield Map.of("ok", true);
                }
                case "/logout" -> logout(request);
                case "/timetables/create" -> workspaces.create(studentId(request), text(body, "name", 40));
                case "/timetables/rename" -> workspaces.rename(studentId(request), tableId(body),
                        text(body, "name", 40), text(body, "expectedName", 40));
                case "/timetables/delete" -> workspaces.delete(studentId(request), tableId(body));
                case "/timetables/overlap" -> workspaces.setOverlapPermission(studentId(request), tableId(body),
                        booleanValue(body, "allowOverlap"));
                case "/timetables/memo" -> workspaces.saveMemo(studentId(request), tableId(body),
                        memo(body, "memo"), memo(body, "expectedMemo"));
                case "/items/select" -> workspaces.selectCourse(studentId(request), tableId(body),
                        text(body, "code", 32), text(body, "section", 16), optionalText(body, "expectedSection", 16));
                case "/items/remove" -> workspaces.removeCourse(studentId(request), tableId(body),
                        text(body, "code", 32), text(body, "expectedSection", 16));
                case "/events/add" -> workspaces.addEvent(studentId(request), tableId(body), manualEvent(body));
                case "/events/remove" -> workspaces.removeEvent(studentId(request), tableId(body), eventId(body));
                case "/completed" -> {
                    List<String> codes = codes(body);
                    yield workspaces.saveCompleted(studentId(request), codes, mentoringCount(body, codes.isEmpty()),
                            text(body, "expectedVersion", 64));
                }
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

    private Student authenticate(String address, String studentId, String password)
            throws SQLException, GeneralSecurityException {
        loginLimiter.begin(address, studentId);
        try {
            Student student = students.authenticate(studentId, password);
            loginLimiter.succeeded(address, studentId);
            return student;
        } catch (SQLException | GeneralSecurityException error) {
            loginLimiter.cancelled(address, studentId);
            throw error;
        } catch (AppException error) {
            // Only a wrong password counts as a failed login, not a password that was never checked.
            if (error.status() != 401) loginLimiter.cancelled(address, studentId);
            throw error;
        }
    }

    private Object changePassword(HttpServletRequest request, String current, String replacement)
            throws SQLException, GeneralSecurityException {
        String studentId = studentId(request);
        try {
            authenticate(request.getRemoteAddr(), studentId, current);
        } catch (AppException error) {
            // The session is still valid, so a wrong current password must not look like an expired login.
            if (error.status() == 401) throw new AppException(400, "현재 비밀번호가 맞지 않습니다.");
            throw error;
        }
        if (current.equals(replacement)) throw new AppException(400, "현재 비밀번호와 다른 비밀번호를 입력하세요.");
        students.savePassword(studentId, replacement);
        request.changeSessionId();
        return Map.of("ok", true);
    }

    private Object login(HttpServletRequest request, Student student) throws SQLException {
        request.changeSessionId();
        var session = request.getSession();
        session.setAttribute("studentId", student.studentId());
        session.setAttribute("student", student);
        session.removeAttribute("csrfToken");
        countVisit(student.studentId());
        return sessionInfo(request);
    }

    private void countVisit(String studentId) {
        try {
            ((VisitDao) getServletContext().getAttribute(VisitDao.class.getName())).add(studentId);
        } catch (SQLException error) {
            // Counting must never keep anyone from logging in.
            log("Visit could not be recorded", error);
        }
    }

    private Object logout(HttpServletRequest request) {
        Object studentId = request.getSession().getAttribute("studentId");
        if (studentId != null) visits.left(studentId.toString());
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

    private String memo(JsonObject body, String key) {
        var value = body.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new AppException(400, "메모 내용을 확인하세요.");
        }
        String memo = value.getAsString().replace("\r\n", "\n").stripTrailing();
        if (memo.codePointCount(0, memo.length()) > MAX_MEMO_LENGTH) {
            throw new AppException(400, "메모는 " + MAX_MEMO_LENGTH + "자까지 입력할 수 있습니다.");
        }
        if (memo.codePoints().anyMatch(point -> Character.isISOControl(point) && point != '\n' && point != '\t')) {
            throw new AppException(400, "메모에 저장할 수 없는 문자가 있습니다.");
        }
        return memo;
    }

    private String optionalText(JsonObject body, String key, int max) {
        return !body.has(key) || body.get(key).isJsonNull() ? null : text(body, key, max);
    }

    private Department affiliation(JsonObject body) {
        String major = optionalText(body, "major", 120);
        return new Department(text(body, "college", 120), text(body, "departmentName", 120),
                major == null ? "" : major);
    }

    private List<AdditionalMajor> additionalMajors(JsonObject body) {
        var value = body.get("additionalMajors");
        if (value == null || !value.isJsonArray()) throw new AppException(400, "복수전공과 부전공을 확인하세요.");
        if (value.getAsJsonArray().size() > MAX_ADDITIONAL_MAJORS) {
            throw new AppException(400, "복수전공과 부전공은 합쳐서 " + MAX_ADDITIONAL_MAJORS + "개까지 등록할 수 있습니다.");
        }
        List<AdditionalMajor> majors = new ArrayList<>();
        for (var item : value.getAsJsonArray()) {
            if (!item.isJsonObject()) throw new AppException(400, "복수전공과 부전공을 확인하세요.");
            JsonObject major = item.getAsJsonObject();
            String type = text(major, "type", 10);
            if (!type.equals("DOUBLE") && !type.equals("MINOR")) throw new AppException(400, "복수전공 또는 부전공을 선택하세요.");
            Department affiliation = affiliation(major);
            majors.add(new AdditionalMajor(type, affiliation.college(), affiliation.departmentName(), affiliation.major()));
        }
        return majors;
    }

    private String accountId(JsonObject body) {
        String value = text(body, "studentId", 20);
        if (!value.matches("[A-Za-z0-9]+")) throw new AppException(400, "아이디는 영문과 숫자로 입력하세요.");
        return value.toLowerCase(Locale.ROOT);
    }

    private String newAccountId(JsonObject body) {
        String value = accountId(body);
        if (value.length() < 4) throw new AppException(400, "아이디는 4자 이상 20자 이하로 입력하세요.");
        return value;
    }

    private String password(JsonObject body, String key, boolean registering) {
        if (!body.has(key) || !body.get(key).isJsonPrimitive()
                || !body.get(key).getAsJsonPrimitive().isString()) throw new AppException(400, "비밀번호를 입력하세요.");
        String value = body.get(key).getAsString();
        if (registering) {
            if (value.codePointCount(0, value.length()) < 8 || value.length() > 128) {
                throw new AppException(400, "비밀번호는 8자 이상 128자 이하로 입력하세요.");
            }
            if (!PASSWORD_LETTER.matcher(value).find() || !PASSWORD_DIGIT.matcher(value).find()
                    || !PASSWORD_SYMBOL.matcher(value).find()) {
                throw new AppException(400, "비밀번호에 문자, 숫자, 특수기호를 각각 하나 이상 포함하세요.");
            }
        } else if (value.isEmpty() || value.length() > 128) {
            throw new AppException(400, "비밀번호를 확인하세요.");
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

    private String eventId(JsonObject body) {
        String id = text(body, "eventId", 36);
        if (!id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw new AppException(400, "일정 번호를 확인하세요.");
        }
        return id;
    }

    private boolean booleanValue(JsonObject body, String key) {
        var value = body.get(key);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        throw new AppException(400, "시간 겹침 허용 설정을 확인하세요.");
    }

    private ManualEvent manualEvent(JsonObject body) {
        return new ManualEvent(eventId(body), text(body, "name", 120),
                optionalText(body, "classroom", 120), optionalText(body, "professor", 80),
                eventCredits(body), eventTimes(body));
    }

    private BigDecimal eventCredits(JsonObject body) {
        var value = body.get("credits");
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            BigDecimal credits = value.getAsBigDecimal().stripTrailingZeros();
            if (credits.signum() >= 0 && credits.compareTo(MAX_EVENT_CREDITS) <= 0 && credits.scale() <= 1) {
                return credits;
            }
        }
        throw new AppException(400, "학점은 0부터 999.9까지 소수점 첫째 자리로 입력하세요.");
    }

    private List<EventTime> eventTimes(JsonObject body) {
        var noFixedTime = body.get("noFixedTime");
        if (noFixedTime != null && (!noFixedTime.isJsonPrimitive() || !noFixedTime.getAsJsonPrimitive().isBoolean())) {
            throw new AppException(400, "정해진 시간이 있는지 선택하세요.");
        }
        var value = body.get("times");
        if (value == null || !value.isJsonArray()) throw new AppException(400, "요일과 교시를 확인하세요.");
        if (noFixedTime != null && noFixedTime.getAsBoolean()) {
            if (!value.getAsJsonArray().isEmpty()) throw new AppException(400, "정해진 시간이 없는 일정에는 교시를 지정할 수 없습니다.");
            return List.of();
        }
        if (value.getAsJsonArray().isEmpty() || value.getAsJsonArray().size() > EVENT_DAYS * EVENT_PERIODS) {
            throw new AppException(400, "요일과 교시를 한 줄 이상 지정하세요.");
        }
        boolean[][] occupied = new boolean[EVENT_DAYS + 1][EVENT_PERIODS + 1];
        List<EventTime> times = new ArrayList<>();
        for (var item : value.getAsJsonArray()) {
            if (!item.isJsonObject()) throw new AppException(400, "요일과 교시를 확인하세요.");
            JsonObject slot = item.getAsJsonObject();
            int day = eventTimeNumber(slot, "day", EVENT_DAYS);
            int start = eventTimeNumber(slot, "start", EVENT_PERIODS);
            int end = eventTimeNumber(slot, "end", EVENT_PERIODS);
            if (start > end) throw new AppException(400, "마지막 교시는 시작 교시 이후로 선택하세요.");
            for (int period = start; period <= end; period++) {
                if (occupied[day][period]) throw new AppException(400, "같은 일정에서 시간대가 겹칩니다.");
                occupied[day][period] = true;
            }
            times.add(new EventTime(day, start, end));
        }
        return times;
    }

    private int eventTimeNumber(JsonObject slot, String key, int max) {
        var value = slot.get(key);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                && value.getAsString().matches("[1-9][0-9]?")) {
            int number = value.getAsInt();
            if (number <= max) return number;
        }
        throw new AppException(400, "요일이나 교시가 선택 범위를 벗어났습니다.");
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

    private Integer mentoringCount(JsonObject body, boolean emptyCodes) {
        var value = body.get("mentoringCount");
        if (value != null) {
            if (emptyCodes && value.isJsonNull()) return null;
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                    && value.getAsString().matches("0|[1-9][0-9]{0,6}")) {
                return value.getAsInt();
            }
        }
        throw new AppException(400, "이수상황표의 진로멘토링 횟수를 확인하세요. 화면을 새로고침한 뒤 다시 등록하세요.");
    }
}
