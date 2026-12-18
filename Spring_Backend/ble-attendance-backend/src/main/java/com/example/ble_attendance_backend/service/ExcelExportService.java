package com.example.ble_attendance_backend.service;

import com.example.ble_attendance_backend.entity.AttendanceRecord;
import com.example.ble_attendance_backend.entity.AttendanceSession;
import com.example.ble_attendance_backend.entity.AttendanceStatus;
import com.example.ble_attendance_backend.entity.Classroom;
import com.example.ble_attendance_backend.entity.ClassroomMembership;
import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.SessionStatus;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.exception.BadRequestException;
import com.example.ble_attendance_backend.exception.ForbiddenException;
import com.example.ble_attendance_backend.exception.ResourceNotFoundException;
import com.example.ble_attendance_backend.repository.AttendanceRecordRepository;
import com.example.ble_attendance_backend.repository.AttendanceSessionRepository;
import com.example.ble_attendance_backend.repository.ClassroomMembershipRepository;
import com.example.ble_attendance_backend.repository.ClassroomRepository;
import com.example.ble_attendance_backend.repository.UserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 使用标准库 ZIP + OOXML 生成真正的 .xlsx，不依赖 Apache POI。 */
@Service
public class ExcelExportService {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private final ClassroomRepository classroomRepository;
    private final ClassroomMembershipRepository membershipRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceRecordRepository recordRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public ExcelExportService(ClassroomRepository classroomRepository,
                              ClassroomMembershipRepository membershipRepository,
                              AttendanceSessionRepository sessionRepository,
                              AttendanceRecordRepository recordRepository,
                              UserRepository userRepository, Clock clock) {
        this.classroomRepository = classroomRepository;
        this.membershipRepository = membershipRepository;
        this.sessionRepository = sessionRepository;
        this.recordRepository = recordRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    public record ExcelFile(String filename, byte[] content) {
    }

    @Transactional(readOnly = true)
    public ExcelFile exportSession(Long sessionId, Long teacherId) {
        AttendanceSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance session not found: " + sessionId));
        requireOwner(session.getClassroom(), teacherId);
        boolean ended = AttendanceService.isEnded(session, LocalDateTime.now(clock));
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("姓名", "学号/工号", "邮箱", "状态", "首次签到时间", "更正时间", "处理人ID"));
        List<AttendanceRecord> records = recordRepository.findBySessionIdOrderByStudentId(sessionId);
        if (records != null) {
            for (AttendanceRecord record : records) {
                User student = record.getStudent();
                String statusText;
                if (!ended && record.effectiveStatus(false) == AttendanceStatus.PENDING) {
                    statusText = "待签到";
                } else {
                    statusText = statusLabel(record.getStatus());
                }
                rows.add(List.of(
                        safe(student.getName()),
                        safe(student.getStudentNo()),
                        safe(student.getEmail()),
                        statusText,
                        formatInstant(record.effectiveFirstCheckInAt()),
                        formatInstant(record.getUpdatedAt()),
                        record.getUpdatedBy() == null ? "" : String.valueOf(record.getUpdatedBy())));
            }
        }
        byte[] content = buildWorkbook("考勤记录", "session-" + sessionId, rows);
        return new ExcelFile("attendance-session-" + sessionId + ".xlsx", content);
    }

