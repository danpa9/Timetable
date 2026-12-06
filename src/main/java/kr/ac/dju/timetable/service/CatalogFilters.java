package kr.ac.dju.timetable.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import kr.ac.dju.timetable.dao.CatalogDao.Course;
import kr.ac.dju.timetable.dao.CatalogDao.Meeting;
import kr.ac.dju.timetable.model.Department;

/** Computes list-filter values while leaving the course's stored workbook fields intact. */
public final class CatalogFilters {
    public enum TargetKind { COLLEGE, ACADEMIC_UNIT, CROSS_RECOGNITION, RESTRICTED, INFORMATIONAL, UNKNOWN }
    public record RemarkTarget(TargetKind kind, String label, String key) {}
    public record Values(String category, String area, String subarea, String lectureType, String gradeEvaluation,
                         List<String> buildings, List<RemarkTarget> remarkTargets) {}
    private record Area(String label, Set<String> subareas) {}

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern BUILDING_NUMBER = Pattern.compile("\\(([0-9]+)호관\\)");
    private static final Pattern CROSS_RECOGNITION = Pattern.compile("교양-전공\\(([^()]+)\\)상호인정과목");
    private static final Pattern ACADEMIC_GROUP = Pattern.compile("([^()]+)\\(([^()]+)\\)");
    private static final Set<String> INFORMATIONAL_NOTES = Set.of(
            "특별반", "모듈(온라인)강좌", "이론합반강좌", "담당교수병가로인한팀티칭", "DSC공유대학강좌",
            "산업체요구형캡스톤디자인", "4차산업융합형", "전공심화형", "창업비즈니스형", "맥센터2층데크");
    private static final Map<String, Area> LIBERAL_AREAS = Map.of(
            "리버럴아츠기본", new Area("리버럴아츠 기본", Set.of("기초학업", "혜화인성", "균형중점")),
            "리버럴아츠핵심", new Area("리버럴아츠 핵심", Set.of("인문학", "사회과학", "자연과학")));

    private final Map<String, RemarkTarget> colleges = new LinkedHashMap<>();
    private final Map<String, RemarkTarget> academicUnits = new LinkedHashMap<>();
    private final Map<String, List<String>> aliases = new LinkedHashMap<>();

    public CatalogFilters(List<Department> departments, Map<String, List<String>> aliases) {
        for (Department department : departments) {
            registerName(colleges, department.college(), TargetKind.COLLEGE);
            registerName(academicUnits, department.departmentName(), TargetKind.ACADEMIC_UNIT);
            registerName(academicUnits, department.major(), TargetKind.ACADEMIC_UNIT);
        }
        aliases.forEach((name, values) -> this.aliases.put(normalizeName(name), List.copyOf(values)));
    }

    public Values classify(Course course) {
        var source = course.source();
        String category = category(course.category(), source.teachingFlag());
        Area area = category.equals("교양") ? LIBERAL_AREAS.get(compact(source.area())) : null;
        String subarea = compact(source.subarea());
        String areaLabel = area == null ? "" : area.label();
        String subareaLabel = area != null && area.subareas().contains(subarea) ? subarea : "";
        List<String> buildings = course.meetings().isEmpty()
                ? List.of("강의실 없음")
                : course.meetings().stream().map(Meeting::room).map(this::building).distinct().toList();
        return new Values(category, areaLabel, subareaLabel, lectureType(source.lectureType()),
                gradeEvaluation(source.gradeEvaluation(), source.passFlag()), buildings, remarkTargets(source.remarks()));
    }

    private String category(String source, String teachingFlag) {
        if (compact(teachingFlag).equals("○")) return "교직과목";
        return switch (compact(source)) {
            case "전공필수(기초)" -> "전공필수";
            case "전공필수", "전공선택", "교양", "일반선택", "교직과목" -> compact(source);
            default -> source;
        };
    }

    private String lectureType(String value) {
        return switch (compact(value)) {
            case "이론(오프라인)", "이론+실기(오프라인)", "실기(오프라인)" -> "오프라인";
            case "블랜디드러닝(혼합)" -> "블렌디드";
            case "사이버강의" -> "사이버강의";
            case "모듈(온라인)", "이론(온라인)" -> "온라인";
            default -> "미분류";
        };
    }

