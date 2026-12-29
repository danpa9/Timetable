package kr.ac.dju.timetable.model;

import java.util.List;

public record Student(String studentId, String name, int grade, String major, String role,
                      String college, String departmentName,
                      List<AdditionalMajor> additionalMajors) implements java.io.Serializable {}
