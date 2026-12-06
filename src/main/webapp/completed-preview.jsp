<%@ page contentType="application/json; charset=UTF-8" pageEncoding="UTF-8"
    import="java.io.*,java.util.*,org.apache.poi.ss.usermodel.*,kr.ac.dju.timetable.service.Mentoring,kr.ac.dju.timetable.web.Json" %><%!
    private String cellText(DataFormatter formatter, Row row, int column) {
        return row == null ? "" : formatter.formatCellValue(row.getCell(column)).trim();
    }

%><%
    response.setHeader("Cache-Control", "no-store");
    if (!"POST".equals(request.getMethod())) {
        response.setStatus(405);
        response.setHeader("Allow", "POST");
        out.print("{\"message\":\"파일을 선택해 업로드하세요.\"}");
        return;
    }
    int limit = 5 * 1024 * 1024;
    if (request.getContentLengthLong() > limit) {
        response.setStatus(413);
        out.print("{\"message\":\"5MB 이하의 파일을 선택하세요.\"}");
        return;
    }
    try {
        byte[] bytes = request.getInputStream().readNBytes(limit + 1);
        if (bytes.length > limit) throw new IllegalArgumentException("File too large");
        DataFormatter formatter = new DataFormatter();
        Map<String, String> completed = new LinkedHashMap<>();
        Map<String, Integer> attempts = new HashMap<>();
        Set<List<String>> mentoringTerms = new HashSet<>();
        int mentoringWithoutTerm = 0;
        int inProgress = 0;
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheetAt(0);
            int header = -1;
            int codeColumn = -1;
            int nameColumn = -1;
            int gradeColumn = -1;
            int yearColumn = -1;
            int termColumn = -1;
            for (int rowIndex = 0; rowIndex <= Math.min(10, sheet.getLastRowNum()); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) continue;
                int code = -1;
                int name = -1;
                int grade = -1;
                int year = -1;
                int term = -1;
                for (int col = 0; col < row.getLastCellNum(); col++) {
                    String value = cellText(formatter, row, col).replaceAll("\\s+", "");
                    if ("학수번호".equals(value)) code = col;
                    if ("과목명".equals(value)) name = col;
                    if ("등급".equals(value)) grade = col;
                    if ("학년도".equals(value)) year = col;
                    if ("학기".equals(value)) term = col;
                }
                if (code >= 0 && name >= 0 && grade >= 0) {
                    header = rowIndex;
                    codeColumn = code;
                    nameColumn = name;
                    gradeColumn = grade;
                    yearColumn = year;
                    termColumn = term;
                    break;
                }
            }
            if (header < 0) throw new IllegalArgumentException("Required headings not found");
            for (int rowIndex = header + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                String code = cellText(formatter, row, codeColumn);
                String name = cellText(formatter, row, nameColumn);
                String grade = cellText(formatter, row, gradeColumn).replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
                if (code.isEmpty() || name.isEmpty() || code.length() > 32) continue;
                attempts.merge(code, 1, Integer::sum);
                if ("**".equals(grade)) inProgress++;
                if (!grade.matches("[ABCD](\\+|0)|P")) continue;
                if (Mentoring.matches(code)) {
                    String year = yearColumn < 0 ? "" : cellText(formatter, row, yearColumn).replaceAll("\\s+", "").replaceFirst("학년도$", "");
                    String term = termColumn < 0 ? "" : cellText(formatter, row, termColumn).replaceAll("\\s+", "").replaceFirst("학기$", "");
                    if (year.isEmpty() || term.isEmpty()) mentoringWithoutTerm++;
                    else mentoringTerms.add(List.of(year, term));
                } else {
                    completed.putIfAbsent(code, name);
                }
            }
        }
        if (attempts.isEmpty()) throw new IllegalArgumentException("No enrollment rows found");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, String> course : completed.entrySet()) {
            rows.add(Map.of("code", course.getKey(), "name", course.getValue(),
                "repeated", attempts.getOrDefault(course.getKey(), 0) > 1));
        }
        out.print(Json.GSON.toJson(Map.of("rows", rows, "inProgress", inProgress,
            "mentoringCount", mentoringTerms.size() + mentoringWithoutTerm, "mentoringRequired", Mentoring.REQUIRED_COUNT)));
    } catch (Exception error) {
        response.setStatus(400);
        out.print("{\"message\":\"파일을 읽지 못했습니다. 학수번호, 과목명, 등급 열이 있는 이수상황표를 선택하세요.\"}");
    }
%>
