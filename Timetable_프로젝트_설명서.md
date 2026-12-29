# Timetable 프로젝트 설명서

**자바 기말 프로젝트 · 대전대학교 컴퓨터공학과 허지용**

## 1. 프로젝트 개요

Timetable은 대전대학교 학생이 개설강좌를 검색하고, 개인 이수 내역을 참고해 여러 시간표를 작성하는 웹 애플리케이션입니다. 학생은 강좌 목록과 시간표를 한 화면에서 비교할 수 있습니다. 관리자는 학교에서 내려받은 개설강좌 엑셀과 기존 목록의 차이를 미리 본 뒤 반영할 수 있습니다.

## 2. 주요 기능

| 화면 | 기능 |
|---|---|
| 회원가입·로그인 | 학번, 이름, 학년, 소속으로 가입합니다. 학번은 숫자 8자리로 입력하며, 비밀번호는 문자·숫자·특수기호를 각각 포함해 8자 이상 입력합니다. 로그인 후 상단에서 세션 잔여 시간을 확인하고 갱신할 수 있습니다. 기본 세션은 30분입니다. |
| 개설강좌 | 과목명, 학수번호, 교수, 강의실로 검색합니다. 이수구분·학년·요일·학점·수업 형태·성적평가·건물·개설학과를 필터링하고, 필터 조합에 이름을 붙여 저장할 수 있습니다. 이수 과목, 타 학과 제한 강좌, 시간표와 겹치는 강좌도 조건에 따라 숨길 수 있습니다. |
| 내 시간표 | 여러 시간표를 만들고 이름을 바꾸거나 삭제합니다. 강좌를 추가·제거하거나 같은 과목의 분반을 바꿉니다. 시간표별로 시간 겹침을 허용할 수 있고, 시간표에 담은 강좌와 직접 일정의 학점을 합산합니다. |
| 직접 일정 추가 | 요일과 교시, 일정 이름, 학점을 입력합니다. 장소와 교수는 선택 항목입니다. 정해진 시간이 없는 일정은 시간표 아래에 따로 표시하고 총 학점에는 포함합니다. |
| 이수상황표 등록 | 학교 포털에서 받은 이수상황표 엑셀을 올리고, 미리보기에서 등록할 과목을 선택합니다. 진로멘토링은 이수 횟수를 따로 표시하며, 이수 과목 제외 기능에서는 4회 이상부터 숨깁니다. |
| 개설강좌 관리 | 관리자 계정으로 개설강좌 엑셀을 선택하면 분반별 추가·변경·삭제를 미리 볼 수 있습니다. 같은 학기 갱신은 계속 개설되는 선택 분반을 유지합니다. 새 학기 교체는 시간표 이름과 직접 일정을 유지하면서 담아 둔 개설강좌를 비웁니다. |

개설강좌 표에서 추가 버튼과 과목명은 가로로 스크롤해도 왼쪽에 고정됩니다. 강좌 목록과 시간표 사이의 경계선을 움직여 두 영역의 너비를 조정할 수 있습니다. 시간표는 기본적으로 월~토요일과 1~9교시를 표시하며, 선택 강좌에 0교시나 범위 밖 교시가 있으면 필요한 구간까지 확장합니다.

## 3. 기술 구성과 주요 파일

| 구성 | 역할 | 주요 파일 |
|---|---|---|
| JSP·CSS·JavaScript | 화면과 필터, 시간표 격자, 엑셀 미리보기를 표시합니다. | `index.jsp`, `login.jsp`, `register.jsp`, `admin.jsp`, `assets/timetable.js`, `assets/catalog-filters.js` |
| Jakarta Servlet·Tomcat | 화면의 요청을 받아 로그인, 조회, 저장, 엑셀 업로드를 처리합니다. | `ApiServlet.java`, `AdminServlet.java`, `AuthFilter.java` |
| Java 서비스 | 개설강좌 엑셀을 읽고 강좌를 분류하며, 비밀번호와 멘토링 이수 내역을 처리합니다. | `CourseWorkbookReader.java`, `CatalogFilters.java`, `Passwords.java`, `Mentoring.java` |
| JDBC·MySQL | 계정, 개설 분반, 이수 과목, 시간표를 조회하고 저장합니다. | `Database.java`, `StudentDao.java`, `CatalogDao.java`, `WorkspaceDao.java`, `CatalogImportDao.java` |
| Maven | Java 소스를 컴파일하고 Tomcat에 배포할 WAR를 생성합니다. | `pom.xml` |

화면에서 요청을 보내면 Servlet이 로그인 상태와 입력값을 확인하고, DAO가 JDBC로 MySQL에 접근합니다. 비밀번호는 PBKDF2 해시로 저장합니다. 엑셀 파일은 Apache POI로 읽습니다. 관리자 업로드는 미리보기와 실제 반영이 분리되어 있으며, 반영은 DB 트랜잭션으로 처리합니다.

## 4. DB 설계

