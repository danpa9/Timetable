package kr.ac.dju.timetable.model;

public record Student(String studentId, String name, int grade, String major, String role,
                      String college, String departmentName) implements java.io.Serializable {}
