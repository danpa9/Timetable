import { createCatalogFilters } from "./catalog-filters.js?v=free-1";
import { createAffiliationSelector } from "./affiliation.js?v=my-page-1";
import { bindPanelDivider } from "./panel-divider.js?v=1";

(() => {
    "use strict";

    const preferencePrefix = "dju.timetable.preferences.";
    const guidePrefix = "dju.timetable.guide.";
    const pendingLoginKey = "dju.timetable.login-pending";
    const days = ["월", "화", "수", "목", "금", "토", "일"];
    const periodHours = [
        ["08:00", "09:00"],
        ["09:00", "10:00"], ["10:00", "11:00"], ["11:00", "12:00"],
        ["12:00", "13:00"], ["13:00", "14:00"], ["14:00", "15:00"],
        ["15:00", "16:00"], ["16:00", "17:00"], ["17:00", "18:00"]
    ];
    // Accent stripes use the previous hues with HSV saturation and value
    // increased by 40 percentage points, capped at 100%.
    const palette = [
        ["#7bff80", "black"], ["#ff64ff", "black"], ["#ffff57", "black"],
        ["#56ffff", "black"], ["#ff7d63", "black"], ["#7676ff", "black"],
        ["#57ff80", "black"], ["#ffc657", "black"], ["#ff76d0", "black"],
        ["#58d4ff", "black"]
    ];
    const byId = id => document.getElementById(id);
    const maxEventPeriod = 20;
    const defaultGrid = { firstPeriod: 1, lastPeriod: 9, dayCount: 6 };
    let catalog = [];
    let courseFilters = null;
    let coursesByKey = new Map();
    let { firstPeriod, lastPeriod, dayCount } = defaultGrid;
    let eventDraftId = "";
    let nameMode = "create";
    let memoDraft = { tableId: null, saved: "" };
    let nameSort = false;
    let inspectedCourseKey = "";
    let previewKey = null;
    let catalogScrollTimer = null;
    let toastTimer;
    let pendingConfirm = null;
    let importRows = [];
    let importMentoringCount = null;
    let uploadController = null;
    let studentId = "";
    let studentProfile = null;
    let affiliationSelector = null;
    let csrfToken = "";
    let sessionDeadline = 0;
    let mutationBusy = false;
    let state = { tables: [], activeId: null, completed: [], completedVersion: "",
        hideCompleted: byId("hide-completed").defaultChecked,
        mentoringCount: null, mentoringRequired: null };

    function readPreferences() {
        try { return JSON.parse(localStorage.getItem(preferencePrefix + studentId)) || {}; }
        catch (error) { return {}; }
    }

    function showGuideOnFirstVisit() {
        try { if (localStorage.getItem(guidePrefix + studentId)) return; }
        catch (error) { return; }
        if (!document.querySelector("dialog[open]")) byId("guide-dialog").showModal();
    }

    function currentTable() {
        return state.tables.find(table => table.id === state.activeId)
            || { id: null, name: "", allowOverlap: false, memo: "", items: [], events: [], colorIndices: {} };
    }

    function keyOf(course) {
        return course.code + ":" + course.section;
    }

    function nextColorIndex(colorIndices) {
        const counts = Array(palette.length).fill(0);
        for (const index of Object.values(colorIndices)) counts[index - 1]++;
        return counts.indexOf(Math.min(...counts)) + 1;
    }

    function selectedCourses() {
        return currentTable().items.map(key => coursesByKey.get(key)).filter(Boolean);
    }

    function manualEvents() {
        return (currentTable().events || []).map(event => ({
            ...event,
            manualId: event.id,
            meetings: event.times.map(time => ({
                day: time.day,
                periods: Array.from({ length: time.end - time.start + 1 }, (_, index) => time.start + index),
                room: event.classroom || ""
            }))
        }));
    }

    function savePreferences() {
        if (!studentId) return false;
        try {
            localStorage.setItem(preferencePrefix + studentId,
                JSON.stringify({ activeId: state.activeId, hideCompleted: state.hideCompleted, filters: courseFilters?.preferences() }));
            return true;
        } catch (error) { return false; }
    }

    function renderStudent(student) {
        studentProfile = student;
        const summary = byId("student-summary");
        summary.textContent = student.name + " · " + student.grade + "학년";
        const additional = student.additionalMajors.map(item =>
            (item.type === "DOUBLE" ? "복수전공 " : "부전공 ") + (item.major || item.departmentName));
        summary.title = [studentId, student.college, student.departmentName,
            student.major === student.departmentName ? "" : student.major, ...additional].filter(Boolean).join(" · ");
        byId("open-affiliation").hidden = Boolean(student.college && student.departmentName);
    }

    function bindAffiliation() {
        const open = byId("open-affiliation");
        const dialog = byId("affiliation-dialog");
        const form = byId("affiliation-form");
        const submit = byId("save-affiliation");
        const message = byId("affiliation-error");
        open.addEventListener("click", async () => {
            dialog.showModal();
            if (affiliationSelector) return;
            open.disabled = true;
            message.textContent = "소속 목록을 불러오는 중입니다.";
            try {
                const departments = await requestApi("departments");
                affiliationSelector = createAffiliationSelector(form.querySelector("[data-affiliation-fields]"), departments);
                message.textContent = "";
                submit.disabled = false;
            } catch (error) {
                message.textContent = error.message;
            } finally {
                open.disabled = false;
            }
        });
        form.addEventListener("submit", async event => {
            event.preventDefault();
            if (!affiliationSelector || submit.disabled) return;
            message.textContent = "";
            submit.disabled = true;
            try {
                const session = await requestApi("affiliation", affiliationSelector.value());
                if (!session.authenticated) { location.replace("login.jsp"); return; }
                renderStudent(session.user);
                courseFilters?.refreshOwnMajor();
                renderCatalog();
                dialog.close();
                toast("소속을 저장했습니다.");
            } catch (error) {
                message.textContent = error.message;
            } finally {
                submit.disabled = false;
            }
        });
    }

    function renderSessionTime() {
        const seconds = Math.max(0, Math.ceil((sessionDeadline - Date.now()) / 1000));
        const minutesText = String(Math.floor(seconds / 60)).padStart(2, "0");
        const secondsText = String(seconds % 60).padStart(2, "0");
        const clock = byId("session-remaining");
        const remaining = minutesText + ":" + secondsText;
        if (clock.textContent !== remaining) clock.textContent = remaining;
        clock.classList.toggle("near-expiry", seconds < 60);
    }

    async function fetchWithSession(url, options) {
        const response = await fetch(url, options);
        const seconds = Number(response.headers.get("X-Session-Timeout-Seconds"));
        if (Number.isSafeInteger(seconds) && seconds > 0 && response.status !== 401) {
            sessionDeadline = Date.now() + seconds * 1000;
            renderSessionTime();
        }
        return response;
    }

    async function requestApi(path, payload) {
        const options = { cache: "no-store", signal: AbortSignal.timeout(20000) };
        if (payload !== undefined) {
            options.method = "POST";
            options.headers = { "Content-Type": "application/json", "X-CSRF-Token": csrfToken };
            options.body = JSON.stringify(payload);
        }
        let response;
        try { response = await fetchWithSession("api/" + path, options); }
        catch (cause) { throw new Error("서버에 연결하지 못했습니다. 연결 상태를 확인한 뒤 다시 시도하세요."); }
        let result;
        try { result = await response.json(); }
        catch (cause) { throw new Error("서버 응답을 확인하지 못했습니다. 페이지를 새로고침하세요."); }
        if (!response.ok) {
            if (response.status === 401) location.replace("login.jsp");
            const error = new Error(result.message || "요청을 처리하지 못했습니다.");
            error.status = response.status;
            throw error;
        }
        return result;
    }

    function applyWorkspace(workspace, preferredId) {
        state.tables = workspace.tables;
        state.completed = workspace.completed;
        state.completedVersion = workspace.completedVersion;
        state.mentoringCount = workspace.mentoringCount;
        state.mentoringRequired = workspace.mentoringRequired;
        state.activeId = workspace.tables.some(table => table.id === preferredId) ? preferredId : workspace.activeId;
    }

    async function mutate(path, payload, preferredId = state.activeId, errorOutput = null) {
        if (mutationBusy) return false;
        mutationBusy = true;
        const controls = [...document.querySelectorAll('dialog[open] button, dialog[open] input, dialog[open] select, dialog[open] textarea')]
            .map(element => [element, element.disabled]);
        controls.forEach(([element]) => { element.disabled = true; });
        document.querySelector(".workspace").inert = true;
        document.querySelector(".workspace").setAttribute("aria-busy", "true");
        byId("logout").disabled = true;
        byId("open-completed").disabled = true;
        try {
            const workspace = await requestApi(path, payload);
            applyWorkspace(workspace, preferredId || workspace.activeId);
            savePreferences();
            renderAll();
            return true;
        } catch (error) {
            if (error.status === 409 || error.status === 404) {
                try {
                    applyWorkspace(await requestApi("workspace"), state.activeId);
                    renderAll();
                    if (error.status === 404) document.querySelectorAll("dialog[open]").forEach(dialog => dialog.close());
                } catch (refreshError) { /* Preserve the current view until a retry succeeds. */ }
            }
            if (errorOutput && errorOutput.closest("dialog").open) errorOutput.textContent = error.message;
            else toast(error.message);
            return false;
        } finally {
            mutationBusy = false;
            controls.forEach(([element, disabled]) => { element.disabled = disabled; });
            document.querySelector(".workspace").inert = false;
            document.querySelector(".workspace").removeAttribute("aria-busy");
            byId("logout").disabled = false;
            byId("open-completed").disabled = false;
        }
    }

    function escapeHtml(value) {
        return String(value ?? "").replace(/[&<>"']/g, character => ({
            "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
        })[character]);
    }

    function toast(message) {
        clearTimeout(toastTimer);
        byId("toast").textContent = message;
        byId("toast").hidden = false;
        toastTimer = setTimeout(() => { byId("toast").hidden = true; }, 2600);
    }

    function periodsLabel(periods) {
        const sorted = [...new Set(periods)].sort((a, b) => a - b);
        const groups = [];
        for (const period of sorted) {
            const last = groups[groups.length - 1];
            if (last && period === last[last.length - 1] + 1) last.push(period);
            else groups.push([period]);
        }
        return groups.map(group => group.length > 1 ? group[0] + "–" + group[group.length - 1] : group[0]).join(", ");
    }

    function scheduleLabel(course) {
        return course.meetings.map(meeting => days[meeting.day - 1] + " " + periodsLabel(meeting.periods)).join(" · ") || "시간 미정";
    }

    function clockRange(start, end) {
        const startTime = periodHours[start]?.[0];
        const endTime = periodHours[end]?.[1];
        return startTime && endTime ? startTime + "–" + endTime : "";
    }

    function eventTimeLabel({ day, start, end }) {
        const periods = start === end ? start : start + "–" + end;
        const clock = clockRange(start, end);
        return days[day - 1] + "요일 " + periods + "교시" + (clock ? " · " + clock : "");
    }

    function roomLabel(room) {
        return room.includes("-") ? room.slice(room.lastIndexOf("-") + 1) : room;
    }

    function roomsLabel(course) {
        return [...new Set(course.meetings.map(meeting => roomLabel(meeting.room)).filter(Boolean))].join(" · ");
    }

    function filteredCourses(chosenCourses) {
        const matchesFilters = courseFilters?.matcher() ?? (() => true);
        const completed = new Set(state.completed);
        const hideSelected = byId("hide-selected").checked;
        const hideOverlap = byId("hide-overlap").checked;
        const chosenCodes = new Set(chosenCourses.map(course => course.code));
        const occupied = new Set(hideOverlap ? [...chosenCourses, ...manualEvents()].flatMap(entry =>
            entry.meetings.flatMap(meeting => meeting.periods.map(period => meeting.day + ":" + period))) : []);
        let results = catalog.filter(course => {
            if (!matchesFilters(course)) return false;
            if (state.hideCompleted && completed.has(course.code)) return false;
            if (hideSelected && chosenCodes.has(course.code)) return false;
            if (!hideOverlap) return true;
            return course.offered && !course.meetings.some(meeting =>
                meeting.periods.some(period => occupied.has(meeting.day + ":" + period)));
        });
        if (nameSort) results = [...results].sort((a, b) => a.name.localeCompare(b.name, "ko") || a.section.localeCompare(b.section));
        return results;
    }

    function offeringPath(source) {
        return [...new Set([source.offeringCollege, source.offeringDepartment, source.offeringMajor].filter(Boolean))];
    }

    function courseCell(value) {
        const text = escapeHtml(value?.trim() || "—");
        return `<td title="${text}"><span class="course-cell-value">${text}</span></td>`;
    }

    function flagLabel(value) {
        const text = value?.trim();
        return ["○", "◯", "보기"].includes(text) ? "있음" : text;
    }

    function lectureHours(source) {
        const theory = source.theoryHours?.trim();
        const practice = source.practiceHours?.trim();
        return theory || practice ? `${theory || "—"} · ${practice || "—"}` : "";
    }

    function renderCatalog() {
        const chosenCourses = selectedCourses();
        const visible = filteredCourses(chosenCourses);
        const selected = new Set(currentTable().items);
        const selectedCodes = new Set(chosenCourses.map(course => course.code));
        byId("course-rows").innerHTML = visible.map(course => {
            const key = keyOf(course);
            const added = selected.has(key);
            const replacement = !added && selectedCodes.has(course.code);
            const buttonLabel = added ? "제거" : replacement ? "분반 교체" : "추가";
            const classes = [added ? "selected" : "", !course.offered ? "cancelled" : "",
                key === inspectedCourseKey ? "inspected" : ""].filter(Boolean).join(" ");
            const courseCategory = course.filters.category || "미확인";
            const category = escapeHtml(courseCategory);
            const professor = course.professor || "미정";
            const schedule = scheduleLabel(course);
            const rooms = roomsLabel(course) || "미정";
            const source = course.source;
            const identifier = escapeHtml(course.code + "-" + course.section);
            const restricted = course.filters.remarkTargets.some(target => target.kind === "RESTRICTED");
            return `<tr data-key="${escapeHtml(key)}" class="${classes}">
                <td class="pin-action"><button type="button" class="add-course ${added ? "added" : replacement ? "replace" : ""}" data-action="toggle" aria-label="${escapeHtml(course.name + " " + course.section + "분반 " + buttonLabel)}" title="${buttonLabel}" ${!course.offered && !added ? "disabled" : ""}>${added ? "−" : replacement ? "⇄" : "+"}</button></td>
                <td class="pin-identity"><div class="course-identity"><button type="button" class="course-name" data-action="details" title="${escapeHtml(course.name)}">${escapeHtml(course.name)}</button><span class="course-code" title="${identifier}">${identifier}</span>${!course.offered ? '<span class="cancelled-mark">폐강</span>' : ""}${restricted ? '<span class="course-restriction">수강 제한</span>' : ""}</div></td>
                ${courseCell(schedule)}
                ${courseCell(rooms)}
                ${courseCell(professor)}
                <td class="course-category ${courseCategory === "전공필수" ? "required" : ""}" title="${category}">${category}</td>
                <td class="center">${course.year ? course.year + "학년" : "전체"}</td>
                <td class="center">${course.credits === null ? "미정" : course.credits}</td>
                ${courseCell(flagLabel(source.teamTeachingFlag))}
                ${courseCell(lectureHours(source))}
                ${courseCell(source.professorAffiliation)}
                ${courseCell(source.courseType)}
                ${courseCell(flagLabel(source.moduleFlag))}
                ${courseCell(source.remarks)}
                ${courseCell(source.enrollmentLimit)}
            </tr>`;
        }).join("");
        byId("catalog-count").textContent = visible.length;
        byId("catalog-result").textContent = "전체 " + catalog.length + "개 중 " + visible.length + "개 표시";
        byId("list-message").hidden = visible.length > 0;
        byId("list-message").textContent = "조건에 맞는 강좌가 없습니다. 검색어나 필터를 조정해 보세요.";
    }

    function renderTimetableSelect() {
        const select = byId("timetable-select");
        select.replaceChildren(...state.tables.map(table => new Option(table.name, table.id)));
        select.value = state.activeId;
        select.title = currentTable().name;
        byId("allow-overlap").setAttribute("aria-checked", String(currentTable().allowOverlap));
    }

    function buildGrid() {
        const periodCount = lastPeriod - firstPeriod + 1;
        document.documentElement.style.setProperty("--day-count", dayCount);
        document.documentElement.style.setProperty("--period-count", periodCount);
        byId("week-container").classList.toggle("compact-periods", periodCount > 12);
        let html = '<div class="week-corner">교시</div>';
        for (let day = 0; day < dayCount; day++) html += `<div class="week-day">${days[day]}</div>`;
        for (let period = firstPeriod; period <= lastPeriod; period++) {
            const clock = periodHours[period]?.[0];
            html += `<div class="week-period"><span>${period}교시</span>${clock ? `<time datetime="${clock}" title="${clockRange(period, period)}">${clock}</time>` : ""}</div>`;
            for (let day = 0; day < dayCount; day++) html += `<div class="week-cell ${day === dayCount - 1 ? "last-day" : ""}"></div>`;
        }
        byId("week-grid").innerHTML = html;
    }

    function fitGridToSchedule(entries) {
        let { dayCount: nextDayCount, firstPeriod: nextFirstPeriod, lastPeriod: nextLastPeriod } = defaultGrid;
        for (const entry of entries) {
            for (const meeting of entry.meetings) {
                nextDayCount = Math.max(nextDayCount, meeting.day);
                for (const period of meeting.periods) {
                    nextFirstPeriod = Math.min(nextFirstPeriod, period);
                    nextLastPeriod = Math.max(nextLastPeriod, period);
                }
            }
        }
        if (dayCount === nextDayCount && firstPeriod === nextFirstPeriod && lastPeriod === nextLastPeriod) return;
        dayCount = nextDayCount;
        firstPeriod = nextFirstPeriod;
        lastPeriod = nextLastPeriod;
        buildGrid();
    }

    function courseEvents(course, day) {
        const events = [];
        for (const meeting of course.meetings.filter(value => value.day === day)) {
            const periods = [...new Set(meeting.periods)].sort((a, b) => a - b);
            let current;
            for (const period of periods) {
                if (current && period === current.end + 1) current.end = period;
                else {
                    current = { course, start: period, end: period, room: meeting.room };
                    events.push(current);
                }
            }
        }
        return events;
    }

    function arrangeEvents(events) {
        const sorted = events.sort((a, b) => a.start - b.start || a.end - b.end);
        const groups = [];
        for (const event of sorted) {
            const last = groups[groups.length - 1];
            if (last && event.start <= last.end) {
                last.events.push(event);
                last.end = Math.max(last.end, event.end);
            } else groups.push({ end: event.end, events: [event] });
        }
        for (const group of groups) {
            const laneEnds = [];
            for (const event of group.events) {
                let lane = laneEnds.findIndex(end => end < event.start);
                if (lane === -1) lane = laneEnds.length;
                laneEnds[lane] = event.end;
                event.lane = lane;
            }
            for (const event of group.events) event.lanes = laneEnds.length;
        }
        return sorted;
    }

    function findConflicts(courses) {
        const conflicts = [];
        for (let day = 1; day <= dayCount; day++) {
            for (let period = firstPeriod; period <= lastPeriod; period++) {
                const matches = courses.filter(course => course.meetings.some(meeting => meeting.day === day && meeting.periods.includes(period)));
                if (matches.length > 1) conflicts.push({ day, period, courses: matches });
            }
        }
        return conflicts;
    }

    function renderWeek(previewCourse = null) {
        const entries = [...selectedCourses(), ...manualEvents()];
        const colorIndices = currentTable().colorIndices || {};
        let courses = entries;
        if (previewCourse && !currentTable().items.includes(keyOf(previewCourse))) {
            courses = entries.filter(course => course.code !== previewCourse.code);
            courses.push(previewCourse);
        } else previewCourse = null;
        fitGridToSchedule(previewCourse ? [...entries, previewCourse] : entries);
        const periodRows = lastPeriod - firstPeriod + 1;
        let html = "";
        for (let day = 1; day <= dayCount; day++) {
            const events = arrangeEvents(courses.flatMap(course => courseEvents(course, day)));
            html += '<div class="day-layer">';
            for (const event of events) {
                const course = event.course;
                const preview = previewCourse === course;
                const category = course.filters?.category;
                const isMajor = category === "전공필수" || category === "전공선택";
                const length = event.end - event.start + 1;
                const colorKey = course.manualId ? "event:" + course.manualId : course.code;
                const colorIndex = colorIndices[colorKey] ?? (preview ? nextColorIndex(colorIndices) : 1);
                const color = palette[colorIndex - 1];
                const [background, foreground] = color ?? palette[0];
                const style = `top:calc(${(event.start - firstPeriod) / periodRows * 100}% + 1px);height:calc(${length / periodRows * 100}% - 2px);left:calc(${event.lane / event.lanes * 100}% + 1px);width:calc(${100 / event.lanes}% - 2px);--course-color:${background};--course-ink:${foreground}`;
                const label = course.name + (course.manualId ? " · 직접 추가" : " " + course.section + "분반");
                const time = eventTimeLabel({ day, start: event.start, end: event.end });
                const details = [course.professor, course.manualId ? event.room : roomLabel(event.room)].filter(Boolean).join(" · ");
                const description = [label, time, details, isMajor ? category : ""].filter(Boolean).join(", ");
                const data = course.manualId ? `data-event-id="${escapeHtml(course.manualId)}"` : `data-key="${escapeHtml(keyOf(course))}"`;
                html += `<div class="class-slot ${preview ? "preview" : ""}" style="${style}"><button type="button" class="class-block ${length === 1 ? "single-period" : ""} ${preview ? "preview" : ""} ${event.lanes > 1 ? "conflicting" : ""} ${course.manualId ? "manual-event" : ""} ${isMajor ? "major-course" : ""}" ${data} title="${escapeHtml(description)}" aria-label="${escapeHtml(description)}"><strong>${escapeHtml(course.name)}</strong>${details ? `<span>${escapeHtml(details)}</span>` : ""}${isMajor ? '<i class="major-mark" title="전공강좌"></i>' : ""}</button>${preview ? "" : `<button type="button" class="class-remove" title="시간표에서 제거" aria-label="${escapeHtml(label)} 시간표에서 제거">×</button>`}</div>`;
            }
            html += "</div>";
        }
        byId("day-layers").innerHTML = html;
        byId("empty-schedule").hidden = courses.length > 0;
    }

    function untimedEvents() {
        return currentTable().events.filter(event => event.times.length === 0);
    }

    function untimedEventItem(event) {
        const colorIndex = currentTable().colorIndices?.["event:" + event.id] ?? 1;
        const [background, foreground] = palette[colorIndex - 1] ?? palette[0];
        return `<li><button class="untimed-event-button" type="button" style="--course-color:${background};--course-ink:${foreground}" data-untimed-event="${escapeHtml(event.id)}" title="${escapeHtml(event.name)}"><strong>${escapeHtml(event.name)}</strong><span>${event.credits}학점</span></button></li>`;
    }

    function renderUntimedEvents() {
        const untimed = untimedEvents();
        const visible = untimed.slice(0, 2);
        byId("untimed-events").hidden = untimed.length === 0;
        byId("untimed-list").innerHTML = visible.map(untimedEventItem).join("");
        const more = byId("show-untimed");
        more.hidden = untimed.length === visible.length;
        more.textContent = more.hidden ? "" : "외 " + (untimed.length - visible.length) + "개";
        more.setAttribute("aria-label", "정해진 시간 없는 일정 전체 보기");
    }

    function renderMemo() {
        const memo = currentTable().memo;
        const preview = byId("memo-preview");
        preview.textContent = memo.trim().replace(/\s+/g, " ") || "이 시간표에 메모를 남겨 보세요";
        preview.classList.toggle("placeholder", !memo);
        byId("open-memo").title = memo;
    }

    function renderSummary() {
        const courses = selectedCourses();
        const events = manualEvents();
        const entries = [...courses, ...events];
        const credits = entries.reduce((sum, entry) => sum + Math.round((entry.credits ?? 0) * 10), 0) / 10;
        const unknown = courses.filter(course => course.credits === null).length;
        byId("total-credits").textContent = credits;
        const count = byId("selected-course-count");
        count.textContent = "총 " + entries.length + "과목";
        count.title = "개설강좌 " + courses.length + "개 · 직접 일정 " + events.length + "개";
        byId("credit-summary").title = unknown ? "학점 미확인 " + unknown + "개" : "총 학점";
        const conflicts = findConflicts(entries);
        byId("conflict-notice").hidden = conflicts.length === 0;
        byId("show-conflicts").textContent = "시간표가 " + conflicts.length + "개 교시에서 겹칩니다 · 확인";
        byId("completed-summary").hidden = state.completed.length === 0;
        byId("completed-summary").textContent = "이수 과목 " + state.completed.length + "개 등록";
        byId("clear-completed").hidden = state.completed.length === 0 && state.mentoringCount === null;
        const progress = byId("mentoring-progress");
        progress.hidden = state.mentoringRequired === null;
        progress.textContent = "진로멘토링 " + (state.mentoringCount === null ? "미등록"
            : state.mentoringCount + "/" + state.mentoringRequired + "회");
        progress.classList.toggle("complete", state.mentoringCount !== null && state.mentoringCount >= state.mentoringRequired);
    }

    function renderAll() {
        previewKey = null;
        renderTimetableSelect();
        renderCatalog();
        renderWeek();
        renderUntimedEvents();
        renderMemo();
        renderSummary();
    }

    function confirmAction(title, message, label, action) {
        byId("confirm-title").textContent = title;
        byId("confirm-message").textContent = message;
        byId("confirm-action").textContent = label;
        pendingConfirm = action;
        byId("confirm-dialog").showModal();
    }

    async function chooseCourse(course) {
        const key = keyOf(course);
        const existing = selectedCourses().find(selected => selected.code === course.code);
        if (existing && keyOf(existing) === key) {
            const saved = await mutate("items/remove", { id: state.activeId, code: course.code, expectedSection: course.section });
            if (saved) toast(course.name + "을 시간표에서 제거했습니다.");
            return;
        }
        if (!course.offered) return;
        const apply = async () => {
            const saved = await mutate("items/select", { id: state.activeId, code: course.code,
                section: course.section, expectedSection: existing?.section ?? null });
            if (saved) toast(course.name + (existing ? " 분반을 교체했습니다." : "을 시간표에 추가했습니다."));
        };
        if (existing) {
            confirmAction("분반 교체", course.name + " " + existing.section + "분반을 " + course.section + "분반으로 바꿀까요?", "교체", apply);
        } else apply();
    }

    async function removeManualEvent(eventId, id = state.activeId) {
        if (await mutate("events/remove", { id, eventId }, id)) toast("일정을 시간표에서 제거했습니다.");
    }

    function openCourseDialog({ primary = "", footer = "" }) {
        byId("course-dialog-primary").innerHTML = primary;
        byId("course-dialog-actions").innerHTML = footer;
        const dialog = byId("course-dialog");
        dialog.showModal();
        dialog.scrollTop = 0;
    }

    function showCourse(course) {
        if (!course) return;
        renderWeek();
        const selected = currentTable().items.includes(keyOf(course));
        byId("course-dialog-title").textContent = "강좌 정보";
        const alternatives = catalog.filter(other => other.code === course.code && other.section !== course.section && other.offered);
        const source = course.source;
        const affiliation = courseFilters.affiliationDecision(course);
        const details = [
            ["담당교수", course.professor || "미정"],
            ["이수구분", course.filters.category],
            ["학점", course.credits === null ? "미확인" : course.credits + "학점"],
            ["대상 학년", course.year ? course.year + "학년" : "전체 학년"],
            ["수업 시간", scheduleLabel(course)],
            ["강의실", [...new Set(course.meetings.map(meeting => meeting.room).filter(Boolean))].join("\n") || "미정"],
            ["개설학과", offeringPath(source).join(" › ")],
            ["원본 이수구분", course.category],
            ["폐강일자", source.canceledText],
            ["교양영역", [source.area, source.subarea].filter(Boolean).join(" › ")],
            ["세부영역", source.detailArea],
            ["수업 형태 원문", source.lectureType],
            ["성적평가", course.filters.gradeEvaluation],
            ["성적평가 원문", source.gradeEvaluation],
            ["패스 여부", source.passFlag],
            ["팀티칭 여부", source.teamTeachingFlag],
            ["핵심역량", source.coreCompetency],
            ["강의계획서", source.syllabusFlag.trim() ? "있음" : "없음"],
            ["수강대상", source.audienceType],
            ["수업진행구분", source.deliveryType],
            ["강의시수(이론·실습)", lectureHours(source)],
            ["대표교수 소속", source.professorAffiliation],
            ["과목구분", source.courseType],
            ["모듈구분", flagLabel(source.moduleFlag)],
            ["강의평가여부", flagLabel(source.lectureEvaluationFlag)],
            ["강좌미리보기", flagLabel(source.coursePreview)],
            ["수강제한인원(엑셀 기준)", source.enrollmentLimit],
            ["비고", source.remarks],
            ["타 학과 숨기기 판정", (affiliation.visible ? "표시 · " : "숨김 · ") + affiliation.reason]
        ];
        byId("course-dialog-body").innerHTML = `<div class="course-detail-name">${escapeHtml(course.name)}</div><div class="course-detail-code">${escapeHtml(course.code)} · ${escapeHtml(course.section)}분반</div><dl class="course-details course-source-details">${details.map(([label, value]) => `<dt>${label}</dt><dd>${escapeHtml(value || "—")}</dd>`).join("")}</dl>`
            + (alternatives.length ? '<div class="section-options"><h3>다른 분반 비교</h3>' + alternatives.map(other => `<div class="section-option"><span>${escapeHtml(other.section)}분반 · ${escapeHtml(other.professor)}<small>${escapeHtml(scheduleLabel(other))}</small></span><button type="button" class="button secondary" data-section-key="${escapeHtml(keyOf(other))}">${selected ? "이 분반으로 교체" : "이 분반 선택"}</button></div>`).join("") + "</div>" : "");
        openCourseDialog({
            primary: `<button type="button" class="button ${selected ? "secondary danger-text" : "primary"}" data-course-choice="${escapeHtml(keyOf(course))}" ${course.offered || selected ? "" : "disabled"}>${selected ? "시간표에서 제거" : course.offered ? "시간표에 추가" : "폐강 강좌"}</button>`
        });
    }

    function showManualEvent(event) {
        if (!event) return;
        const details = [
            ["수업 시간", event.times.map(eventTimeLabel).join(" / ") || "정해진 시간 없음"],
            ["학점", event.credits + "학점"],
            ["장소", event.classroom],
            ["교수", event.professor]
        ].filter(([, value]) => value);
        byId("course-dialog-title").textContent = "일정 정보";
        byId("course-dialog-body").innerHTML = `<div class="course-detail-name">${escapeHtml(event.name)}</div><div class="course-detail-code">직접 추가한 일정</div><dl class="course-details">${details.map(([label, value]) => `<dt>${label}</dt><dd>${escapeHtml(value)}</dd>`).join("")}</dl>`;
        openCourseDialog({
            footer: `<button type="button" class="button secondary" data-close-dialog>닫기</button><button type="button" class="button secondary danger-text" data-event-remove="${escapeHtml(event.id)}">시간표에서 제거</button>`
        });
    }

    function updateEventTimeRows() {
        const rows = [...byId("event-times").children];
        rows.forEach((row, index) => {
            row.querySelector("legend").textContent = "시간대 " + (index + 1);
            row.querySelector("[data-remove-event-time]").hidden = rows.length === 1;
        });
        byId("event-add-time").disabled = rows.length >= days.length * maxEventPeriod;
    }

    function appendEventTime() {
        const row = document.createElement("fieldset");
        row.className = "event-time-row";
        const weekdayOptions = days.map((day, index) => `<option value="${index + 1}">${day}요일</option>`).join("");
        const periodOptions = Array.from({ length: maxEventPeriod }, (_, index) => {
            const period = index + 1;
            const clock = periodHours[period]?.[0];
            return `<option value="${period}">${period}교시${clock ? " (" + clock + ")" : ""}</option>`;
        }).join("");
        row.innerHTML = `<legend></legend><div class="event-time-grid">
            <label><span class="field-label">요일</span><select class="text-input" data-time="day" required><option value="">선택</option>${weekdayOptions}</select></label>
            <label><span class="field-label">시작 교시</span><select class="text-input" data-time="start" required><option value="">선택</option>${periodOptions}</select></label>
            <label><span class="field-label">마지막 교시</span><select class="text-input" data-time="end" required><option value="">선택</option>${periodOptions}</select></label>
            <button type="button" class="icon-button" data-remove-event-time aria-label="시간대 삭제" hidden>×</button></div>
            <p class="event-time-preview" aria-live="polite" hidden></p>`;
        byId("event-times").append(row);
        updateEventTimeRows();
        return row;
    }

    function readEventTime(row) {
        return Object.fromEntries([...row.querySelectorAll("select")].map(select => [select.dataset.time, Number(select.value)]));
    }

    function updateEventTimePreview(row) {
        const time = readEventTime(row);
        const preview = row.querySelector(".event-time-preview");
        preview.hidden = !time.day || !time.start || time.end < time.start;
        preview.textContent = preview.hidden ? "" : eventTimeLabel(time)
            + (clockRange(time.start, time.end) ? "" : " · 시각 정보 없음");
    }

    function updateEventTimeAvailability() {
        const noFixedTime = byId("event-no-time").checked;
        const fields = byId("event-time-fields");
        fields.hidden = noFixedTime;
        fields.querySelectorAll("select").forEach(select => { select.disabled = noFixedTime; });
    }

    function newEventId() {
        const bytes = crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 15) | 64;
        bytes[8] = (bytes[8] & 63) | 128;
        const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, "0")).join("");
        return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join("-");
    }

    function updateCustomCredits() {
        const customSelected = byId("event-credits").value === "custom";
        byId("event-custom-credit-field").hidden = !customSelected;
        byId("event-custom-credits").disabled = !customSelected;
    }

    function openManualEventForm() {
        if (!state.activeId) return;
        eventDraftId = newEventId();
        byId("event-form").reset();
        updateCustomCredits();
        byId("event-error").textContent = "";
        byId("event-times").replaceChildren();
        appendEventTime();
        updateEventTimeAvailability();
        byId("event-table-name").textContent = "저장할 시간표 · " + currentTable().name;
        byId("event-dialog").showModal();
        byId("event-name").focus();
    }

    async function submitManualEvent(event) {
        event.preventDefault();
        const errorOutput = byId("event-error");
        errorOutput.textContent = "";
        const name = byId("event-name").value.trim();
        if (!name) {
            errorOutput.textContent = "일정 이름을 입력하세요.";
            byId("event-name").focus();
            return;
        }
        const noFixedTime = byId("event-no-time").checked;
        const rows = noFixedTime ? [] : byId("event-times").children;
        const times = [];
        for (const row of rows) {
            const values = readEventTime(row);
            if (values.end < values.start) {
                errorOutput.textContent = row.querySelector("legend").textContent + "의 마지막 교시는 시작 교시보다 앞설 수 없습니다.";
                row.querySelector('[data-time="end"]').focus();
                return;
            }
            if (times.some(time => time.day === values.day && time.start <= values.end && values.start <= time.end)) {
                errorOutput.textContent = row.querySelector("legend").textContent + "가 같은 일정의 다른 시간대와 겹칩니다.";
                row.querySelector('[data-time="day"]').focus();
                return;
            }
            times.push(values);
        }
        const tableId = state.activeId;
        const creditChoice = byId("event-credits").value;
        const saved = await mutate("events/add", {
            id: tableId,
            eventId: eventDraftId,
            name,
            classroom: byId("event-classroom").value.trim() || null,
            professor: byId("event-professor").value.trim() || null,
            credits: creditChoice === "custom" ? byId("event-custom-credits").valueAsNumber : Number(creditChoice),
            noFixedTime,
            times
        }, tableId, errorOutput);
        if (saved) {
            byId("event-dialog").close();
            toast("일정을 시간표에 추가했습니다.");
        }
    }

    function openNameDialog(mode) {
        nameMode = mode;
        closeMenu();
        byId("name-dialog-title").textContent = mode === "create" ? "새 시간표" : "시간표 이름 변경";
        byId("name-submit").textContent = mode === "create" ? "만들기" : "변경";
        byId("timetable-name").value = mode === "create" ? "" : currentTable().name;
        byId("name-dialog").showModal();
        byId("timetable-name").focus();
    }

    function renderMemoCount() {
        const input = byId("memo-text");
        byId("memo-count").textContent = input.value.length + " / " + input.maxLength + "자";
    }

    function openMemo() {
        const table = currentTable();
        memoDraft = { tableId: table.id, saved: table.memo };
        byId("memo-table-name").textContent = table.name;
        byId("memo-text").value = table.memo;
        byId("memo-error").textContent = "";
        renderMemoCount();
        byId("memo-dialog").showModal();
        byId("memo-text").focus();
    }

    function closeMemo() {
        if (mutationBusy) return;
        const dialog = byId("memo-dialog");
        if (byId("memo-text").value.trimEnd() === memoDraft.saved) { dialog.close(); return; }
        confirmAction("메모 닫기", "저장하지 않은 내용이 있습니다. 저장하지 않고 닫을까요?", "저장 안 함", () => dialog.close());
    }

    async function submitMemo(event) {
        event.preventDefault();
        if (mutationBusy) return;
        byId("memo-error").textContent = "";
        const { tableId, saved } = memoDraft;
        const memo = byId("memo-text").value.trimEnd();
        if (await mutate("timetables/memo", { id: tableId, memo, expectedMemo: saved }, tableId, byId("memo-error"))) {
            byId("memo-dialog").close();
            toast(memo ? "메모를 저장했습니다." : "메모를 비웠습니다.");
            return;
        }
        // After a conflict the workspace is current, so saving again replaces the newer memo knowingly.
        memoDraft.saved = state.tables.find(table => table.id === tableId)?.memo ?? saved;
    }

    function closeMenu() {
        byId("table-menu").hidden = true;
        byId("table-menu-button").setAttribute("aria-expanded", "false");
    }

    function setPreview(course) {
        const key = course && course.offered ? keyOf(course) : null;
        if (previewKey === key) return;
        previewKey = key;
        renderWeek(key ? course : null);
    }

    async function readCompletedFile(file) {
        if (!file) return;
        if (uploadController) uploadController.abort();
        uploadController = new AbortController();
        const signal = uploadController.signal;
        byId("completed-preview").hidden = true;
        byId("mentoring-preview").hidden = true;
        byId("apply-completed").disabled = true;
        importRows = [];
        importMentoringCount = null;
        if (!/\.xlsx?$/i.test(file.name) || file.size > 5 * 1024 * 1024) {
            byId("import-message").textContent = "5MB 이하의 .xls 또는 .xlsx 파일을 선택하세요.";
            return;
        }
        byId("import-message").textContent = "파일을 읽는 중입니다…";
        try {
            const response = await fetchWithSession("completed-preview.jsp", { method: "POST", headers: { "Content-Type": "application/octet-stream", "X-CSRF-Token": csrfToken }, body: file, signal });
            if (response.status === 401) location.replace("login.jsp");
            const result = await response.json();
            if (signal.aborted) return;
            if (!response.ok) throw new Error(result.message || "파일을 읽지 못했습니다.");
            importRows = result.rows;
            importMentoringCount = result.mentoringCount;
            byId("completed-rows").innerHTML = importRows.map(row => `<tr><td><input type="checkbox" value="${escapeHtml(row.code)}" aria-label="${escapeHtml(row.name)} 제외 과목으로 선택" checked></td><td>${escapeHtml(row.code)}</td><td>${escapeHtml(row.name)}${row.repeated ? '<span class="course-meta">동일 학수번호의 수강 이력이 여러 건입니다</span>' : ""}</td></tr>`).join("");
            byId("import-count").textContent = "이수 과목 후보 " + importRows.length + "개";
            byId("select-all-completed").checked = true;
            byId("completed-preview").hidden = importRows.length === 0;
            const mentoring = byId("mentoring-preview");
            mentoring.textContent = "진로멘토링 " + importMentoringCount + "/" + result.mentoringRequired + "회 · "
                + (importMentoringCount >= result.mentoringRequired
                    ? "등록하면 이수 과목 제외에 반영됩니다."
                    : result.mentoringRequired + "회부터 이수 과목 제외에 반영됩니다.");
            mentoring.hidden = false;
            byId("apply-completed").disabled = false;
            byId("import-message").textContent = file.name + " · 수강 중 " + result.inProgress + "건 제외. 등록할 과목을 확인하세요.";
        } catch (error) {
            if (signal.aborted || error.name === "AbortError") return;
            byId("import-message").textContent = error.message || "파일을 읽지 못했습니다. 파일 형식을 확인하세요.";
        }
    }

    function bindEvents() {
        bindPanelDivider(byId("workspace"), byId("panel-divider"));
        bindAffiliation();
        byId("hide-completed").addEventListener("change", event => {
            courseFilters?.clearSavedFilterSelection();
            state.hideCompleted = event.target.checked;
            savePreferences();
            renderCatalog();
            if (!state.completed.length && state.mentoringCount === null && state.hideCompleted) {
                toast("이수상황표를 등록하면 이수한 과목이 제외됩니다.");
            }
        });
        byId("sort-name").addEventListener("click", () => { nameSort = !nameSort; renderCatalog(); });
        byId("course-rows").addEventListener("click", event => {
            const row = event.target.closest("tr[data-key]");
            if (!row) return;
            const button = event.target.closest("[data-action]");
            const key = row.dataset.key;
            if (button?.dataset.action === "toggle") {
                if (!button.disabled) chooseCourse(coursesByKey.get(key));
                return;
            }
            if (inspectedCourseKey !== key) {
                event.currentTarget.querySelector(".inspected")?.classList.remove("inspected");
                inspectedCourseKey = key;
                row.classList.add("inspected");
            }
            // Dragging to select text in a row also ends in a click.
            if (button || !String(getSelection())) showCourse(coursesByKey.get(key));
        });
        byId("course-rows").addEventListener("mouseover", event => {
            const row = event.target.closest("tr[data-key]");
            if (row && !row.contains(event.relatedTarget) && !catalogScrollTimer) setPreview(coursesByKey.get(row.dataset.key));
        });
        // Rows pass under a still pointer while scrolling, so the preview waits until the list stops.
        byId("course-scroll").addEventListener("scroll", () => {
            clearTimeout(catalogScrollTimer);
            catalogScrollTimer = setTimeout(() => {
                catalogScrollTimer = null;
                const row = byId("course-rows").querySelector("tr[data-key]:hover");
                if (row) setPreview(coursesByKey.get(row.dataset.key));
            }, 120);
        }, { passive: true });
        byId("course-rows").addEventListener("mouseleave", () => setPreview(null));
        byId("course-rows").addEventListener("focusin", event => {
            const row = event.target.closest("tr[data-key]");
            if (row) setPreview(coursesByKey.get(row.dataset.key));
        });
        byId("course-rows").addEventListener("focusout", event => {
            if (!event.currentTarget.contains(event.relatedTarget)) setPreview(null);
        });
        byId("day-layers").addEventListener("click", event => {
            const remove = event.target.closest(".class-remove");
            if (remove) {
                const block = remove.previousElementSibling;
                if (block.dataset.eventId) removeManualEvent(block.dataset.eventId);
                else chooseCourse(coursesByKey.get(block.dataset.key));
                return;
            }
            const button = event.target.closest("button[data-key], button[data-event-id]");
            if (!button) return;
            if (button.dataset.eventId) showManualEvent(currentTable().events.find(entry => entry.id === button.dataset.eventId));
            else showCourse(coursesByKey.get(button.dataset.key));
        });
        byId("untimed-list").addEventListener("click", event => {
            const button = event.target.closest("[data-untimed-event]");
            if (button) showManualEvent(untimedEvents().find(entry => entry.id === button.dataset.untimedEvent));
        });
        byId("show-untimed").addEventListener("click", () => {
            byId("course-dialog-title").textContent = "정해진 시간 없는 일정";
            byId("course-dialog-body").innerHTML = `<ul class="untimed-dialog-list">${untimedEvents().map(untimedEventItem).join("")}</ul>`;
            openCourseDialog({ footer: '<button type="button" class="button secondary" data-close-dialog>닫기</button>' });
        });
        byId("timetable-select").addEventListener("change", event => {
            state.activeId = event.currentTarget.value;
            savePreferences();
            renderAll();
        });
        byId("new-timetable").addEventListener("click", () => openNameDialog("create"));
        byId("new-manual-event").addEventListener("click", openManualEventForm);
        byId("open-memo").addEventListener("click", openMemo);
        byId("memo-form").addEventListener("submit", submitMemo);
        byId("memo-text").addEventListener("input", () => { renderMemoCount(); byId("memo-error").textContent = ""; });
        byId("memo-dialog").addEventListener("cancel", event => { event.preventDefault(); closeMemo(); });
        document.querySelectorAll("[data-close-memo]").forEach(button => button.addEventListener("click", closeMemo));
        byId("event-form").addEventListener("submit", submitManualEvent);
        byId("event-form").addEventListener("input", () => { byId("event-error").textContent = ""; });
        byId("event-credits").addEventListener("change", updateCustomCredits);
        byId("event-no-time").addEventListener("change", updateEventTimeAvailability);
        byId("event-dialog").addEventListener("cancel", event => {
            if (mutationBusy) event.preventDefault();
        });
        byId("event-add-time").addEventListener("click", () => appendEventTime().querySelector("select").focus());
        byId("event-times").addEventListener("change", event => {
            const row = event.target.closest(".event-time-row");
            if (!row) return;
            if (event.target.dataset.time === "start") {
                const end = row.querySelector('[data-time="end"]');
                if (!end.value) end.value = event.target.value;
            }
            updateEventTimePreview(row);
        });
        byId("event-times").addEventListener("click", event => {
            const button = event.target.closest("[data-remove-event-time]");
            if (!button || byId("event-times").children.length <= 1) return;
            button.closest("fieldset").remove();
            updateEventTimeRows();
            byId("event-error").textContent = "";
            byId("event-add-time").focus();
        });
        byId("rename-timetable").addEventListener("click", () => openNameDialog("rename"));
        byId("table-menu-button").addEventListener("click", () => {
            const open = byId("table-menu").hidden;
            byId("table-menu").hidden = !open;
            byId("table-menu-button").setAttribute("aria-expanded", String(open));
        });
        byId("allow-overlap").addEventListener("click", async () => {
            const table = currentTable();
            const allowOverlap = !table.allowOverlap;
            closeMenu();
            const saved = await mutate("timetables/overlap", { id: table.id, allowOverlap }, table.id);
            byId("table-menu-button").focus();
            if (!saved) return;
            if (allowOverlap) toast("이 시간표에 겹치는 시간도 추가할 수 있습니다.");
            else if (!byId("conflict-notice").hidden) toast("기존 겹침은 유지되고, 새 겹침만 차단됩니다.");
            else toast("이 시간표의 시간 겹침 허용을 껐습니다.");
        });
        document.addEventListener("click", event => { if (!event.target.closest(".table-menu-wrap")) closeMenu(); });
        document.addEventListener("keydown", event => { if (event.key === "Escape") closeMenu(); });
        byId("name-form").addEventListener("submit", async event => {
            event.preventDefault();
            const name = byId("timetable-name").value.trim();
            if (!name) { byId("timetable-name").focus(); return; }
            const saved = nameMode === "create"
                ? await mutate("timetables/create", { name }, null)
                : await mutate("timetables/rename", { id: state.activeId, name, expectedName: currentTable().name });
            if (saved) byId("name-dialog").close();
        });
        byId("delete-timetable").addEventListener("click", () => {
            closeMenu();
            const table = currentTable();
            confirmAction("시간표 삭제", "‘" + table.name + "’ 시간표와 그 안의 강좌·일정·메모를 삭제할까요?", "삭제", async () => {
                await mutate("timetables/delete", { id: table.id }, null);
            });
        });
        byId("confirm-action").addEventListener("click", () => {
            const action = pendingConfirm;
            pendingConfirm = null;
            byId("confirm-dialog").close();
            if (action) action();
        });
        document.addEventListener("click", event => {
            const close = event.target.closest("[data-close-dialog]");
            if (close) close.closest("dialog").close();
        });
        byId("course-dialog").addEventListener("click", event => {
            const button = event.target.closest("[data-section-key], [data-course-choice], [data-event-remove], [data-untimed-event]");
            if (!button || button.disabled) return;
            byId("course-dialog").close();
            if (button.dataset.untimedEvent) {
                showManualEvent(untimedEvents().find(entry => entry.id === button.dataset.untimedEvent));
                return;
            }
            if (button.dataset.eventRemove) {
                const id = state.activeId;
                const manual = (currentTable().events || []).find(entry => entry.id === button.dataset.eventRemove);
                if (!manual) return;
                confirmAction("직접 일정 제거", "‘" + manual.name + "’ 일정을 시간표에서 제거할까요?", "제거", async () => {
                    await removeManualEvent(manual.id, id);
                });
                return;
            }
            chooseCourse(coursesByKey.get(button.dataset.sectionKey || button.dataset.courseChoice));
        });
        byId("show-conflicts").addEventListener("click", () => {
            byId("course-dialog-title").textContent = "겹치는 시간";
            const overlapNote = currentTable().allowOverlap ? "이 시간표는 시간 겹침을 허용합니다."
                : "기존 겹침은 유지되고, 새 겹침만 차단됩니다.";
            byId("course-dialog-body").innerHTML = '<ul class="conflict-list">' + findConflicts([...selectedCourses(), ...manualEvents()]).map(conflict => `<li><strong>${days[conflict.day - 1]}요일 ${conflict.period}교시</strong><br>${conflict.courses.map(course => escapeHtml(course.name + (course.manualId ? " (직접 추가)" : " " + course.section + "분반"))).join(" · ")}</li>`).join("") + `</ul><p class="subtle import-note">${overlapNote}</p>`;
            openCourseDialog({ footer: '<button type="button" class="button primary" data-close-dialog>확인</button>' });
        });
        byId("open-guide").addEventListener("click", () => byId("guide-dialog").showModal());
        byId("guide-dialog").addEventListener("close", () => {
            try { localStorage.setItem(guidePrefix + studentId, "1"); }
            catch (error) { /* The guide can still be opened from the header. */ }
            byId("guide-more").open = false;
        });
        byId("open-completed").addEventListener("click", () => byId("completed-dialog").showModal());
        byId("completed-dialog").addEventListener("close", () => {
            uploadController?.abort();
            byId("completed-file").value = "";
            byId("completed-preview").hidden = true;
            byId("mentoring-preview").hidden = true;
            byId("apply-completed").disabled = true;
            byId("import-message").textContent = "";
            importMentoringCount = null;
        });
        byId("completed-file").addEventListener("change", event => readCompletedFile(event.target.files[0]));
        byId("select-all-completed").addEventListener("change", event => {
            byId("completed-rows").querySelectorAll('input[type="checkbox"]').forEach(input => { input.checked = event.target.checked; });
        });
        byId("completed-rows").addEventListener("change", () => {
            const inputs = [...byId("completed-rows").querySelectorAll('input[type="checkbox"]')];
            byId("select-all-completed").checked = inputs.every(input => input.checked);
            byId("select-all-completed").indeterminate = inputs.some(input => input.checked) && !inputs.every(input => input.checked);
        });
        byId("apply-completed").addEventListener("click", async () => {
            if (importMentoringCount === null) return;
            const codes = [...byId("completed-rows").querySelectorAll('input:checked')].map(input => input.value);
            if (await mutate("completed", { codes, mentoringCount: importMentoringCount, expectedVersion: state.completedVersion })) {
                if (!state.hideCompleted) courseFilters?.clearSavedFilterSelection();
                state.hideCompleted = true;
                byId("hide-completed").checked = true;
                savePreferences();
                renderCatalog();
                byId("completed-dialog").close();
                toast("이수 과목 " + state.completed.length + "개를 등록했습니다.");
            }
        });
        byId("clear-completed").addEventListener("click", async () => {
            if (await mutate("completed", { codes: [], mentoringCount: null, expectedVersion: state.completedVersion })) {
                byId("completed-dialog").close();
                toast("이수 과목 제외 목록을 해제했습니다.");
            }
        });
        byId("session-refresh").addEventListener("click", async event => {
            const button = event.currentTarget;
            button.disabled = true;
            try {
                await requestApi("session/refresh", {});
                toast("로그인 시간을 갱신했습니다.");
            } catch (error) {
                toast(error.message);
            } finally {
                button.disabled = false;
            }
        });
        byId("logout").addEventListener("click", async () => {
            if (mutationBusy) return;
            byId("logout").disabled = true;
            try { await requestApi("logout", {}); location.replace("login.jsp"); }
            catch (error) { toast(error.message); byId("logout").disabled = false; }
        });
    }

    async function start() {
        bindEvents();
        renderSummary();
        buildGrid();
        try {
            const session = await requestApi("session");
            if (!session.authenticated) { location.replace("login.jsp"); return; }
            studentId = session.user.studentId;
            csrfToken = session.csrfToken;
            byId("session-controls").hidden = false;
            byId("session-refresh").disabled = false;
            window.setInterval(renderSessionTime, 1000);
            byId("admin-link").hidden = session.user.role !== "ADMIN";
            renderStudent(session.user);
            const [data, workspace] = await Promise.all([requestApi("catalog"), requestApi("workspace")]);
            const preferences = readPreferences();
            let freshLogin = false;
            try { freshLogin = sessionStorage.getItem(pendingLoginKey) === studentId; }
            catch (error) { /* Continue with the last saved conditions if session storage is unavailable. */ }
            state.hideCompleted = preferences.hideCompleted ?? byId("hide-completed").defaultChecked;
            byId("hide-completed").checked = state.hideCompleted;
            applyWorkspace(workspace, preferences.activeId);
            catalog = data.courses;
            courseFilters = createCatalogFilters(catalog, preferences.filters, {
                getStudent: () => studentProfile,
                persist: savePreferences,
                periodHours,
                freshLogin,
                onChange() {
                    state.hideCompleted = byId("hide-completed").checked;
                    setPreview(null);
                    savePreferences();
                    renderCatalog();
                }
            });
            state.hideCompleted = byId("hide-completed").checked;
            coursesByKey = new Map(catalog.map(course => [keyOf(course), course]));
            renderAll();
            if (freshLogin) savePreferences();
            try { sessionStorage.removeItem(pendingLoginKey); }
            catch (error) { /* The page remains usable without session storage. */ }
            for (const control of ["timetable-select", "new-timetable", "new-manual-event", "open-memo", "table-menu-button", "open-completed", "open-guide", "logout"]) byId(control).disabled = false;
            if (location.hash === "#completed") {
                history.replaceState(null, "", location.pathname + location.search);
                byId("completed-dialog").showModal();
            } else showGuideOnFirstVisit();
        } catch (error) {
            byId("list-message").hidden = false;
            byId("list-message").innerHTML = '강좌 목록을 불러오지 못했습니다.<br><button class="button secondary" type="button" id="retry-catalog">다시 불러오기</button>';
            byId("retry-catalog").addEventListener("click", () => location.reload());
        }
    }

    start();
})();
