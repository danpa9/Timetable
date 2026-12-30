<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>개인정보 안내 · 대전시</title>
    <link rel="stylesheet" href="assets/timetable.css?v=brand-1">
    <link rel="stylesheet" href="assets/auth.css?v=privacy-2">
</head>
<body class="auth-body">
    <main class="auth-layout privacy-layout">
        <div class="timetable-brand auth-brand">
            <%@ include file="/WEB-INF/jspf/site-brand.jspf" %>
        </div>
        <article class="auth-card privacy-card">
            <h1>개인정보 안내</h1>
            <p class="auth-description">대전시(대전대 전용 시간표)는 학생이 개인적으로 만들어 운영하는 서비스이며, 대전대학교의 공식 서비스가 아닙니다.</p>

            <h2>저장하는 정보와 이유</h2>
            <dl>
                <div><dt>가입할 때</dt><dd>아이디, 닉네임, 학년, 소속, 비밀번호. 학번이나 실명은 요구하지 않지만, 아이디나 닉네임에 직접 적으면 그대로 저장됩니다. 계정을 구분하고 학년과 전공에 맞는 강좌를 보여 주는 데 씁니다. 비밀번호는 원래 값을 알 수 없게 바꾸어 저장합니다.</dd></div>
                <div><dt>이용할 때</dt><dd>복수전공·부전공, 이수 과목, 멘토링 횟수, 시간표와 메모, 직접 추가한 일정, 요청 글. 저장한 내용을 다시 보여 주고 요청을 처리하는 데 씁니다.</dd></div>
                <div><dt>접속 기록</dt><dd>접속한 IP 주소, 시각, 요청한 주소. 오류와 비정상적인 접속을 확인하는 데 씁니다.</dd></div>
            </dl>
            <p>로그인을 유지하는 쿠키를 쓰고, 필터 같은 화면 설정은 이용하는 브라우저에만 저장합니다. 광고나 이용자 추적에는 쓰지 않습니다.</p>

            <h2>보관 기간</h2>
            <ul>
                <li>계정과 저장한 내용: 삭제를 요청할 때까지</li>
                <li>접속 기록: 최대 30일</li>
                <li>백업: 만든 뒤 약 2주. 서버와 운영자의 PC(국내)에 보관합니다. 삭제한 정보도 이 기간에는 백업에 남아 있을 수 있습니다.</li>
            </ul>

            <h2>보관하는 곳</h2>
            <p>정보를 다른 곳에 팔거나 제공하지 않습니다. 다만 해외에 있는 서버를 빌려 쓰므로, 위의 정보가 모두 국외에 보관됩니다.</p>
            <dl>
                <div><dt>서버 업체</dt><dd>Amazon Web Services, Inc. (<a href="https://aws.amazon.com/privacy/" target="_blank" rel="noopener">개인정보 안내</a>)</dd></div>
                <div><dt>나라</dt><dd>호주(시드니)</dd></div>
                <div><dt>옮기는 때와 방법</dt><dd>가입하거나 이용할 때 암호화된 연결(HTTPS)로 전송</dd></div>
                <div><dt>목적과 기간</dt><dd>서버와 데이터 보관, 위의 보관 기간과 같음</dd></div>
            </dl>
            <p>원하지 않으면 가입하지 않을 수 있습니다. 이 경우 시간표를 저장하는 이 서비스는 이용할 수 없습니다.</p>

            <h2>확인·수정·삭제</h2>
            <p>학년, 전공, 비밀번호는 마이페이지에서 바꿀 수 있습니다. 닉네임을 고치거나 계정을 삭제하려면 로그인한 뒤 요청게시판에 남겨 주세요. 요청 글의 작성자는 번호로만 표시되지만, 이런 요청을 처리할 때는 운영자가 어떤 계정인지 확인합니다.</p>
            <p>로그인할 수 없거나 다른 사람이 내 학번이나 이름을 쓰고 있다면 <%@ include file="/WEB-INF/jspf/contact-email.jspf" %>으로 알려 주세요. 본인인지 확인한 뒤 처리합니다.</p>

            <p class="privacy-date">시행일: 2026년 12월 30일</p>
            <p class="auth-switch"><a href="${empty sessionScope.studentId ? 'register.jsp' : 'mypage.jsp'}">${empty sessionScope.studentId ? '회원가입으로 돌아가기' : '마이페이지로 돌아가기'}</a></p>
        </article>
    </main>
</body>
</html>
