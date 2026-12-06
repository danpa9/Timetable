package kr.ac.dju.timetable.model;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public record Department(String college, String departmentName, String major) {
    public static List<Department> fromOfferings(Stream<CourseSource> sources) {
        return sources.flatMap(source -> fromSource(source).stream())
                .distinct()
                .sorted(Comparator.comparing(Department::college)
                        .thenComparing(Department::departmentName).thenComparing(Department::major))
                .toList();
    }

    private static Optional<Department> fromSource(CourseSource source) {
        String college = source.offeringCollege().strip();
        String department = source.offeringDepartment().strip();
        String major = source.offeringMajor().strip();
        if (college.isEmpty() || department.isEmpty() || college.equals(department)
                || college.equals("공통대학") || department.equals("공통학과") || major.equals("공통학과")) {
            return Optional.empty();
        }
        return Optional.of(new Department(college, department, major.equals(department) ? "" : major));
    }
}
