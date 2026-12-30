<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>마이페이지 · 대전시</title>
    <link rel="stylesheet" href="assets/timetable.css?v=brand-1">
    <link rel="stylesheet" href="assets/mypage.css?v=completed-1">
    <script type="module" src="assets/mypage.js?v=requests-1"></script>
</head>
<body class="mypage-body">
    <header class="app-header timetable-header">
        <div class="timetable-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
        </div>
        <div class="header-actions"><a class="button secondary" href="./">내 시간표</a></div>
    </header>
    <main class="mypage-main">
        <h1>마이페이지</h1>
        <p class="mypage-message" id="page-message" role="status">내 정보를 불러오는 중입니다.</p>

        <form class="panel mypage-card" id="profile-form" aria-labelledby="profile-title" hidden>
            <div class="mypage-card-heading">
                <h2 id="profile-title">학적 정보</h2>
                <a class="button secondary" href="./#completed"><span class="document-icon" aria-hidden="true"></span>이수상황표 등록</a>
            </div>
            <dl class="mypage-identity">
                <div><dt>아이디</dt><dd id="profile-id"></dd></div>
                <div><dt>닉네임</dt><dd id="profile-name"></dd></div>
            </dl>
            <label class="field-label" for="grade">학년</label>
            <select class="text-input" id="grade" name="grade" required>
                <option value="1">1학년</option><option value="2">2학년</option><option value="3">3학년</option>
                <option value="4">4학년</option><option value="5">5학년</option><option value="6">6학년</option>
            </select>
            <fieldset class="mypage-group">
                <legend>주전공</legend>
                <p class="subtle">전과했다면 새 소속으로 바꾸세요.</p>
                <div class="affiliation-fields" id="primary-fields">
                    <label><span class="field-label">단과대학</span><select class="text-input" name="college" required disabled></select></label>
                    <label><span class="field-label">학과·학부</span><select class="text-input" name="departmentName" required disabled></select></label>
                    <label hidden><span class="field-label">전공</span><select class="text-input" name="major" disabled></select></label>
                </div>
            </fieldset>
            <fieldset class="mypage-group">
                <legend>복수전공·부전공</legend>
                <p class="subtle">등록한 전공의 강좌는 ‘타 학과 과목 숨기기’를 켜도 표시되고, ‘내 전공’으로 분류됩니다.</p>
                <div id="additional-majors"></div>
                <p class="subtle" id="additional-empty">등록한 복수전공이나 부전공이 없습니다.</p>
                <button class="button secondary" id="add-major" type="button"><span aria-hidden="true">+</span>전공 추가</button>
            </fieldset>
            <p class="mypage-message" id="profile-message" role="status"></p>
            <button class="button primary" id="save-profile" type="submit">학적 정보 저장</button>
        </form>

        <form class="panel mypage-card" id="password-form" aria-labelledby="password-title" hidden>
            <h2 id="password-title">비밀번호 변경</h2>
            <input id="password-username" type="text" autocomplete="username" hidden readonly>
            <label class="field-label" for="current-password">현재 비밀번호</label>
            <input class="text-input" id="current-password" type="password" maxlength="128" autocomplete="current-password" required>
            <label class="field-label" for="new-password">새 비밀번호</label>
            <input class="text-input" id="new-password" type="password" minlength="8" maxlength="128" autocomplete="new-password" required aria-describedby="new-password-help">
            <p class="subtle" id="new-password-help">8자 이상, 문자·숫자·특수기호를 하나 이상씩 포함하세요.</p>
            <label class="field-label" for="confirm-password">새 비밀번호 확인</label>
            <input class="text-input" id="confirm-password" type="password" minlength="8" maxlength="128" autocomplete="new-password" required>
            <p class="mypage-message" id="password-message" role="status"></p>
            <button class="button primary" id="save-password" type="submit">비밀번호 변경</button>
        </form>
        <p class="mypage-privacy"><a href="privacy.jsp">개인정보 안내</a></p>
    </main>

    <template id="additional-major-template">
        <div class="additional-major" role="group" aria-label="추가 전공">
            <div class="additional-major-heading">
                <label><span class="field-label">구분</span><select class="text-input" name="type"><option value="DOUBLE">복수전공</option><option value="MINOR">부전공</option></select></label>
                <button class="text-button" type="button" data-remove-major>삭제</button>
            </div>
            <div class="affiliation-fields">
                <label><span class="field-label">단과대학</span><select class="text-input" name="college" required disabled></select></label>
                <label><span class="field-label">학과·학부</span><select class="text-input" name="departmentName" required disabled></select></label>
                <label hidden><span class="field-label">전공</span><select class="text-input" name="major" disabled></select></label>
            </div>
        </div>
    </template>
</body>
</html>