    private String gradeEvaluation(String value, String passFlag) {
        if (compact(passFlag).equals("○")) return "P·NP";
        return switch (compact(value)) {
            case "상대평가", "상대평가(A30%)" -> "상대평가";
            case "절대평가" -> "절대평가";
            default -> "미분류";
        };
    }

    private String building(String room) {
        String name = compact(room);
        var number = BUILDING_NUMBER.matcher(name);
        if (number.find()) return number.group(1) + "호관";
        if (name.startsWith("맥센터")) return "맥센터";
        if (name.startsWith("운동장")) return "운동장";
        if (name.startsWith("둔산캠퍼스")) return "둔산캠퍼스";
        if (name.equals("미배정")) return "미배정";
        return "기타";
    }

    private List<RemarkTarget> remarkTargets(String remark) {
        if (remark.isBlank()) return List.of();
        // Check the whole alias before interpreting slash as a separator.
        List<RemarkTarget> names = resolveNames(remark);
        if (!names.isEmpty()) return names;
        return splitTargets(remark).stream().flatMap(part -> classifyTarget(part).stream()).distinct().toList();
    }

    private List<RemarkTarget> classifyTarget(String text) {
        String label = text.strip();
        String value = compact(label);
        if (value.contains("외국인학생") || value.startsWith("혜화커뮤니티칼리지전용")
                || value.startsWith("HRC입소생수강") || value.startsWith("조기취업자전용")) {
            return List.of(new RemarkTarget(TargetKind.RESTRICTED, label, ""));
        }
        if (INFORMATIONAL_NOTES.contains(value) || value.startsWith("구)")
                || value.startsWith("대전시연합교양대학교과목") || value.startsWith("학점교류원격강좌")) {
            return List.of(new RemarkTarget(TargetKind.INFORMATIONAL, label, ""));
        }
        var cross = CROSS_RECOGNITION.matcher(value);
        if (cross.matches()) {
            return splitTargets(cross.group(1)).stream()
                    .flatMap(name -> academicTargets(name, TargetKind.CROSS_RECOGNITION).stream()).toList();
        }
        List<RemarkTarget> direct = resolveNames(label);
        if (!direct.isEmpty()) return direct;
        var group = ACADEMIC_GROUP.matcher(label);
        if (group.matches() && academicUnits.containsKey(normalizeName(group.group(1)))) {
            return splitTargets(group.group(2)).stream()
                    .flatMap(name -> academicTargets(name, TargetKind.ACADEMIC_UNIT).stream()).toList();
        }
        return List.of(new RemarkTarget(TargetKind.UNKNOWN, label, ""));
    }

    private List<RemarkTarget> academicTargets(String name, TargetKind kind) {
        List<RemarkTarget> found = resolveNames(name).stream()
                .filter(target -> target.kind() == TargetKind.ACADEMIC_UNIT)
                .map(target -> new RemarkTarget(kind, target.label(), target.key())).toList();
        return found.isEmpty() ? List.of(new RemarkTarget(TargetKind.UNKNOWN, name.strip(), "")) : found;
    }

    private List<RemarkTarget> resolveNames(String label) {
        String key = normalizeName(label);
        List<String> names = aliases.get(key);
        if (names == null) return findName(key);
        return names.stream().flatMap(name -> findName(normalizeName(name)).stream()).distinct().toList();
    }

    private List<RemarkTarget> findName(String key) {
        var college = colleges.get(key);
        if (college != null) return List.of(college);
        var unit = academicUnits.get(key);
        return unit == null ? List.of() : List.of(unit);
    }

    private void registerName(Map<String, RemarkTarget> directory, String label, TargetKind kind) {
        if (label.isBlank()) return;
        String key = normalizeName(label);
        directory.putIfAbsent(key, new RemarkTarget(kind, label, key));
    }

    private List<String> splitTargets(String text) {
        List<String> parts = new ArrayList<>();
        int level = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') level++;
            else if (c == ')') level = Math.max(0, level - 1);
            else if (level == 0 && (c == ',' || c == '/')) {
                if (!text.substring(start, i).isBlank()) parts.add(text.substring(start, i));
                start = i + 1;
            }
        }
        if (!text.substring(start).isBlank()) parts.add(text.substring(start));
        return parts;
    }

    private static String normalizeName(String name) {
        return compact(name).replace('ㆍ', '.').replace('·', '.');
    }

    private static String compact(String value) {
        return WHITESPACE.matcher(value).replaceAll("");
    }
}
