<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="theme-color" content="#203b3b">
    <title>대전시 · 대전대 전용 시간표</title>
    <link rel="stylesheet" href="assets/timetable.css?v=scroll-2">
    <script type="module" src="assets/timetable.js?v=scroll-2"></script>
</head>
<body>
    <header class="app-header timetable-header">
        <div class="timetable-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
            <button class="guide-button" id="open-guide" type="button" aria-haspopup="dialog" aria-label="이용 안내" title="이용 안내" disabled>?</button>
        </div>
        <div class="header-actions">
            <div class="timetable-account">
                <div class="session-controls" id="session-controls" hidden>
                    <span class="session-label">남은 시간</span>
                    <span class="session-remaining" id="session-remaining" role="timer" aria-label="로그인 남은 시간">--:--</span>
                    <button class="button secondary session-refresh" id="session-refresh" type="button" aria-label="로그인 시간 갱신" disabled>갱신</button>
                </div>
                <span id="student-summary" class="student-summary"></span>
                <button class="text-button affiliation-button" id="open-affiliation" type="button" hidden>소속 등록</button>
                <a href="mypage.jsp" class="text-button account-link">마이페이지</a>
                <a href="requests.jsp" class="text-button account-link">요청게시판</a>
            </div>
            <span id="completed-summary" class="completed-summary" hidden></span>
            <a href="admin.jsp" class="text-button admin-link" id="admin-link" hidden>개설강좌 관리</a>
            <div class="completed-controls">
                <span id="mentoring-progress" class="mentoring-progress" aria-live="polite" hidden></span>
                <button class="button secondary upload-button" id="open-completed" type="button" disabled>
                    <span class="document-icon" aria-hidden="true"></span>이수상황표 등록
                </button>
            </div>
            <button class="text-button logout-button" id="logout" type="button" disabled>로그아웃</button>
        </div>
    </header>

    <main class="app-main">
        <section class="filters" aria-label="강좌 검색 및 필터">
            <div class="filter-line filter-primary">
                <label class="search-field">
                    <span class="search-icon" aria-hidden="true"></span>
                    <input id="search" type="search" placeholder="과목명, 학수번호, 교수, 강의실 검색" aria-label="과목명, 학수번호, 교수, 강의실 검색" autocomplete="off">
                </label>
                <details class="filter-popup" id="category-filter"></details>
                <details class="filter-popup" id="year-filter"></details>
                <details class="filter-popup" id="day-filter"></details>
                <details class="filter-popup" id="period-filter"></details>
                <details class="filter-popup" id="credit-filter"></details>
                <details class="filter-popup" id="lecture-filter"></details>
                <details class="filter-popup" id="grading-filter"></details>
                <details class="filter-popup filter-end-action" id="saved-filters">
                    <summary><span id="saved-filter-caption">저장 필터</span></summary>
                    <div class="filter-menu saved-filter-menu">
                        <form id="save-filter-form">
                            <label for="save-filter-name" class="sr-only">필터 이름</label>
                            <input id="save-filter-name" type="text" class="text-input" placeholder="필터 이름" maxlength="40" required autocomplete="off">
                            <button type="submit" class="button secondary">저장</button>
                        </form>
                        <p id="save-filter-message" class="subtle" role="status" hidden></p>
                        <p id="saved-filters-empty" class="subtle">저장한 필터가 없습니다.</p>
                        <ul id="saved-filter-list" aria-label="저장한 필터"></ul>
                    </div>
                </details>
            </div>
            <div class="filter-line filter-secondary">
                <details class="filter-popup" id="building-filter"></details>
                <details class="filter-popup" id="department-filter"></details>
                <label class="toggle-label"><input id="hide-completed" type="checkbox" checked><span class="toggle-track" aria-hidden="true"></span><span>이수 과목 제외</span></label>
                <label class="toggle-label" title="이미 담은 과목을 다른 분반까지 숨깁니다."><input id="hide-selected" type="checkbox"><span class="toggle-track" aria-hidden="true"></span><span>담은 강좌 제외</span></label>
                <label class="toggle-label" title="지금 시간표의 과목이나 일정과 시간이 겹치는 강좌를 숨깁니다."><input id="hide-overlap" type="checkbox"><span class="toggle-track" aria-hidden="true"></span><span>빈 시간 강좌만</span></label>
                <label class="toggle-label"><input id="hide-other-departments" type="checkbox" checked><span class="toggle-track" aria-hidden="true"></span><span>타 학과 과목 숨기기</span></label>
                <label class="toggle-label"><input id="show-canceled" type="checkbox"><span class="toggle-track" aria-hidden="true"></span><span>폐강 강좌 표시</span></label>
                <button class="button secondary show-addable" id="show-addable" type="button" title="이수·담은·시간이 겹치는·타 학과·폐강 강좌를 한 번에 숨깁니다. 검색어와 다른 필터는 그대로 둡니다.">담을 수 있는 강좌만 보기</button>
                <button class="text-button filter-end-action" id="reset-filters" type="button">초기화</button>
            </div>
        </section>

        <div class="workspace" id="workspace">
            <section class="catalog-panel panel" id="catalog-panel" aria-labelledby="catalog-title">
                <div class="panel-heading catalog-heading">
                    <div class="heading-group"><h1 id="catalog-title">개설강좌</h1><%@ include file="/WEB-INF/jspf/catalog-term.jspf" %><span class="count-badge" id="catalog-count">0</span></div>
                    <button class="button secondary manual-event-button" id="new-manual-event" type="button" disabled><span aria-hidden="true">+</span>직접 일정 추가</button>
                </div>
                <div class="course-scroll" id="course-scroll" tabindex="0" aria-label="스크롤 가능한 개설강좌 목록">
                    <table class="course-table">
                        <caption class="sr-only">개설강좌를 비교하고 내 시간표에 추가합니다.</caption>
                        <thead><tr>
                            <th scope="col" class="pin-action"><span class="sr-only">시간표 선택</span></th>
                            <th scope="col" class="pin-identity"><button id="sort-name" type="button" class="sort-button">과목명 <span aria-hidden="true">↕</span></button></th>
                            <th scope="col">수업 시간</th><th scope="col">강의실</th><th scope="col">교수</th><th scope="col">이수구분</th>
                            <th scope="col" class="center">학년</th><th scope="col" class="center">학점</th>
                            <th scope="col">팀티칭</th>
                            <th scope="col">강의시수(이론·실습)</th><th scope="col">대표교수 소속</th><th scope="col">과목구분</th>
                            <th scope="col">모듈구분</th>
                            <th scope="col">비고</th><th scope="col" title="업로드한 엑셀 기준">수강제한인원 <small>엑셀 기준</small></th>
                        </tr></thead>
                        <tbody id="course-rows"></tbody>
                    </table>
                    <div class="list-message" id="list-message" role="status">강좌를 불러오는 중입니다.</div>
                </div>
                <div class="catalog-footer"><span id="catalog-result" class="subtle"></span><span class="subtle">＋로 강좌 시간표에 추가 · 좌우로 스크롤해 열 보기</span></div>
            </section>

            <div class="panel-divider" id="panel-divider" role="separator" tabindex="0" aria-orientation="vertical"
                 aria-label="개설강좌와 시간표 너비 조절" aria-controls="catalog-panel"
                 title="드래그 또는 좌우 방향키로 너비 조절 · 더블클릭으로 초기화"></div>

            <section class="schedule-panel panel" aria-labelledby="schedule-title">
                <h2 class="sr-only" id="schedule-title">내 시간표</h2>
                <div class="timetable-toolbar">
                    <div class="schedule-identity">
                        <select class="timetable-select" id="timetable-select" aria-label="저장한 시간표" aria-controls="week-container" disabled><option>내 시간표</option></select>
                        <span class="schedule-count" id="selected-course-count">총 0과목</span>
                    </div>
                    <div class="schedule-actions">
                        <div class="credit-total" id="credit-summary"><strong id="total-credits">0</strong><span>학점</span></div>
                        <button class="new-table-button" id="new-timetable" type="button" aria-label="새 시간표 만들기" disabled><span aria-hidden="true">+</span><span>새 시간표</span></button>
                        <div class="table-menu-wrap">
                            <button id="table-menu-button" class="icon-button" type="button" aria-label="시간표 관리" aria-controls="table-menu" aria-expanded="false" disabled>⋯</button>
                            <div id="table-menu" class="table-menu" hidden>
                                <button type="button" id="allow-overlap" class="table-overlap" role="switch" aria-checked="false">시간 겹침 허용<span class="toggle-track" aria-hidden="true"></span></button>
                                <button type="button" id="rename-timetable">이름 변경</button>
                                <button type="button" id="delete-timetable" class="danger-text">시간표 삭제</button>
                            </div>
                        </div>
                    </div>
                </div>
                <div class="week-container" id="week-container">
                    <div class="week-grid" id="week-grid" role="img" aria-label="요일과 교시별 시간표"></div>
                    <div class="day-layers" id="day-layers"></div>
                    <div class="empty-schedule" id="empty-schedule"><span class="empty-grid-icon" aria-hidden="true"></span><strong>나에게 맞는 시간표를 만들어 보세요</strong><span>강좌를 선택하거나 직접 일정을 추가하세요.</span></div>
                </div>
                <section class="untimed-events" id="untimed-events" aria-labelledby="untimed-title" hidden>
                    <h3 id="untimed-title">정해진 시간 없는 일정</h3>
                    <ul id="untimed-list" aria-labelledby="untimed-title"></ul>
                    <button class="untimed-more" id="show-untimed" type="button" hidden></button>
                </section>
                <button class="memo-bar" id="open-memo" type="button" aria-haspopup="dialog" disabled><strong>메모</strong><span id="memo-preview"></span></button>
                <div class="conflict-notice" id="conflict-notice" hidden><span aria-hidden="true">!</span><button type="button" id="show-conflicts"></button></div>
            </section>
        </div>
    </main>

    <div id="toast" class="toast" role="status" aria-live="polite" hidden></div>

    <dialog id="guide-dialog" class="dialog guide-dialog" aria-labelledby="guide-title">
        <div class="dialog-heading"><h2 id="guide-title" tabindex="-1" autofocus>시간표 만드는 방법</h2><button type="button" class="icon-button" data-close-dialog aria-label="이용 안내 닫기">×</button></div>
        <div class="guide-sections">
            <ol class="guide-steps">
                <li>과목명이나 교수 이름으로 검색하세요.</li>
                <li><strong>＋</strong>를 누르면 시간표에 담깁니다.</li>
                <li>과목을 누르면 자세한 정보가 나옵니다.</li>
            </ol>
            <p><strong>실제 수강신청은 아닙니다.</strong> 신청은 학교 시스템에서 하세요.</p>
            <p>찾는 과목이 안 보이면 <strong>타 학과 과목 숨기기</strong>를 꺼 보세요.</p>
            <p><strong>이수상황표</strong>를 등록하면 이미 들은 과목을 뺀 <strong>나만의 강좌 목록</strong>을 볼 수 있습니다. 등록 방법은 아래 더 알아보기에 있습니다.</p>
            <details class="guide-more" id="guide-more">
                <summary>더 알아보기</summary>
                <div class="guide-sections">
                    <section>
                        <h3>이미 들은 과목이 있다면 이수상황표를 등록하세요</h3>
                        <p>이미 이수한 과목이 강좌 목록에서 빠지고, 진로멘토링 횟수도 확인할 수 있습니다. <strong>아직 이수한 과목이 없는 신입생은 등록하지 않아도 됩니다.</strong></p>
                        <ol class="guide-path" aria-label="이수상황표 내려받는 순서"><li>대전대학교 포털</li><li>통합정보시스템</li><li>졸업자가진단</li><li>이수상황표</li><li>엑셀 버튼</li></ol>
                        <p>내려받은 파일을 화면 위쪽의 <strong>이수상황표 등록</strong>에 올리면 됩니다.</p>
                    </section>
                    <section>
                        <h3>신청 전에 학교 시스템에서 확인하세요</h3>
                        <p>강의 시간과 강의실은 바뀔 수 있습니다.</p>
                    </section>
                    <section>
                        <h3>찾는 과목이 안 보이나요?</h3>
                        <p>처음에는 다른 학과의 전공과 폐강 강좌가 숨겨져 있습니다. <strong>타 학과 과목 숨기기</strong>를 끄거나 <strong>폐강 강좌 표시</strong>를 켜 보세요.</p>
                    </section>
                    <section>
                        <h3>이런 기능도 있습니다</h3>
                        <ul>
                            <li><strong>저장 필터</strong> 자주 쓰는 검색 조건을 저장하고 불러옵니다.</li>
                            <li><strong>담은 강좌 제외</strong> 이미 담은 과목을 다른 분반까지 목록에서 숨깁니다.</li>
                            <li><strong>빈 시간 강좌만</strong> 지금 시간표와 시간이 겹치는 강좌를 숨깁니다.</li>
                            <li><strong>담을 수 있는 강좌만 보기</strong> 위 두 가지와 이수 과목, 타 학과, 폐강 강좌를 한 번에 숨깁니다.</li>
                            <li><strong>시간 겹침 허용</strong> 시간표의 ⋯ 메뉴에서 켜면 겹치는 강좌도 담을 수 있습니다.</li>
                            <li><strong>새 시간표</strong> 여러 개를 만들어 비교하고, 시간표마다 메모를 남깁니다.</li>
                            <li><strong>직접 일정 추가</strong> 아르바이트나 동아리 같은 일정도 넣을 수 있습니다.</li>
                        </ul>
                    </section>
                    <section>
                        <h3>로그인할 때 알아 두세요</h3>
                        <p>비밀번호 찾기 기능이 아직 없으니 잊지 않게 주의하세요. 30분 동안 쓰지 않으면 자동으로 로그아웃되고, 위쪽 <strong>갱신</strong> 버튼으로 시간을 늘릴 수 있습니다.</p>
                    </section>
                    <section>
                        <h3>의견을 마음껏 남겨 주세요</h3>
                        <p>원하는 기능, 디자인, 정보, 구성 등 무엇이든 <a href="requests.jsp">요청게시판</a>에 적어 주세요.<br>작성자는 익명으로 표시되고, 글은 본인과 관리자만 볼 수 있습니다.</p>
                        <p>이메일로 문의하기: <%@ include file="/WEB-INF/jspf/contact-email.jspf" %></p>
                    </section>
                </div>
            </details>
        </div>
        <div class="dialog-actions guide-actions"><button type="button" class="button primary" data-close-dialog>시작하기</button></div>
    </dialog>

    <dialog id="affiliation-dialog" class="dialog affiliation-dialog" aria-labelledby="affiliation-title">
        <form id="affiliation-form">
            <div class="dialog-heading"><h2 id="affiliation-title">소속 등록</h2><button type="button" class="icon-button" data-close-dialog aria-label="닫기">×</button></div>
            <p class="subtle">현재 단과대학과 학과·학부를 선택하세요.</p>
            <div class="affiliation-fields" data-affiliation-fields>
                <label><span class="field-label">단과대학</span><select class="text-input" name="college" required disabled></select></label>
                <label><span class="field-label">학과·학부</span><select class="text-input" name="departmentName" required disabled></select></label>
                <label hidden><span class="field-label">전공</span><select class="text-input" name="major" disabled></select></label>
            </div>
            <p id="affiliation-error" class="event-error" role="alert"></p>
            <div class="dialog-actions"><button type="button" class="button secondary" data-close-dialog>취소</button><button id="save-affiliation" class="button primary" type="submit" disabled>소속 저장</button></div>
        </form>
    </dialog>

    <dialog id="name-dialog" class="dialog name-dialog" aria-labelledby="name-dialog-title">
        <form id="name-form">
            <div class="dialog-heading"><h2 id="name-dialog-title">새 시간표</h2><button type="button" class="icon-button" data-close-dialog aria-label="닫기">×</button></div>
            <label class="field-label" for="timetable-name">시간표 이름</label>
            <input id="timetable-name" class="text-input" maxlength="40" required autocomplete="off" placeholder="예시 · 월요일 공강">
            <div class="dialog-actions"><button type="button" class="button secondary" data-close-dialog>취소</button><button type="submit" class="button primary" id="name-submit">만들기</button></div>
        </form>
    </dialog>

    <dialog id="memo-dialog" class="dialog memo-dialog" aria-labelledby="memo-title">
        <form id="memo-form">
            <div class="dialog-heading"><div><h2 id="memo-title">시간표 메모</h2><p class="subtle" id="memo-table-name"></p></div><button type="button" class="icon-button" data-close-memo aria-label="닫기">×</button></div>
            <textarea id="memo-text" class="text-input" maxlength="1000" rows="9" aria-labelledby="memo-title" aria-describedby="memo-count" placeholder="예시 · 수강신청 순서, 대체 과목, 확인할 내용"></textarea>
            <p class="memo-count subtle" id="memo-count"></p>
            <p id="memo-error" class="event-error" role="alert"></p>
            <div class="dialog-actions"><button type="button" class="button secondary" data-close-memo>취소</button><button type="submit" class="button primary">메모 저장</button></div>
        </form>
    </dialog>

    <dialog id="event-dialog" class="dialog event-dialog" aria-labelledby="event-title">
        <form id="event-form">
            <div class="dialog-heading"><div><h2 id="event-title">직접 일정 추가</h2><p class="subtle" id="event-table-name"></p></div><button type="button" class="icon-button" data-close-dialog aria-label="닫기">×</button></div>
            <label class="field-label" for="event-name">일정 이름</label>
            <input id="event-name" class="text-input" maxlength="120" required autocomplete="off" placeholder="예시 · 프로젝트 실습">
            <div class="event-fields">
                <label><span class="field-label">장소 (선택)</span><input id="event-classroom" class="text-input" maxlength="120" placeholder="예시 · 온라인"></label>
                <label><span class="field-label">교수 (선택)</span><input id="event-professor" class="text-input" maxlength="80"></label>
                <label><span class="field-label">학점</span><select id="event-credits" class="text-input">
                    <option value="0">0학점</option><option value="1">1학점</option><option value="2">2학점</option>
                    <option value="3">3학점</option><option value="4">4학점</option><option value="5">5학점</option>
                    <option value="6">6학점</option><option value="custom">직접 입력</option>
                </select></label>
                <label id="event-custom-credit-field" hidden><span class="field-label">직접 입력할 학점</span><input id="event-custom-credits" class="text-input" type="number" min="0" max="999.9" step="0.1" placeholder="예시 · 2.5" required disabled></label>
            </div>
            <label class="event-no-time"><input id="event-no-time" type="checkbox" aria-controls="event-time-fields">정해진 시간 없음</label>
            <div id="event-time-fields">
                <div class="event-times-heading"><h3>요일과 교시</h3><button id="event-add-time" class="button secondary" type="button">시간 추가</button></div>
                <div id="event-times"></div>
            </div>
            <p id="event-error" class="event-error" role="alert"></p>
            <div class="dialog-actions"><button type="button" class="button secondary" data-close-dialog>취소</button><button type="submit" class="button primary">일정 저장</button></div>
        </form>
    </dialog>

    <dialog id="course-dialog" class="dialog course-dialog" aria-labelledby="course-dialog-title">
        <div class="dialog-heading course-dialog-heading">
            <h2 id="course-dialog-title" tabindex="-1" autofocus>강좌 정보</h2>
            <div class="course-dialog-primary" id="course-dialog-primary"></div>
            <button type="button" class="icon-button" data-close-dialog aria-label="닫기">×</button>
        </div>
        <div id="course-dialog-body"></div>
        <div class="dialog-actions" id="course-dialog-actions"></div>
    </dialog>

    <dialog id="confirm-dialog" class="dialog name-dialog" aria-labelledby="confirm-title">
        <div class="dialog-heading"><h2 id="confirm-title"></h2><button type="button" class="icon-button" data-close-dialog aria-label="닫기">×</button></div>
        <p id="confirm-message"></p><div class="dialog-actions"><button type="button" class="button secondary" data-close-dialog>취소</button><button type="button" class="button primary" id="confirm-action">확인</button></div>
    </dialog>

    <dialog id="completed-dialog" class="dialog completed-dialog" aria-labelledby="completed-dialog-title">
        <div class="dialog-heading"><div><h2 id="completed-dialog-title">이수상황표 등록</h2><p class="completed-instructions">이미 이수한 과목을 강좌 목록에서 빼기 위한 기능입니다. 이수한 과목이 없는 신입생은 등록하지 않아도 됩니다.</p><p class="completed-instructions">대전대학교 포털 &gt; 통합정보시스템 &gt; 졸업자가진단 &gt; 이수상황표 &gt; 엑셀 다운로드 후 입력하세요.</p></div><button type="button" class="icon-button" data-close-dialog aria-label="이수상황표 등록 창 닫기">×</button></div>
        <label class="upload-zone" id="upload-zone"><span class="document-icon large" aria-hidden="true"></span><strong>이수상황표 엑셀 파일 선택</strong><span class="subtle">.xls 또는 .xlsx · 최대 5MB</span><input id="completed-file" type="file" accept=".xls,.xlsx" class="sr-only"></label>
        <p id="import-message" class="import-message" role="status"></p>
        <p class="mentoring-preview" id="mentoring-preview" hidden></p>
        <div id="completed-preview" hidden><div class="import-summary"><label><input type="checkbox" id="select-all-completed" checked> 전체 선택</label><span id="import-count"></span></div><div class="import-scroll"><table class="import-table"><thead><tr><th>선택</th><th>학수번호</th><th>과목명</th></tr></thead><tbody id="completed-rows"></tbody></table></div><p class="subtle import-note">반복 수강할 과목은 체크를 해제하세요. 선택한 학수번호의 모든 분반을 숨깁니다.</p></div>
        <div class="dialog-actions"><button class="text-button danger-text" id="clear-completed" type="button" hidden>등록 해제</button><span class="action-spacer"></span><button type="button" class="button secondary" data-close-dialog>닫기</button><button type="button" class="button primary" id="apply-completed" disabled>선택한 과목 등록</button></div>
    </dialog>
</body>
</html>
