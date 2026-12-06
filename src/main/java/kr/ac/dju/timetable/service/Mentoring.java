package kr.ac.dju.timetable.service;

public final class Mentoring {
    public static final String COURSE_CODE = "012185";
    public static final int REQUIRED_COUNT = 4;

    private Mentoring() {}

    public static boolean matches(String code) {
        // A spreadsheet may drop the leading zero when the code is stored as a number.
        return COURSE_CODE.equals(code) || COURSE_CODE.substring(1).equals(code);
    }
}
