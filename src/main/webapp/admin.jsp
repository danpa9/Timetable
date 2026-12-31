<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>개설강좌 관리 · 대전시</title>
    <link rel="stylesheet" href="assets/timetable.css?v=brand-1">
    <link rel="stylesheet" href="assets/admin.css?v=visits-2">
    <script src="assets/admin.js?v=visits-2" defer></script>
</head>
<body class="admin-body">
    <header class="app-header">
        <div class="timetable-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
        </div>
        <span class="admin-badge">관리자</span>
        <div class="header-actions"><span id="admin-user" class="student-summary"></span><a class="button secondary" href="./">내 시간표</a></div>
    </header>
    <main class="admin-main">
        <div class="admin-title"><div><p class="admin-eyebrow">강좌 데이터 관리</p><h1>개설강좌 관리</h1><p class="admin-description">새 엑셀을 확인하고 전체 개설강좌에 반영합니다.</p></div><span class="admin-current-note" id="current-note" role="status">현재 강좌를 불러오는 중입니다.</span></div>
        <dl class="visit-stats" aria-label="이용 현황">
            <div title="최근 10분 안에 사이트를 사용한 계정 수입니다."><dt>접속 중</dt><dd id="active-count">—</dd></div>
            <div title="로그인할 때마다 더한 수입니다. 가입 직후의 자동 로그인과 같은 사람의 재로그인도 포함하고, 로그인하지 않은 접속은 세지 않습니다."><dt>총 방문</dt><dd id="visit-total">—</dd></div>
            <div title="등록된 전체 계정 수입니다."><dt>총 계정</dt><dd id="account-count">—</dd></div>
        </dl>
        <div class="admin-layout">
            <section class="panel import-controls" aria-labelledby="import-title">
                <h2 id="import-title">엑셀 업로드</h2>
                <p class="admin-description">학교에서 내려받은 개설강좌 리스트를 선택하세요.</p>
                <label class="file-picker" for="catalog-file"><span class="document-icon" aria-hidden="true"></span><strong>개설강좌 파일 선택</strong><span>.xls · .xlsx / 최대 5MB</span><input id="catalog-file" type="file" accept=".xls,.xlsx" disabled></label>
                <p class="file-name" id="file-name">선택한 파일이 없습니다.</p>
                <p class="file-help">첫 번째 시트에서 제목을 찾아 읽습니다. 학수번호·분반·과목명·학점·시간표·개설구분 열이 필요합니다.</p>
                <fieldset class="import-modes" id="import-modes" disabled><legend>반영 방식</legend>
                    <label class="mode-option"><input type="radio" name="import-mode" value="UPDATE" checked><span><strong>같은 학기 강좌 갱신</strong><small>새 파일의 목록으로 교체하고, 계속 개설되는 분반의 선택은 유지합니다.</small></span></label>
                    <label class="mode-option"><input type="radio" name="import-mode" value="NEW_TERM"><span><strong>새 학기로 교체</strong><small>모든 시간표의 선택 강좌를 비웁니다. 시간표 이름은 유지합니다.</small></span></label>
                </fieldset>
                <div class="impact-note" id="impact-note" hidden></div>
                <label class="confirm-impact" id="confirm-label" hidden><input type="checkbox" id="confirm-affected"><span id="confirm-text"></span></label>
                <p class="preserve-note">학생 계정과 개인 이수 목록은 두 방식 모두 유지됩니다.</p>
                <button class="button primary apply-import" id="apply-import" type="button" disabled>미리보기 내용 반영</button>
                <p class="admin-message" id="admin-message" role="status" aria-live="polite">파일을 선택하면 변경 내용을 미리 볼 수 있습니다.</p>
            </section>
            <section class="panel preview-panel" aria-labelledby="preview-title">
                <div class="panel-heading"><div><h2 id="preview-title">반영 전 미리보기</h2><p class="preview-description" id="preview-description">파일을 선택해 강좌와 변경 내용을 확인하세요.</p></div><span class="count-badge" id="preview-count" hidden></span></div>
                <div class="change-stats" id="change-stats" hidden></div>
                <div class="import-issues" id="import-issues" hidden></div>
                <div class="preview-empty" id="preview-empty"><span class="preview-grid-icon" aria-hidden="true"></span><strong>새 강좌 목록을 먼저 확인하세요</strong><p>파일을 읽는 동안에는 기존 강좌가 바뀌지 않습니다.</p></div>
                <div class="import-table-scroll" id="import-table-scroll" hidden><table class="import-table"><thead><tr><th>변경</th><th>과목명 / 학수번호</th><th>분반</th><th>교수</th><th>학점</th><th>구분 / 학년</th><th>수업 시간 / 강의실</th><th>개설</th></tr></thead><tbody id="import-rows"></tbody></table></div>
                <div class="preview-footer" id="preview-footer">미리보기 후 반영 버튼을 눌러야 저장됩니다.</div>
            </section>
        </div>
    </main>
</body>
</html>
