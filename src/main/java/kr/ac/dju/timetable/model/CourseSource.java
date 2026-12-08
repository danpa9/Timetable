package kr.ac.dju.timetable.model;

/** Cell values as displayed in the workbook, including their original whitespace. */
public record CourseSource(
        String creditsText, String offeredText, String canceledText, String timetable, String targetYearText,
        String offeringCollege, String offeringDepartment, String offeringMajor, String gradeEvaluation,
        String lectureType, String teamTeachingFlag, String coreCompetency, String deliveryType,
        String passFlag, String teachingFlag, String audienceType, String area, String subarea,
        String detailArea, String remarks, String syllabusFlag,
        String theoryHours, String practiceHours, String professorAffiliation, String courseType,
        String moduleFlag, String lectureEvaluationFlag, String coursePreview, String enrollmentLimit) {}