    @Transactional(readOnly = true)
    public ExcelFile exportClassSummary(Long classId, Long teacherId, String fromParam, String toParam) {
        Classroom classroom = classroomRepository.findById(classId)
                .orElseThrow(() -> new ResourceNotFoundException("Classroom not found: " + classId));
        requireOwner(classroom, teacherId);
        LocalDate to = parseDate(toParam, LocalDate.now(clock));
        LocalDate from = parseDate(fromParam, to.minusDays(29));
        if (from.isAfter(to)) {
            throw new BadRequestException("from must not be after to");
        }
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new BadRequestException("Date range must be at most 366 days");
        }
        List<AttendanceSession> sessions = sessionRepository
                .findByClassroomIdAndDateBetweenOrderByDateAscStartTimeAsc(classId, from, to);
        List<ClassroomMembership> members = membershipRepository.findByClassroomIdOrderByJoinedAtAsc(classId);
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> selectedSessionIds = new ArrayList<>();
        Map<Long, AttendanceSession> sessionById = new HashMap<>();
        for (AttendanceSession session : sessions) {
            selectedSessionIds.add(session.getId());
            sessionById.put(session.getId(), session);
        }
        Map<String, AttendanceRecord> recordMap = new HashMap<>();
        List<AttendanceRecord> allRecords = recordRepository.findBySessionClassroomId(classId);
        if (allRecords != null) {
            for (AttendanceRecord record : allRecords) {
                Long sid = record.getSession().getId();
                if (sessionById.containsKey(sid)) {
                    recordMap.put(key(sid, record.getStudent().getId()), record);
                }
            }
        }
        // 行集合 = 当前成员 ∪ 所选场次中实际有记录的学生（已退班学生的历史考勤不被抹掉）
        Map<Long, User> students = new java.util.LinkedHashMap<>();
        java.util.Set<Long> currentMemberIds = new java.util.HashSet<>();
        if (members != null) {
            for (ClassroomMembership membership : members) {
                User student = membership.getStudent();
                students.putIfAbsent(student.getId(), student);
                currentMemberIds.add(student.getId());
            }
        }
        if (allRecords != null) {
            for (AttendanceRecord record : allRecords) {
                if (sessionById.containsKey(record.getSession().getId())) {
                    students.putIfAbsent(record.getStudent().getId(), record.getStudent());
                }
            }
        }
        List<String> header = new ArrayList<>();
        header.add("姓名");
        header.add("学号/工号");
        header.add("邮箱");
        header.add("当前在班");
        for (AttendanceSession session : sessions) {
            header.add(session.getDate() + " " + session.getStartTime() + "-" + session.getEndTime()
                    + " (" + modeLabel(session) + ")");
        }
        header.add("到课率");
        List<List<String>> rows = new ArrayList<>();
        rows.add(header);
        for (User student : students.values()) {
            boolean currentMember = currentMemberIds.contains(student.getId());
            List<String> row = new ArrayList<>();
            row.add(safe(student.getName()));
            row.add(safe(student.getStudentNo()));
            row.add(safe(student.getEmail()));
            row.add(currentMember ? "是" : "否");
            int present = 0, late = 0, leave = 0, absent = 0;
            for (AttendanceSession session : sessions) {
                boolean ended = AttendanceService.isEnded(session, now);
                AttendanceRecord record = recordMap.get(key(session.getId(), student.getId()));
                if (record == null) {
                    // 缺记录不虚构缺勤：已结束缺记录为未在班/未参与；进行中当前成员可显示待签到
                    row.add(!ended && currentMember ? "待签到" : "未在班");
                    continue;
                }
                if (!ended && record.effectiveStatus(false) == AttendanceStatus.PENDING) {
                    row.add("待签到");
                    continue;
                }
                row.add(statusLabel(record.getStatus()));
                if (ended) {
                    switch (record.getStatus()) {
                        case PRESENT -> present++;
                        case LATE -> late++;
                        case LEAVE -> leave++;
                        case ABSENT -> absent++;
                        default -> { }
                    }
                }
            }
            int denominator = present + late + leave + absent;
            row.add(denominator == 0 ? "—" : String.format(Locale.ROOT, "%.2f%%", (present + late) * 100.0 / denominator));
            rows.add(row);
        }
        byte[] content = buildWorkbook("班级汇总", "class-" + classId, rows);
        return new ExcelFile("attendance-class-" + classId + "-" + from + "_" + to + ".xlsx", content);
    }

    private String modeLabel(AttendanceSession session) {
        return switch (session.getCheckInMode() == null
                ? com.example.ble_attendance_backend.entity.CheckInMode.NORMAL : session.getCheckInMode()) {
            case CODE -> "口令";
            case QR -> "二维码";
            default -> "普通";
        };
    }

    private String statusLabel(AttendanceStatus status) {
        if (status == null) {
            return "待签到";
        }
        return switch (status) {
            case PRESENT -> "出勤";
            case LATE -> "迟到";
            case LEAVE -> "请假";
            case PENDING -> "待签到";
            default -> "缺勤";
        };
    }

    private String formatInstant(Instant instant) {
        if (instant == null) {
            return "";
        }
        return LocalDateTime.ofInstant(instant, clock.getZone()).format(DATE_TIME);
    }

    private LocalDate parseDate(String value, LocalDate fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException exception) {
            throw new BadRequestException("Date format must be yyyy-MM-dd");
        }
    }

    private void requireOwner(Classroom classroom, Long teacherId) {
        User user = userRepository.findById(teacherId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + teacherId));
        if (user.getRole() != Role.TEACHER || !classroom.getTeacher().getId().equals(teacherId)) {
            throw new ForbiddenException("Only the classroom teacher can export attendance");
        }
    }

    private String key(Long sessionId, Long studentId) {
        return sessionId + ":" + studentId;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    byte[] buildWorkbook(String sheetName, String title, List<List<String>> rows) {
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                write(zip, "[Content_Types].xml", contentTypes());
                write(zip, "_rels/.rels", rootRels());
                write(zip, "xl/workbook.xml", workbook(sheetName));
                write(zip, "xl/_rels/workbook.xml.rels", workbookRels());
                write(zip, "xl/styles.xml", styles());
                write(zip, "xl/worksheets/sheet1.xml", worksheet(rows));
            }
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to generate Excel file", exception);
        }
    }

    private void write(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private String contentTypes() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "</Types>";
    }

    private String rootRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private String workbook(String sheetName) {
        String safeSheet = escapeXml(sheetName == null ? "Sheet1" : sheetName);
        if (safeSheet.length() > 31) {
            safeSheet = safeSheet.substring(0, 31);
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                + "<sheets><sheet name=\"" + safeSheet + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
                + "</workbook>";
    }

    private String workbookRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>";
    }

    private String styles() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                + "<fills count=\"1\"><fill><patternFill patternType=\"none\"/></fill></fills>"
                + "<borders count=\"1\"><border/></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/></cellXfs>"
                + "</styleSheet>";
    }

    private String worksheet(List<List<String>> rows) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        xml.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            xml.append("<row r=\"").append(rowIndex + 1).append("\">");
            List<String> row = rows.get(rowIndex);
            for (int colIndex = 0; colIndex < row.size(); colIndex++) {
                String ref = columnName(colIndex) + (rowIndex + 1);
                xml.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(escapeXml(row.get(colIndex)))
                        .append("</t></is></c>");
            }
            xml.append("</row>");
        }
        xml.append("</sheetData></worksheet>");
        return xml.toString();
    }

    private String columnName(int index) {
        StringBuilder name = new StringBuilder();
        int current = index;
        while (current >= 0) {
            name.insert(0, (char) ('A' + (current % 26)));
            current = current / 26 - 1;
        }
        return name.toString();
    }

    /** 转义 XML 文本并剔除非法控制字符，避免姓名/原因等数据破坏 OOXML。 */
    static String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> builder.append("&amp;");
                case '<' -> builder.append("&lt;");
                case '>' -> builder.append("&gt;");
                case '"' -> builder.append("&quot;");
                case '\'' -> builder.append("&apos;");
                default -> {
                    if (c == '\t' || c == '\n' || c == '\r' || c >= 0x20) {
                        builder.append(c);
                    }
                }
            }
        }
        return builder.toString();
    }
}
