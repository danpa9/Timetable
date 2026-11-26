package kr.ac.dju.timetable.model;

public record Student(String studentId, String name, int grade, String major, String role) implements java.io.Serializable {}
