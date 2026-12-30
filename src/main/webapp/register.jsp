<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>회원가입 · 대전시</title>
    <link rel="stylesheet" href="assets/timetable.css?v=brand-1">
    <link rel="stylesheet" href="assets/auth.css?v=privacy-2">
    <script type="module" src="assets/auth.js?v=my-page-1"></script>
</head>
<body class="auth-body">
    <main class="auth-layout">
        <div class="timetable-brand auth-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
        </div>
        <section class="auth-card" aria-labelledby="auth-title">
            <h1 id="auth-title">회원가입</h1>
            <p class="auth-description">계정을 만들고 나만의 시간표를 저장하세요.</p>
            <form id="auth-form" data-mode="register">
                <label class="field-label" for="student-id">아이디</label>
                <input class="text-input" id="student-id" name="studentId" pattern="[A-Za-z0-9]{4,20}" maxlength="20" autocomplete="username" autocapitalize="none" spellcheck="false" required aria-describedby="student-id-help" placeholder="영문·숫자 4~20자" title="아이디는 영문과 숫자 4~20자로 입력하세요.">
                <p class="auth-help" id="student-id-help">학번이 아니어도 됩니다.<br>잊으면 찾기 어려우니 꼭 기억해 주세요.</p>
                <label class="field-label" for="name">닉네임</label>
                <input class="text-input" id="name" name="name" maxlength="20" autocomplete="nickname" required placeholder="실명이 아니어도 됩니다">
                <label class="field-label" for="grade">학년</label>
                <select class="text-input" id="grade" name="grade" required><option value="">선택</option><option value="1">1학년</option><option value="2">2학년</option><option value="3">3학년</option><option value="4">4학년</option></select>
                <div class="affiliation-fields" data-affiliation-fields>
                    <label><span class="field-label">단과대학</span><select class="text-input" name="college" required disabled></select></label>
                    <label><span class="field-label">학과·학부</span><select class="text-input" name="departmentName" required disabled></select></label>
                    <label hidden><span class="field-label">전공</span><select class="text-input" name="major" disabled></select></label>
                </div>
                <label class="field-label" for="password">비밀번호</label>
                <input class="text-input" id="password" name="password" type="password" minlength="8" maxlength="128" autocomplete="new-password" required aria-describedby="password-help" placeholder="8자 이상 입력">
                <p class="auth-help" id="password-help">문자, 숫자, 특수기호를 하나 이상씩 포함하세요.</p>
                <label class="field-label" for="password-confirm">비밀번호 확인</label>
                <input class="text-input" id="password-confirm" type="password" minlength="8" maxlength="128" autocomplete="new-password" required placeholder="비밀번호 다시 입력">
                <div class="privacy-summary" role="note" aria-label="개인정보 안내 요약">
                    <p>가입하면 아이디, 닉네임, 학년, 소속과 이용하면서 저장한 내용을 시간표 제공을 위해 <strong>호주에 있는 서버</strong>에 삭제를 요청할 때까지 보관합니다.</p>
                    <p>학교 공식 서비스가 아니니 <strong>학교 포털과 다른 비밀번호</strong>를 쓰세요. <a href="privacy.jsp">개인정보 안내 전체 보기</a></p>
                </div>
                <p class="auth-error" id="auth-error" role="alert" hidden></p>
                <button class="button primary auth-submit" id="auth-submit" type="submit" disabled>가입하고 시작하기</button>
            </form>
            <p class="auth-switch">이미 계정이 있나요? <a href="login.jsp">로그인</a></p>
        </section>
    </main>
</body>
</html>
