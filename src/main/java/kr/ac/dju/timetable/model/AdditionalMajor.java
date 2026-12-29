package kr.ac.dju.timetable.model;

/** A double major (DOUBLE) or minor (MINOR). An empty major represents a department without a separate major. */
public record AdditionalMajor(String type, String college, String departmentName, String major)
        implements java.io.Serializable {}
