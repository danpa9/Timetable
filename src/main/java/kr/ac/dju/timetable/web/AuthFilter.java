package kr.ac.dju.timetable.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.sql.SQLException;
import kr.ac.dju.timetable.dao.StudentDao;
import kr.ac.dju.timetable.dao.VisitDao;
import kr.ac.dju.timetable.service.VisitTracker;

@WebFilter("/*")
public final class AuthFilter implements Filter {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String VISIT = "visit";
    private enum Visit { COUNTED, LOGGED_OUT, LEFT_OUT }

    public static String token(HttpSession session) {
        synchronized (session) {
            String token = (String) session.getAttribute("csrfToken");
            if (token == null) {
                byte[] bytes = new byte[32];
                RANDOM.nextBytes(bytes);
                token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                session.setAttribute("csrfToken", token);
            }
            return token;
        }
    }

    /** The login page shown after logging out is not a new visit. Logging in again is. */
    static void afterLogout(HttpSession session) { session.setAttribute(VISIT, Visit.LOGGED_OUT); }

    /** Leaves the session out of the total when it logs in with a student number that is not counted. */
    static void beforeLogin(HttpServletRequest request, HttpSession session, String studentId) {
        var visits = (VisitDao) request.getServletContext().getAttribute(VisitDao.class.getName());
        if (visits.counts(studentId)) return;
        boolean counted;
        synchronized (session) {
            // A visit already made under another student number stays counted.
            counted = session.getAttribute(VISIT) == Visit.COUNTED && session.getAttribute("studentId") == null;
            session.setAttribute(VISIT, Visit.LEFT_OUT);
        }
        if (!counted) return;
        try {
            visits.remove();
        } catch (SQLException error) {
            request.getServletContext().log("Visit could not be left out", error);
        }
    }

    /** Counts each session once, from the first request that returns its cookie, so clients without cookies are left out. */
    private static void countVisit(HttpServletRequest request, HttpSession session, boolean authenticated) {
        Object previous;
        synchronized (session) {
            previous = session.getAttribute(VISIT);
            if (session.isNew() || previous == Visit.COUNTED || previous == Visit.LEFT_OUT
                    || previous == Visit.LOGGED_OUT && !authenticated) return;
            session.setAttribute(VISIT, Visit.COUNTED);
        }
        try {
            ((VisitDao) request.getServletContext().getAttribute(VisitDao.class.getName())).add();
        } catch (SQLException error) {
            // Counting must never keep anyone from using the timetable. The next request tries again.
            session.setAttribute(VISIT, previous);
            request.getServletContext().log("Visit could not be recorded", error);
        }
    }

    @Override
    public void doFilter(ServletRequest input, ServletResponse output, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) input;
        HttpServletResponse response = (HttpServletResponse) output;
        request.setCharacterEncoding("UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        String path = request.getServletPath() + java.util.Objects.toString(request.getPathInfo(), "");
        if (path.startsWith("/assets/")) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        HttpSession session = request.getSession();
        boolean authenticated = session.getAttribute("studentId") != null;
        countVisit(request, session, authenticated);
        boolean authPage = path.equals("/login.jsp") || path.equals("/register.jsp");
        boolean publicPage = path.equals("/privacy.jsp");
        boolean publicApi = path.equals("/api/session") || path.equals("/api/login") || path.equals("/api/register")
                || (path.equals("/api/departments") && "GET".equals(request.getMethod()));
        boolean api = path.startsWith("/api/") || path.equals("/completed-preview.jsp");
        if (!authenticated && !authPage && !publicPage && !publicApi) {
            if (api) Json.send(response, 401, Map.of("message", "로그인 후 이용하세요."));
            else response.sendRedirect(request.getContextPath() + "/login.jsp");
            return;
        }
        if (authenticated && authPage) {
            response.sendRedirect(request.getContextPath() + "/");
            return;
        }
        if (path.equals("/admin.jsp") || path.startsWith("/api/admin/")) {
            try {
                StudentDao students = (StudentDao) request.getServletContext().getAttribute(StudentDao.class.getName());
                var student = students.findById(session.getAttribute("studentId").toString());
                if (student == null || !"ADMIN".equals(student.role())) {
                    if (api) Json.send(response, 403, Map.of("message", "관리자만 이용할 수 있습니다."));
                    else { response.setStatus(403); response.setContentType("text/html;charset=UTF-8"); response.getWriter().write("<!doctype html><html lang=ko><meta charset=UTF-8><title>접근 권한 안내</title><p>관리자만 이용할 수 있습니다.</p><a href=\"./\">시간표로 돌아가기</a></html>"); }
                    return;
                }
            } catch (SQLException error) {
                request.getServletContext().log("Admin authorization failed", error);
                Json.send(response, 503, Map.of("message", "관리자 권한을 확인하지 못했습니다. 다시 시도하세요."));
                return;
            }
        }
        if ("POST".equals(request.getMethod()) && api
                && !token(session).equals(request.getHeader("X-CSRF-Token"))) {
            Json.send(response, 403, Map.of("message", "요청을 확인할 수 없습니다. 페이지를 새로고침하세요."));
            return;
        }
        if (authenticated) {
            var visits = (VisitTracker) request.getServletContext().getAttribute(VisitTracker.class.getName());
            visits.seen(session.getAttribute("studentId").toString());
        }
        if (authenticated && api) {
            response.setIntHeader("X-Session-Timeout-Seconds", session.getMaxInactiveInterval());
        }
        chain.doFilter(request, response);
    }
}
