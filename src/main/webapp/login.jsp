<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>로그인 · 대전시</title>
    <link rel="stylesheet" href="assets/timetable.css?v=brand-1">
    <link rel="stylesheet" href="assets/auth.css?v=start-1">
    <script type="module" src="assets/auth.js?v=start-1"></script>
</head>
<body class="auth-body auth-login">
    <main class="auth-layout">
        <div class="timetable-brand auth-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
        </div>
        <section class="auth-card" aria-labelledby="auth-title">
            <h1 id="auth-title">로그인</h1>
            <p class="auth-description"><strong>학교 포털 계정으로는 로그인할 수 없습니다.</strong><br>처음이면 회원가입을 먼저 해 주세요.<br><%@ include file="/WEB-INF/jspf/catalog-term.jspf" %> 개설강좌가 등록되어 있습니다.</p>
            <form id="auth-form" data-mode="login">
                <label class="field-label" for="student-id">아이디</label>
                <input class="text-input" id="student-id" name="studentId" pattern="[A-Za-z0-9]+" maxlength="20" autocomplete="username" autocapitalize="none" spellcheck="false" required placeholder="아이디 입력" title="아이디는 영문과 숫자로 입력하세요.">
                <label class="field-label" for="password">비밀번호</label>
                <input class="text-input" id="password" name="password" type="password" maxlength="128" autocomplete="current-password" required placeholder="비밀번호 입력">
                <p class="auth-error" id="auth-error" role="alert" hidden></p>
                <button class="button primary auth-submit" id="auth-submit" type="submit" disabled>로그인</button>
                <a class="button secondary auth-register" href="register.jsp">회원가입</a>
            </form>
        </section>
        <p class="auth-school">로그인·가입 문제 등 문의: <%@ include file="/WEB-INF/jspf/contact-email.jspf" %></p>
        <p class="auth-school auth-privacy"><a href="privacy.jsp">개인정보 안내</a></p>
    </main>
</body>
</html>
