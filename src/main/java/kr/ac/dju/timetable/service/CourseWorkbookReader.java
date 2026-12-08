package kr.ac.dju.timetable.service;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;
import kr.ac.dju.timetable.dao.CatalogDao.Catalog;
import kr.ac.dju.timetable.dao.CatalogDao.Course;
import kr.ac.dju.timetable.dao.CatalogDao.Meeting;
import kr.ac.dju.timetable.model.CourseSource;
import org.apache.poi.ss.usermodel.*;

public final class CourseWorkbookReader {
    public record Issue(String level, int row, String message) {}
    public record Result(Catalog catalog, String sheet, int headerRow, List<Issue> issues, int errorCount,
                         int warningCount) {}

    private static final int COLUMN_LIMIT = 150;
    private static final Pattern HEADER_WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern MEETING = Pattern.compile("([월화수목금토일])(?:요일)?\\(([^)]*)\\)");
    private final List<Issue> issues = new ArrayList<>();
    private int errors, warnings;

    public Result read(byte[] bytes) {
        issues.clear(); errors = 0; warnings = 0;
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (workbook.getNumberOfSheets() == 0) throw new AppException(400, "시트가 없는 엑셀 파일입니다.");
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > 10_000) throw new AppException(400, "첫 시트는 10,000행 이하로 준비하세요.");
            DataFormatter formatter = new DataFormatter(Locale.KOREA);
            formatter.setUseCachedValuesForFormulaCells(true);
            Map<String, Integer> columns = new HashMap<>();
            int header = -1;
            for (int i = 0; i <= Math.min(10, sheet.getLastRowNum()); i++) {
                Map<String, Integer> found = headings(formatter, sheet.getRow(i));
                if (found.keySet().containsAll(List.of("code", "section", "name", "credits", "time", "offered"))) {
                    columns.putAll(found);
                    header = i;
                    Row second = sheet.getRow(i + 1);
                    if (!hasCourseIdentity(formatter, second, columns)) {
                        headings(formatter, second).forEach(columns::putIfAbsent);
                        mergedHeadings(formatter, sheet, i, columns);
                    }
                    break;
                }
            }
            if (header < 0) throw new AppException(400, "첫 11행에서 학수번호·분반·과목명·학점·시간표·개설구분 제목을 찾지 못했습니다.");
            List<Course> courses = new ArrayList<>();
            Set<String> keys = new HashSet<>();
            int maxPeriod = 9;
            for (int i = header + 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                String code = value(formatter, row, columns, "code");
                String section = value(formatter, row, columns, "section");
                String name = value(formatter, row, columns, "name");
                if (code.isEmpty() && section.isEmpty() && name.isEmpty()) continue;
                try {
                    identifier(code, 32, "학수번호"); identifier(section, 16, "분반");
                    text(name, 120, "과목명", true);
                    if (!keys.add(code + ":" + section)) throw new IllegalArgumentException("학수번호와 분반이 중복됩니다: " + code + " / " + section);
                    CourseSource source = sourceFields(formatter, row, columns);
                    String professor = value(formatter, row, columns, "professor");
                    String category = rawValue(formatter, row, columns.get("category"));
                    text(professor, 80, "교수", false);
                    if (category.codePointCount(0, category.length()) > 30) throw new IllegalArgumentException("이수구분의 길이를 확인하세요.");
                    text(HEADER_WHITESPACE.matcher(category).replaceAll(""), 30, "이수구분", false);
                    String creditText = source.creditsText().strip();
                    if (!creditText.matches("[0-9]{1,3}(\\.[0-9])?")) throw new IllegalArgumentException("학점은 0~999.9 범위의 숫자로 입력하세요.");
                    BigDecimal credits = new BigDecimal(creditText);
                    String year = source.targetYearText().replace("학년", "").strip();
                    Integer targetYear = null;
                    if (!year.isEmpty() && !Set.of("전체", "전", "전체학년").contains(year)) {
                        if (!year.matches("[1-6]")) throw new IllegalArgumentException("학년은 1~6 또는 전체로 입력하세요.");
                        targetYear = Integer.valueOf(year);
                    }
                    boolean offered = offered(source.offeredText().strip());
                    if (!source.canceledText().isBlank()) offered = false;
                    List<Meeting> meetings = meetings(source.timetable().strip());
                    if (meetings.isEmpty()) issue("warning", i + 1, code + " / " + section + ": 수업 시간이 미정입니다. 시간표에는 블록 없이 학점만 반영됩니다.");
                    if (professor.isEmpty()) issue("warning", i + 1, code + " / " + section + ": 담당 교수가 비어 있습니다.");
                    for (Meeting meeting : meetings) for (int period : meeting.periods()) maxPeriod = Math.max(maxPeriod, period);
                    courses.add(new Course(code, section, name, professor, credits, targetYear, category, offered, meetings, source));
                } catch (IllegalArgumentException error) { issue("error", i + 1, error.getMessage()); }
                if (courses.size() > 5_000) throw new AppException(400, "한 번에 5,000개 분반까지 등록할 수 있습니다.");
            }
            if (courses.isEmpty()) issue("error", header + 1, "등록할 강좌가 없습니다.");
            courses.sort(Comparator.comparing(Course::code).thenComparing(Course::section));
            return new Result(new Catalog(courses, maxPeriod), sheet.getSheetName(), header + 1, List.copyOf(issues),
                    errors, warnings);
        } catch (AppException error) { throw error; }
        catch (Exception error) { throw new AppException(400, "엑셀을 읽지 못했습니다. 암호가 없는 .xls 또는 .xlsx 파일을 선택하세요."); }
    }

    private Map<String, Integer> headings(DataFormatter formatter, Row row) {
        Map<String, Integer> found = new HashMap<>();
        if (row == null) return found;
        for (int col = 0; col < Math.min(row.getLastCellNum(), COLUMN_LIMIT); col++) {
            String key = switch (heading(formatter, row, col)) {
                case "학수번호" -> "code";
                case "분반" -> "section";
                case "과목명", "강좌명" -> "name";
                case "학점" -> "credits";
                case "시간표", "수업시간" -> "time";
                case "개설구분", "개설유무", "개설여부" -> "offered";
                case "대표교수", "교수명", "교수", "담당교수" -> "professor";
                case "학년", "대상학년", "이수학년" -> "year";
                case "이수구분" -> "category";
                case "폐강일자" -> "canceled";
                case "개설대학" -> "offeringCollege";
                case "개설학부(과)" -> "offeringDepartment";
                case "개설학과(전공)" -> "offeringMajor";
                case "성적평가구분" -> "gradeEvaluation";
                case "강의평가유형" -> "lectureType";
                case "팀티칭여부" -> "teamTeachingFlag";
                case "핵심역량" -> "coreCompetency";
                case "수업진행구분" -> "deliveryType";
                case "패스과목여부" -> "passFlag";
                case "교직과목여부" -> "teachingFlag";
                case "수강대상구분" -> "audienceType";
                case "교양/전공대영역" -> "area";
                case "교양/전공소영역" -> "subarea";
                case "세부영역" -> "detailArea";
                case "비고" -> "remarks";
                case "강의계획서" -> "syllabusFlag";
                case "강좌미리보기" -> "coursePreview";
                case "수강제한인원" -> "enrollmentLimit";
                case "강의평가여부" -> "lectureEvaluationFlag";
                case "과목구분" -> "courseType";
                case "모듈구분" -> "moduleFlag";
                default -> null;
            };
            if (key != null) found.put(key, col);
        }
        return found;
    }

    private void mergedHeadings(DataFormatter formatter, Sheet sheet, int header, Map<String, Integer> columns) {
        Row first = sheet.getRow(header);
        Row second = sheet.getRow(header + 1);
        for (var merge : sheet.getMergedRegions()) {
            int start = merge.getFirstColumn();
            int last = Math.min(merge.getLastColumn(), COLUMN_LIMIT - 1);
            if (merge.getFirstRow() != header || start >= last) continue;

            String label = heading(formatter, first, start);
            if (label.equals("교양/전공소영역")) {
                columns.putIfAbsent("detailArea", start + 1);
            } else if (merge.getLastRow() == header) {
                for (int col = start; col <= last; col++) {
                    String subheading = heading(formatter, second, col);
                    String key = switch (label + "/" + subheading) {
                        case "개설학과정보/대학" -> "offeringCollege";
                        case "개설학과정보/학부(과)" -> "offeringDepartment";
                        case "개설학과정보/학과(전공)" -> "offeringMajor";
                        case "강의시수/이론" -> "theoryHours";
                        case "강의시수/실습" -> "practiceHours";
                        case "대표교수/소속" -> "professorAffiliation";
                        default -> null;
                    };
                    if (key != null) columns.putIfAbsent(key, col);
                }
            }
        }
    }

    private boolean hasCourseIdentity(DataFormatter formatter, Row row, Map<String, Integer> columns) {
        return !value(formatter, row, columns, "code").isEmpty()
                || !value(formatter, row, columns, "section").isEmpty()
                || !value(formatter, row, columns, "name").isEmpty();
    }

    private String heading(DataFormatter formatter, Row row, int column) {
        return HEADER_WHITESPACE.matcher(rawValue(formatter, row, column)).replaceAll("");
    }

    private CourseSource sourceFields(DataFormatter formatter, Row row, Map<String, Integer> columns) {
        return new CourseSource(
                rawValue(formatter, row, columns.get("credits")),
                rawValue(formatter, row, columns.get("offered")),
                rawValue(formatter, row, columns.get("canceled")),
                rawValue(formatter, row, columns.get("time")),
                rawValue(formatter, row, columns.get("year")),
                rawValue(formatter, row, columns.get("offeringCollege")),
                rawValue(formatter, row, columns.get("offeringDepartment")),
                rawValue(formatter, row, columns.get("offeringMajor")),
                rawValue(formatter, row, columns.get("gradeEvaluation")),
                rawValue(formatter, row, columns.get("lectureType")),
                rawValue(formatter, row, columns.get("teamTeachingFlag")),
                rawValue(formatter, row, columns.get("coreCompetency")),
                rawValue(formatter, row, columns.get("deliveryType")),
                rawValue(formatter, row, columns.get("passFlag")),
                rawValue(formatter, row, columns.get("teachingFlag")),
                rawValue(formatter, row, columns.get("audienceType")),
                rawValue(formatter, row, columns.get("area")),
                rawValue(formatter, row, columns.get("subarea")),
                rawValue(formatter, row, columns.get("detailArea")),
                rawValue(formatter, row, columns.get("remarks")),
                rawValue(formatter, row, columns.get("syllabusFlag")),
                rawValue(formatter, row, columns.get("theoryHours")),
                rawValue(formatter, row, columns.get("practiceHours")),
                rawValue(formatter, row, columns.get("professorAffiliation")),
                rawValue(formatter, row, columns.get("courseType")),
                rawValue(formatter, row, columns.get("moduleFlag")),
                rawValue(formatter, row, columns.get("lectureEvaluationFlag")),
                rawValue(formatter, row, columns.get("coursePreview")),
                rawValue(formatter, row, columns.get("enrollmentLimit")));
    }

    private String value(DataFormatter formatter, Row row, Map<String, Integer> columns, String key) {
        return rawValue(formatter, row, columns.get(key)).strip();
    }

    private String rawValue(DataFormatter formatter, Row row, Integer column) {
        if (row == null || column == null) return "";
        return formatter.formatCellValue(row.getCell(column));
    }
    private void identifier(String value, int max, String label) {
        if (value.isEmpty() || value.length() > max || !value.matches("[A-Za-z0-9_-]+")) throw new IllegalArgumentException(label + "는 영문·숫자·밑줄·하이픈으로 입력하세요.");
    }
    private void text(String value, int max, String label, boolean required) {
        if ((required && value.isEmpty()) || value.codePointCount(0, value.length()) > max || value.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException(label + "의 길이와 내용을 확인하세요.");
    }
    private boolean offered(String value) {
        String normalized = value.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (Set.of("○", "◯", "O", "Y", "1", "TRUE", "개설", "예", "정상").contains(normalized)) return true;
        if (Set.of("", "X", "×", "N", "0", "FALSE", "폐강", "미개설", "아니오", "-").contains(normalized)) return false;
        throw new IllegalArgumentException("개설구분 값을 확인하세요: " + value);
    }
    private List<Meeting> meetings(String raw) {
        if (Set.of("", "미정", "시간미정", "온라인", "비대면", "이러닝").contains(raw.replaceAll("\\s+", ""))) return List.of();
        raw = raw.replace('（', '(').replace('）', ')').replace('：', ':').replace('，', ',');
        var matcher = MEETING.matcher(raw);
        List<Meeting> meetings = new ArrayList<>(); Set<String> occupied = new HashSet<>();
        String room = ""; int cursor = 0;
        while (matcher.find()) {
            String prefix = raw.substring(cursor, matcher.start()).strip();
            int colon = prefix.lastIndexOf(':');
            if (colon >= 0) {
                room = prefix.substring(0, colon).replaceFirst("^[,;/\\s]+", "").strip();
                text(room, 120, "강의실", false);
                prefix = prefix.substring(colon + 1);
            }
            if (!prefix.matches("[,;/\\s]*")) throw new IllegalArgumentException("수업 시간 형식을 확인하세요. 예: 강의실:월(1,2),수(3)");
            int day = "월화수목금토일".indexOf(matcher.group(1)) + 1;
            TreeSet<Integer> periods = new TreeSet<>();
            for (String token : matcher.group(2).replace("교시", "").split(",", -1)) {
                String[] range = token.strip().split("\\s*[-~–]\\s*", -1);
                if (range.length > 2 || !range[0].matches("[0-9]{1,2}") || (range.length == 2 && !range[1].matches("[0-9]{1,2}"))) throw new IllegalArgumentException("교시 형식을 확인하세요. 예: 1,2 또는 1-3");
                int start = Integer.parseInt(range[0]); int end = range.length == 2 ? Integer.parseInt(range[1]) : start;
                if (end > 20 || end < start) throw new IllegalArgumentException("교시는 0~20 범위로 입력하세요.");
                for (int period = start; period <= end; period++) {
                    if (!occupied.add(day + ":" + period)) throw new IllegalArgumentException("동일 요일·교시가 중복됩니다.");
                    periods.add(period);
                }
            }
            final String selectedRoom = room;
            Meeting existing = meetings.stream().filter(m -> m.day() == day && m.room().equals(selectedRoom)).findFirst().orElse(null);
            if (existing == null) meetings.add(new Meeting(day, new ArrayList<>(periods), room));
            else { existing.periods().addAll(periods); existing.periods().sort(Integer::compareTo); }
            cursor = matcher.end();
        }
        if (meetings.isEmpty() || !raw.substring(cursor).matches("[,;/\\s]*")) throw new IllegalArgumentException("해석할 수 없는 수업 시간이 있습니다. 예: 강의실:월(1,2),수(3)");
        meetings.sort(Comparator.comparingInt(Meeting::day).thenComparing(Meeting::room));
        return meetings;
    }
    private void issue(String level, int row, String message) {
        if (level.equals("error")) errors++; else warnings++;
        if (issues.size() < 100) issues.add(new Issue(level, row, message));
    }
}