DB 이름은 `jsp_timetable`입니다. 초기 테이블은 `db/01_create_tables.sql`을 실행해 생성합니다.

| 테이블 | 기본키 | 저장 내용 |
|---|---|---|
| `student` | `student_id` | 학번, 비밀번호 해시, 이름, 학년, 소속, 역할, 멘토링 횟수 |
| `student_additional_major` | `student_id`, `college`, `department_name`, `major` | 학생별 복수전공·부전공 |
| `department` | `college`, `department_name`, `major` | 회원가입과 강좌 필터에 쓰는 소속 목록 |
| `course_section` | `course_code`, `section_no` | 분반별 과목명, 교수, 학점, 상태, 이수구분, 수강대상, 비고, 참고 정보 |
| `class_time` | `course_code`, `section_no`, `weekday`, `period_code` | 한 분반의 요일·교시와 강의실 |
| `completed_course` | `student_id`, `course_code` | 학생별 이수 과목의 학수번호 |
| `timetable` | `timetable_id` | 학생이 만든 시간표의 이름과 시간 겹침 허용 여부 |
| `timetable_item` | `timetable_id`, `course_code` | 시간표에 담은 강좌와 선택 분반 |
| `timetable_event` | `timetable_id`, `event_id` | 직접 만든 일정의 이름, 장소, 교수, 학점 |
| `timetable_event_time` | `timetable_id`, `event_id`, `weekday`, `start_period` | 직접 만든 일정의 요일과 시작·종료 교시 |

같은 과목에 여러 분반이 있어 `course_section`은 학수번호와 분반을 복합 기본키로 사용합니다. 한 분반이 여러 교시에 걸칠 수 있어 수업 시간은 `class_time`에 나누어 저장합니다. 한 학생은 여러 시간표를 가지고, 한 시간표에는 과목당 한 분반만 담을 수 있습니다.

## 5. 실행 방법

1. ZIP을 풀고 JDK 25 이상, Maven, Tomcat 10.1, MySQL 8을 준비합니다.
2. MySQL에서 `db/01_create_tables.sql`을 실행합니다. 이미 사용 중인 구버전 DB를 연결할 때는 `README.md`의 갱신 SQL 안내를 따릅니다.
3. Eclipse의 **File → Import → Maven → Existing Maven Projects**에서 압축을 푼 `Timetable` 폴더를 선택합니다.
4. Tomcat 실행 구성에 아래 환경 변수를 등록합니다. 사용자 이름과 비밀번호는 실행할 PC의 MySQL 계정 정보를 입력합니다.

   ```text
   TIMETABLE_DB_URL=jdbc:mysql://localhost:3306/jsp_timetable
   TIMETABLE_DB_USER=내_MySQL_사용자
   TIMETABLE_DB_PASSWORD=내_MySQL_비밀번호
   ```

5. Timetable 프로젝트를 Tomcat에 추가하고 서버를 시작합니다. [로컬 시간표 작업실](http://localhost:8080/Timetable/)에서 회원가입 후 사용합니다.

Eclipse 이외의 환경에서는 프로젝트 폴더에서 `mvn package`를 실행하고 `target`에 생성된 WAR를 Tomcat에 배포할 수 있습니다. 앱을 처음 실행하면 빈 강좌 테이블에 시연용 전공 분반 42개가 등록됩니다.

## 6. 시연 순서

1. 학생 계정을 만들어 로그인하고, 과목명으로 검색해 시간표에 강좌를 한 개 추가합니다.
2. **새 시간표**를 눌러 다른 이름으로 시간표를 만들고, 두 시간표를 전환해 각각의 강좌와 학점을 확인합니다.
3. **직접 일정 추가**로 요일과 교시가 있는 일정과 정해진 시간이 없는 일정을 각각 등록합니다.
4. 이수상황표 엑셀이 있으면 등록 창에서 미리보기로 확인한 뒤 원하는 과목을 저장합니다. **이수 과목 제외**를 켜고 목록의 변화를 확인합니다.
5. 관리자 시연에는 회원가입한 계정 하나가 필요합니다. MySQL에서 아래의 `관리자_학번`을 해당 학번으로 바꿔 실행하고, 그 계정으로 다시 로그인합니다. **개설강좌 관리**에서 전체 개설강좌 엑셀을 선택해 추가·변경·삭제 내역을 먼저 확인합니다.

   ```sql
   UPDATE jsp_timetable.student
   SET role = 'ADMIN'
   WHERE student_id = '관리자_학번';
   ```

## 7. 제출본 구성

ZIP에는 Eclipse 프로젝트 설정, JSP·Java 소스와 화면 자산, Maven 설정, 초기 DB 및 갱신 SQL과 실행 문서가 들어 있습니다. 시연은 실행할 PC에서 만든 계정과 DB를 사용합니다. 학교 엑셀로 업로드 기능을 시연하려면 해당 자료를 별도로 준비합니다.
