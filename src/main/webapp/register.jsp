<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>회원가입 · 시간표 작업실</title>
    <link rel="stylesheet" href="assets/timetable.css">
    <link rel="stylesheet" href="assets/auth.css?v=signup-validation-1">
    <script src="assets/auth.js?v=signup-validation-1" defer></script>
</head>
<body class="auth-body">
    <main class="auth-layout">
        <a class="brand auth-brand" href="./"><span class="brand-mark" aria-hidden="true"><i></i><i></i><i></i><i></i></span><span class="brand-name">시간표 작업실</span></a>
        <section class="auth-card" aria-labelledby="auth-title">
            <h1 id="auth-title">회원가입</h1>
            <p class="auth-description">학생 정보를 입력하고 나만의 시간표를 저장하세요.</p>
            <form id="auth-form" data-mode="register">
                <label class="field-label" for="student-id">학번</label>
                <input class="text-input" id="student-id" name="studentId" inputmode="numeric" pattern="[0-9]{8}" autocomplete="username" required placeholder="숫자 8자리" title="학번은 숫자 8자리로 입력하세요.">
                <label class="field-label" for="name">이름</label>
                <input class="text-input" id="name" name="name" maxlength="40" autocomplete="name" required placeholder="이름 입력">
                <div class="auth-field-row">
                    <div><label class="field-label" for="grade">학년</label><select class="text-input" id="grade" name="grade" required><option value="">선택</option><option value="1">1학년</option><option value="2">2학년</option><option value="3">3학년</option><option value="4">4학년</option></select></div>
                    <div><label class="field-label" for="major">학과</label><input class="text-input" id="major" name="major" maxlength="120" value="컴퓨터공학과" required></div>
                </div>
                <label class="field-label" for="password">비밀번호</label>
                <input class="text-input" id="password" name="password" type="password" minlength="8" maxlength="128" autocomplete="new-password" required aria-describedby="password-help" placeholder="8자 이상 입력">
                <p class="auth-help" id="password-help">문자, 숫자, 특수기호를 하나 이상씩 포함하세요.</p>
                <label class="field-label" for="password-confirm">비밀번호 확인</label>
                <input class="text-input" id="password-confirm" type="password" minlength="8" maxlength="128" autocomplete="new-password" required placeholder="비밀번호 다시 입력">
                <p class="auth-error" id="auth-error" role="alert" hidden></p>
                <button class="button primary auth-submit" id="auth-submit" type="submit" disabled>가입하고 시작하기</button>
            </form>
            <p class="auth-switch">이미 계정이 있나요? <a href="login.jsp">로그인</a></p>
        </section>
        <p class="auth-school">대전대학교 컴퓨터공학과</p>
    </main>
</body>
</html>
