# Timetable

JSP와 MySQL을 사용하는 시간표 작성 프로젝트입니다. 학생이 개설강좌를 검색하고 여러 시간표를 저장할 수 있습니다. 개인 이수상황표는 선택한 과목의 학수번호를 저장하며, 관리자는 개설강좌 엑셀을 미리 확인하고 DB에 반영할 수 있습니다.

## 실행 방법

1. JDK 25 이상, Maven, Tomcat 10.1, MySQL 8을 준비합니다.
2. 새 MySQL 서버에서는 `db/01_create_tables.sql`을 실행합니다. 기존 DB에서는 `db/03_add_timetable_events.sql`을 실행해 직접 일정 저장용 테이블을 추가합니다. `student.role`이 없는 이전 DB를 옮기는 경우에는 `db/02_add_admin_role.sql`도 실행합니다.
3. Tomcat에 `TIMETABLE_DB_URL`, `TIMETABLE_DB_USER`, `TIMETABLE_DB_PASSWORD`를 설정합니다. 예시 접속 주소는 `jdbc:mysql://localhost:3306/jsp_timetable`입니다. Eclipse에서 실행할 경우 Tomcat 실행 구성의 환경 변수로 설정할 수 있습니다.
4. Eclipse에서 기존 Maven 프로젝트로 가져와 Tomcat에 추가하거나, `mvn package`로 빌드해 `target`에 생성된 WAR를 배포합니다. Eclipse의 기본 프로젝트 주소는 `http://localhost:8080/Timetable/`입니다. WAR를 직접 배포하는 경우 컨텍스트 경로는 배포 설정에 따릅니다.
5. 페이지에서 회원가입합니다. 개설 분반 테이블이 비어 있는 경우 앱이 프로젝트에 포함된 초기 강좌를 등록합니다.

## 직접 일정과 교시

프로젝트처럼 요일과 교시가 정해지지 않은 일정은 **직접 일정 추가**에서 **정해진 시간 없음**을 선택합니다. 저장하면 선택한 시간표 아래 목록에 표시되고 총 학점에 합산됩니다.

1~9교시의 시각 표시는 대전대학교 학사지원실의 2026학년도 하계 계절수업 안내에 공개된 교시 구간을 기본으로 사용합니다. 교시 시각은 `src/main/webapp/assets/timetable.js`의 `periodHours`에서 관리합니다. 시각이 등록되지 않은 교시는 교시 번호만 표시합니다. [대전대학교 학점교류 안내](https://yddh2006.u1.ac.kr/u1/community/academic.do?articleNo=76541&attachNo=51554&mode=download#page=1)

## 관리자 지정과 강좌 갱신

회원가입한 계정의 기본 역할은 `STUDENT`입니다. 관리자로 지정할 계정으로 먼저 가입한 후 MySQL에서 아래 예시의 학번을 실제 학번으로 바꾸어 실행합니다.

```sql
UPDATE jsp_timetable.student SET role = 'ADMIN' WHERE student_id = '관리자_학번';
```

관리자는 상단의 **개설강좌 관리**에서 해당 학기의 전체 엑셀 파일을 선택하고 변경 사항을 미리 본 뒤 반영합니다. 같은 학기 갱신은 계속 개설되는 분반의 선택을 유지합니다. 새 학기 교체는 시간표 이름을 남겨 두고 선택 강좌를 비웁니다. 두 방식 모두 학생 계정, 개인 이수 목록, 직접 추가한 일정을 유지합니다.

다른 PC에 저장된 계정, 시간표, 이수 목록, 갱신한 강좌까지 옮기려면 기존 MySQL DB를 백업하고 새 PC에 복원합니다.
