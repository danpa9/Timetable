package kr.ac.dju.timetable.service;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;
import kr.ac.dju.timetable.dao.CatalogDao;
import kr.ac.dju.timetable.dao.CatalogDao.*;
import org.apache.poi.ss.usermodel.*;

public final class CourseWorkbookReader {
    public record Issue(String level, int row, String message) {}
    public record Result(Catalog catalog, String sheet, int headerRow, List<Issue> issues, int errorCount, int warningCount) {}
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
            Map<String, Integer> columns = new HashMap<>();
            int header = -1;
            for (int i = 0; i <= Math.min(10, sheet.getLastRowNum()); i++) {
                Map<String, Integer> found = headings(formatter, sheet.getRow(i));
                if (found.keySet().containsAll(List.of("code", "section", "name", "credits", "time", "offered"))) {
                    columns.putAll(found); header = i;
                    // 학교 양식은 교수명·학년 등이 두 번째 제목 행에 있습니다.
                    if (i < sheet.getLastRowNum()) headings(formatter, sheet.getRow(i + 1)).forEach(columns::putIfAbsent);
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
                    String professor = value(formatter, row, columns, "professor");
                    String category = value(formatter, row, columns, "category").replaceAll("\\s+", "");
                    text(professor, 80, "교수", false); text(category, 30, "이수구분", false);
                    String creditText = value(formatter, row, columns, "credits");
                    if (!creditText.matches("[0-9]{1,3}(\\.[0-9])?")) throw new IllegalArgumentException("학점은 0~999.9 범위의 숫자로 입력하세요.");
                    BigDecimal credits = new BigDecimal(creditText);
                    String year = value(formatter, row, columns, "year").replace("학년", "").strip();
                    Integer targetYear = null;
                    if (!year.isEmpty() && !Set.of("전체", "전", "전체학년").contains(year)) {
                        if (!year.matches("[1-6]")) throw new IllegalArgumentException("학년은 1~6 또는 전체로 입력하세요.");
                        targetYear = Integer.valueOf(year);
                    }
                    boolean offered = offered(value(formatter, row, columns, "offered"));
                    if (!value(formatter, row, columns, "canceled").isEmpty()) offered = false;
                    List<Meeting> meetings = meetings(value(formatter, row, columns, "time"));
                    if (meetings.isEmpty()) issue("warning", i + 1, code + " / " + section + ": 수업 시간이 미정입니다. 시간표에는 블록 없이 학점만 반영됩니다.");
                    if (professor.isEmpty()) issue("warning", i + 1, code + " / " + section + ": 담당 교수가 비어 있습니다.");
                    for (Meeting meeting : meetings) for (int period : meeting.periods()) maxPeriod = Math.max(maxPeriod, period);
                    courses.add(new Course(code, section, name, professor, credits, targetYear, category, offered, meetings));
                } catch (IllegalArgumentException error) { issue("error", i + 1, error.getMessage()); }
                if (courses.size() > 5_000) throw new AppException(400, "한 번에 5,000개 분반까지 등록할 수 있습니다.");
            }
            if (courses.isEmpty()) issue("error", header + 1, "등록할 강좌가 없습니다.");
            courses.sort(Comparator.comparing(Course::code).thenComparing(Course::section));
            return new Result(new Catalog(courses, maxPeriod), sheet.getSheetName(), header + 1, List.copyOf(issues), errors, warnings);
        } catch (AppException error) { throw error; }
        catch (Exception error) { throw new AppException(400, "엑셀을 읽지 못했습니다. 암호가 없는 .xls 또는 .xlsx 파일을 선택하세요."); }
    }

    private Map<String, Integer> headings(DataFormatter formatter, Row row) {
        Map<String, Integer> found = new HashMap<>();
        if (row == null) return found;
        for (int col = 0; col < Math.min(row.getLastCellNum(), 150); col++) {
            String text = formatter.formatCellValue(row.getCell(col)).replaceAll("\\s+", "");
            String key = switch (text) {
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
                default -> null;
            };
            if (key != null) found.put(key, col);
        }
        return found;
    }

    private String value(DataFormatter formatter, Row row, Map<String, Integer> columns, String key) {
        Integer column = columns.get(key);
        return row == null || column == null ? "" : formatter.formatCellValue(row.getCell(column)).strip();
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
                if (start < 1 || end > 20 || end < start) throw new IllegalArgumentException("교시는 1~20 범위로 입력하세요.");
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
