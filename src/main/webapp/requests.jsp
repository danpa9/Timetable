<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>요청게시판 · 대전시</title>
    <link rel="stylesheet" href="assets/timetable.css?v=brand-1">
    <link rel="stylesheet" href="assets/mypage.css?v=my-page-1">
    <link rel="stylesheet" href="assets/requests.css?v=contact-1">
    <script type="module" src="assets/requests.js?v=anonymous-1"></script>
</head>
<body class="mypage-body">
    <header class="app-header timetable-header">
        <div class="timetable-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
        </div>
        <div class="header-actions"><a class="button secondary" href="./">내 시간표</a></div>
    </header>
    <main class="mypage-main requests-main">
        <h1>요청게시판</h1>
        <p class="mypage-message" id="page-message" role="status">요청을 불러오는 중입니다.</p>

        <form class="panel mypage-card" id="request-form" aria-labelledby="request-form-title" hidden>
            <h2 id="request-form-title">새 요청</h2>
            <p class="subtle">원하는 기능, 디자인, 정보, 구성 등 무엇이든 마음껏 적어 주세요.<br>작성자는 익명으로 표시되고, 글은 본인과 관리자만 볼 수 있습니다.</p>
            <p class="subtle request-contact">이메일로 문의하기: <%@ include file="/WEB-INF/jspf/contact-email.jspf" %></p>
            <label class="field-label" for="request-title">제목</label>
            <input class="text-input" id="request-title" maxlength="80" required autocomplete="off">
            <label class="field-label" for="request-body">내용</label>
            <textarea class="text-input" id="request-body" maxlength="2000" rows="5" required></textarea>
            <p class="mypage-message" id="form-message" role="status"></p>
            <button class="button primary" id="save-request" type="submit">요청 등록</button>
        </form>

        <section id="request-section" aria-labelledby="request-list-title" hidden>
            <div class="request-list-heading">
                <h2 id="request-list-title">내 요청</h2>
                <label class="request-filter"><span class="sr-only">처리 상태</span><select class="text-input" id="status-filter"></select></label>
            </div>
            <p class="mypage-message" id="list-message" role="status"></p>
            <p class="subtle" id="request-truncated" hidden>요청이 많아 500개까지만 표시합니다. 완료된 오래된 요청은 보이지 않을 수 있습니다.</p>
            <ul class="request-list" id="request-list"></ul>
            <p class="panel request-empty subtle" id="request-empty" hidden></p>
        </section>
    </main>

    <template id="request-template">
        <li class="panel request-item">
            <div class="request-item-heading"><h3></h3><span class="request-status"></span></div>
            <p class="request-meta subtle"></p>
            <p class="request-text"></p>
            <div class="request-actions"></div>
        </li>
    </template>
</body>
</html>
