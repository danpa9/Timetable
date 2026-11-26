(() => {
    "use strict";

    const preferencePrefix = "dju.timetable.preferences.";
    const days = ["월", "화", "수", "목", "금", "토", "일"];
    const palette = [
        "#dcebe5", "#e3e6f4", "#f4e2d9", "#e6edd8", "#f2dfe6",
        "#dceaf3", "#eee1f2", "#f3eacb", "#daecec", "#e7e5dc",
        "#dce5f4", "#f2e0d0", "#dfeddf", "#e9e1f2", "#f1dfe0",
        "#deedf2", "#e8edcc", "#eddfd5", "#e1e6d7", "#e5dff2"
    ];
    const byId = id => document.getElementById(id);
    let catalog = [];
    let coursesByKey = new Map();
    let colors = new Map();
    let periodCount = 9;
    let dayCount = 5;
    let nameMode = "create";
    let nameSort = false;
    let previewKey = null;
    let toastTimer;
    let pendingConfirm = null;
    let importRows = [];
    let uploadController = null;
    let studentId = "";
    let csrfToken = "";
    let mutationBusy = false;
    let state = { tables: [], activeId: null, completed: [], completedVersion: "", hideCompleted: false };

    function readPreferences() {
        try { return JSON.parse(localStorage.getItem(preferencePrefix + studentId)) || {}; }
        catch (error) { return {}; }
    }

    function currentTable() {
        return state.tables.find(table => table.id === state.activeId) || { id: null, name: "", items: [] };
    }

    function keyOf(course) {
        return course.code + ":" + course.section;
    }

    function selectedCourses() {
        return currentTable().items.map(key => coursesByKey.get(key)).filter(Boolean);
    }

    function savePreferences() {
        if (!studentId) return;
        try {
            localStorage.setItem(preferencePrefix + studentId,
                JSON.stringify({ activeId: state.activeId, hideCompleted: state.hideCompleted }));
        } catch (error) { /* DB data remains available when browser preferences cannot be stored. */ }
    }

    async function requestApi(path, payload) {
        const options = { cache: "no-store", signal: AbortSignal.timeout(20000) };
        if (payload !== undefined) {
            options.method = "POST";
            options.headers = { "Content-Type": "application/json", "X-CSRF-Token": csrfToken };
            options.body = JSON.stringify(payload);
        }
        let response;
        try { response = await fetch("api/" + path, options); }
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
        state.activeId = workspace.tables.some(table => table.id === preferredId) ? preferredId : workspace.activeId;
    }

    async function mutate(path, payload, preferredId = state.activeId) {
        if (mutationBusy) return false;
        mutationBusy = true;
        const controls = [...document.querySelectorAll('dialog[open] button, dialog[open] input, dialog[open] select')]
            .map(element => [element, element.disabled]);
        controls.forEach(([element]) => { element.disabled = true; });
        document.querySelector(".workspace").inert = true;
        document.querySelector(".workspace").setAttribute("aria-busy", "true");
        byId("logout").disabled = true;
        byId("open-completed").disabled = true;
        byId("save-status").classList.remove("failed");
        byId("save-status").textContent = "DB에 저장 중…";
        try {
            const workspace = await requestApi(path, payload);
            applyWorkspace(workspace, preferredId || workspace.activeId);
            savePreferences();
            renderAll();
            byId("save-status").textContent = "DB에 저장됨";
            return true;
        } catch (error) {
            byId("save-status").textContent = "저장 결과 확인 필요";
            byId("save-status").classList.add("failed");
            if (error.status === 409 || error.status === 404) {
                try {
                    applyWorkspace(await requestApi("workspace"), state.activeId);
                    renderAll();
                    if (error.status === 404) document.querySelectorAll("dialog[open]").forEach(dialog => dialog.close());
                } catch (refreshError) { /* Preserve the current view until a retry succeeds. */ }
            }
            toast(error.message);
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

    function roomLabel(room) {
        return room.includes("-") ? room.slice(room.lastIndexOf("-") + 1) : room;
    }

    function roomsLabel(course) {
        return [...new Set(course.meetings.map(meeting => roomLabel(meeting.room)).filter(Boolean))].join(" · ");
    }

    function filteredCourses() {
        const query = byId("search").value.trim().toLocaleLowerCase("ko");
        const category = byId("category-filter").value;
        const year = byId("year-filter").value;
        const day = byId("day-filter").value;
        const credits = byId("credit-filter").value;
        const completed = new Set(state.completed);
        let results = catalog.filter(course => {
            if (query && ![course.name, course.code, course.professor].some(value => value.toLocaleLowerCase("ko").includes(query))) return false;
            if (category && course.category !== category) return false;
            if (year && course.year !== Number(year) && course.year !== null) return false;
            if (day && !course.meetings.some(meeting => meeting.day === Number(day))) return false;
            if (credits !== "" && course.credits !== Number(credits)) return false;
            return !state.hideCompleted || !completed.has(course.code);
        });
        if (nameSort) results = [...results].sort((a, b) => a.name.localeCompare(b.name, "ko") || a.section.localeCompare(b.section));
        return results;
    }

    function renderCatalog() {
        const visible = filteredCourses();
        const selected = new Set(currentTable().items);
        const selectedCodes = new Set(selectedCourses().map(course => course.code));
        byId("course-rows").innerHTML = visible.map(course => {
            const key = keyOf(course);
            const added = selected.has(key);
            const replacement = !added && selectedCodes.has(course.code);
            const buttonLabel = added ? "제거" : replacement ? "분반 교체" : "추가";
            const classes = [added ? "selected" : "", !course.offered ? "cancelled" : ""].filter(Boolean).join(" ");
            return `<tr data-key="${escapeHtml(key)}" class="${classes}">
                <td><button type="button" class="course-name" data-action="details" title="${escapeHtml(course.name)}">${escapeHtml(course.name)}</button><span class="course-code">${escapeHtml(course.code)}</span>${!course.offered ? '<span class="cancelled-mark">폐강</span>' : ""}</td>
                <td class="course-section">${escapeHtml(course.section)}</td>
                <td><span class="course-category ${course.category === "전공필수" ? "required" : ""}">${escapeHtml(course.category || "미확인")}</span><span class="course-meta">${course.year ? course.year + "학년" : "전체 학년"}</span></td>
                <td>${escapeHtml(course.professor || "미정")}</td>
                <td class="center">${course.credits === null ? "미정" : course.credits}</td>
                <td><span class="schedule-text" title="${escapeHtml(scheduleLabel(course))}">${escapeHtml(scheduleLabel(course))}</span><span class="course-meta">${escapeHtml(roomsLabel(course) || "강의실 미정")}</span></td>
                <td><button type="button" class="add-course ${added ? "added" : replacement ? "replace" : ""}" data-action="toggle" aria-label="${escapeHtml(course.name + " " + course.section + "분반 " + buttonLabel)}" title="${buttonLabel}" ${!course.offered && !added ? "disabled" : ""}>${added ? "−" : replacement ? "⇄" : "+"}</button></td>
            </tr>`;
        }).join("");
        byId("catalog-count").textContent = visible.length;
        byId("catalog-result").textContent = "전체 " + catalog.length + "개 중 " + visible.length + "개 표시";
        byId("list-message").hidden = visible.length > 0;
        byId("list-message").textContent = "조건에 맞는 강좌가 없습니다. 검색어나 필터를 조정해 보세요.";
    }

    function renderTabs() {
        byId("timetable-tabs").innerHTML = state.tables.map(table =>
            `<button type="button" role="tab" class="timetable-tab" data-table-id="${escapeHtml(table.id)}" id="tab-${escapeHtml(table.id)}" aria-controls="week-container" aria-selected="${table.id === state.activeId}" tabindex="${table.id === state.activeId ? 0 : -1}" title="${escapeHtml(table.name)}">${escapeHtml(table.name)}</button>`
        ).join("");
        byId("week-container").setAttribute("role", "tabpanel");
        byId("week-container").setAttribute("aria-labelledby", "tab-" + state.activeId);
    }

    function buildGrid() {
        byId("week-grid").style.setProperty("--day-count", dayCount);
        document.documentElement.style.setProperty("--day-count", dayCount);
        document.documentElement.style.setProperty("--period-count", periodCount);
        let html = '<div class="week-corner">교시</div>';
        for (let day = 0; day < dayCount; day++) html += `<div class="week-day">${days[day]}</div>`;
        for (let period = 1; period <= periodCount; period++) {
            html += `<div class="week-period">${period}교시</div>`;
            for (let day = 0; day < dayCount; day++) html += `<div class="week-cell ${day === dayCount - 1 ? "last-day" : ""}"></div>`;
        }
        byId("week-grid").innerHTML = html;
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
            for (let period = 1; period <= periodCount; period++) {
                const matches = courses.filter(course => course.meetings.some(meeting => meeting.day === day && meeting.periods.includes(period)));
                if (matches.length > 1) conflicts.push({ day, period, courses: matches });
            }
        }
        return conflicts;
    }

    function renderWeek(previewCourse = null) {
        let courses = selectedCourses();
        if (previewCourse && !currentTable().items.includes(keyOf(previewCourse))) {
            courses = courses.filter(course => course.code !== previewCourse.code);
            courses.push(previewCourse);
        } else previewCourse = null;
        let html = "";
        for (let day = 1; day <= dayCount; day++) {
            const events = arrangeEvents(courses.flatMap(course => courseEvents(course, day)));
            html += '<div class="day-layer">';
            for (const event of events) {
                const course = event.course;
                const preview = previewCourse === course;
                const length = event.end - event.start + 1;
                const style = `top:calc(${(event.start - 1) / periodCount * 100}% + 2px);height:calc(${length / periodCount * 100}% - 4px);left:calc(${event.lane / event.lanes * 100}% + 2px);width:calc(${100 / event.lanes}% - 4px);background:${colors.get(course.code)}`;
                const description = course.name + " " + course.section + "분반, " + days[day - 1] + " " + event.start + (length > 1 ? "–" + event.end : "") + "교시, " + course.professor + ", " + roomLabel(event.room);
                html += `<button type="button" class="class-block ${length === 1 ? "single-period" : ""} ${preview ? "preview" : ""} ${event.lanes > 1 ? "conflicting" : ""}" style="${style}" data-key="${escapeHtml(keyOf(course))}" title="${escapeHtml(description)}" aria-label="${escapeHtml(description)}"><strong>${escapeHtml(course.name)}</strong><span>${escapeHtml(course.professor + " · " + roomLabel(event.room))}</span></button>`;
            }
            html += "</div>";
        }
        byId("day-layers").innerHTML = html;
        byId("empty-schedule").hidden = courses.length > 0;
        byId("preview-label").textContent = previewCourse ? "미리보기 · " + previewCourse.name + " " + previewCourse.section + "분반" : "수업을 누르면 상세 정보를 볼 수 있어요";
    }

    function renderSummary() {
        const courses = selectedCourses();
        const credits = courses.reduce((sum, course) => sum + Math.round((course.credits ?? 0) * 10), 0) / 10;
        const unknown = courses.filter(course => course.credits === null).length;
        byId("total-credits").textContent = credits;
        byId("selected-course-count").textContent = courses.length + "개 과목" + (unknown ? " · 학점 미확인 " + unknown + "개" : "");
        const conflicts = findConflicts(courses);
        byId("conflict-notice").hidden = conflicts.length === 0;
        byId("show-conflicts").textContent = "수업 시간이 " + conflicts.length + "개 교시에서 겹칩니다 · 확인";
        byId("completed-summary").hidden = state.completed.length === 0;
        byId("completed-summary").textContent = "이수 과목 " + state.completed.length + "개 등록";
        byId("clear-completed").hidden = state.completed.length === 0;
    }

    function renderAll() {
        previewKey = null;
        renderTabs();
        renderCatalog();
        renderWeek();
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

    function showCourse(course) {
        if (!course) return;
        renderWeek();
        const selected = currentTable().items.includes(keyOf(course));
        byId("course-dialog-title").textContent = "강좌 정보";
        const alternatives = catalog.filter(other => other.code === course.code && other.section !== course.section && other.offered);
        byId("course-dialog-body").innerHTML = `<div class="course-detail-name">${escapeHtml(course.name)}</div><div class="course-detail-code">${escapeHtml(course.code)} · ${escapeHtml(course.section)}분반</div><dl class="course-details"><dt>담당교수</dt><dd>${escapeHtml(course.professor || "미정")}</dd><dt>이수구분</dt><dd>${escapeHtml(course.category)}</dd><dt>학점</dt><dd>${course.credits === null ? "미확인" : course.credits + "학점"}</dd><dt>대상 학년</dt><dd>${course.year ? course.year + "학년" : "전체 학년"}</dd><dt>수업 시간</dt><dd>${escapeHtml(scheduleLabel(course))}</dd><dt>강의실</dt><dd>${[...new Set(course.meetings.map(meeting => meeting.room))].map(escapeHtml).join("<br>")}</dd></dl>`
            + (alternatives.length ? '<div class="section-options"><h3>다른 분반 비교</h3>' + alternatives.map(other => `<div class="section-option"><span>${escapeHtml(other.section)}분반 · ${escapeHtml(other.professor)}<small>${escapeHtml(scheduleLabel(other))}</small></span><button type="button" class="button secondary" data-section-key="${escapeHtml(keyOf(other))}">${selected ? "이 분반으로 교체" : "이 분반 선택"}</button></div>`).join("") + "</div>" : "");
        byId("course-dialog-actions").innerHTML = `<button type="button" class="button secondary" data-close-dialog>닫기</button><button type="button" class="button ${selected ? "secondary danger-text" : "primary"}" data-course-choice="${escapeHtml(keyOf(course))}" ${course.offered || selected ? "" : "disabled"}>${selected ? "시간표에서 제거" : course.offered ? "시간표에 추가" : "폐강 강좌"}</button>`;
        byId("course-dialog").showModal();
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
        byId("apply-completed").disabled = true;
        importRows = [];
        if (!/\.xlsx?$/i.test(file.name) || file.size > 5 * 1024 * 1024) {
            byId("import-message").textContent = "5MB 이하의 .xls 또는 .xlsx 파일을 선택하세요.";
            return;
        }
        byId("import-message").textContent = "파일을 읽는 중입니다…";
        try {
            const response = await fetch("completed-preview.jsp", { method: "POST", headers: { "Content-Type": "application/octet-stream", "X-CSRF-Token": csrfToken }, body: file, signal });
            if (response.status === 401) location.replace("login.jsp");
            const result = await response.json();
            if (!response.ok) throw new Error(result.message || "파일을 읽지 못했습니다.");
            importRows = result.rows;
            byId("completed-rows").innerHTML = importRows.map(row => `<tr><td><input type="checkbox" value="${escapeHtml(row.code)}" aria-label="${escapeHtml(row.name)} 제외 과목으로 선택" checked></td><td>${escapeHtml(row.code)}</td><td>${escapeHtml(row.name)}${row.repeated ? '<span class="course-meta">동일 학수번호의 수강 이력이 여러 건입니다</span>' : ""}</td></tr>`).join("");
            byId("import-count").textContent = "이수 과목 후보 " + importRows.length + "개";
            byId("select-all-completed").checked = true;
            byId("completed-preview").hidden = importRows.length === 0;
            byId("apply-completed").disabled = importRows.length === 0;
            byId("import-message").textContent = file.name + " · 수강 중 " + result.inProgress + "건 제외. 등록할 과목을 확인하세요.";
        } catch (error) {
            if (error.name === "AbortError") return;
            byId("import-message").textContent = error.message || "파일을 읽지 못했습니다. 파일 형식을 확인하세요.";
        }
    }

    function bindEvents() {
        byId("search").addEventListener("input", renderCatalog);
        for (const name of ["category-filter", "year-filter", "day-filter", "credit-filter"]) byId(name).addEventListener("change", renderCatalog);
        byId("hide-completed").checked = state.hideCompleted;
        byId("hide-completed").addEventListener("change", event => {
            state.hideCompleted = event.target.checked;
            savePreferences();
            renderCatalog();
            if (!state.completed.length && state.hideCompleted) toast("이수상황표를 등록하면 이수한 과목이 제외됩니다.");
        });
        byId("reset-filters").addEventListener("click", () => {
            for (const name of ["search", "category-filter", "year-filter", "day-filter", "credit-filter"]) byId(name).value = "";
            renderCatalog();
        });
        byId("sort-name").addEventListener("click", () => { nameSort = !nameSort; renderCatalog(); });
        byId("course-rows").addEventListener("click", event => {
            const button = event.target.closest("[data-action]");
            if (!button || button.disabled) return;
            const course = coursesByKey.get(button.closest("tr").dataset.key);
            if (button.dataset.action === "details") showCourse(course);
            else chooseCourse(course);
        });
        byId("course-rows").addEventListener("mouseover", event => {
            const row = event.target.closest("tr[data-key]");
            if (row && !row.contains(event.relatedTarget)) setPreview(coursesByKey.get(row.dataset.key));
        });
        byId("course-rows").addEventListener("mouseleave", () => setPreview(null));
        byId("course-rows").addEventListener("focusin", event => {
            const row = event.target.closest("tr[data-key]");
            if (row) setPreview(coursesByKey.get(row.dataset.key));
        });
        byId("course-rows").addEventListener("focusout", event => {
            if (!event.currentTarget.contains(event.relatedTarget)) setPreview(null);
        });
        byId("day-layers").addEventListener("click", event => {
            const button = event.target.closest("button[data-key]");
            if (button) showCourse(coursesByKey.get(button.dataset.key));
        });
        byId("timetable-tabs").addEventListener("click", event => {
            const button = event.target.closest("button[data-table-id]");
            if (!button) return;
            state.activeId = button.dataset.tableId;
            savePreferences();
            renderAll();
        });
        byId("timetable-tabs").addEventListener("keydown", event => {
            if (!["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
            event.preventDefault();
            const index = state.tables.findIndex(table => table.id === state.activeId);
            let next = event.key === "ArrowLeft" ? index - 1 : index + 1;
            if (event.key === "Home") next = 0;
            if (event.key === "End") next = state.tables.length - 1;
            state.activeId = state.tables[(next + state.tables.length) % state.tables.length].id;
            savePreferences();
            renderAll();
            byId("tab-" + state.activeId).focus();
        });
        byId("new-timetable").addEventListener("click", () => openNameDialog("create"));
        byId("rename-timetable").addEventListener("click", () => openNameDialog("rename"));
        byId("table-menu-button").addEventListener("click", () => {
            const open = byId("table-menu").hidden;
            byId("table-menu").hidden = !open;
            byId("table-menu-button").setAttribute("aria-expanded", String(open));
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
            confirmAction("시간표 삭제", "‘" + table.name + "’ 시간표와 선택한 강좌를 삭제할까요?", "삭제", async () => {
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
            const button = event.target.closest("[data-section-key], [data-course-choice]");
            if (!button || button.disabled) return;
            byId("course-dialog").close();
            chooseCourse(coursesByKey.get(button.dataset.sectionKey || button.dataset.courseChoice));
        });
        byId("show-conflicts").addEventListener("click", () => {
            byId("course-dialog-title").textContent = "겹치는 수업 시간";
            byId("course-dialog-body").innerHTML = '<ul class="conflict-list">' + findConflicts(selectedCourses()).map(conflict => `<li><strong>${days[conflict.day - 1]}요일 ${conflict.period}교시</strong><br>${conflict.courses.map(course => escapeHtml(course.name + " " + course.section + "분반")).join(" · ")}</li>`).join("") + '</ul><p class="subtle import-note">시간이 겹치는 상태에서도 시간표는 저장됩니다.</p>';
            byId("course-dialog-actions").innerHTML = '<button type="button" class="button primary" data-close-dialog>확인</button>';
            byId("course-dialog").showModal();
        });
        byId("open-completed").addEventListener("click", () => byId("completed-dialog").showModal());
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
            const codes = [...byId("completed-rows").querySelectorAll('input:checked')].map(input => input.value);
            if (await mutate("completed", { codes, expectedVersion: state.completedVersion })) {
                state.hideCompleted = true;
                byId("hide-completed").checked = true;
                savePreferences();
                renderCatalog();
                byId("completed-dialog").close();
                toast("이수 과목 " + state.completed.length + "개를 등록했습니다.");
            }
        });
        byId("clear-completed").addEventListener("click", async () => {
            if (await mutate("completed", { codes: [], expectedVersion: state.completedVersion })) {
                byId("completed-dialog").close();
                toast("이수 과목 제외 목록을 해제했습니다.");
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
            byId("admin-link").hidden = session.user.role !== "ADMIN";
            byId("student-summary").textContent = session.user.name + " · " + session.user.grade + "학년";
            byId("student-summary").title = studentId + " · " + session.user.major;
            const [data, workspace] = await Promise.all([requestApi("catalog"), requestApi("workspace")]);
            const preferences = readPreferences();
            state.hideCompleted = preferences.hideCompleted ?? workspace.completed.length > 0;
            byId("hide-completed").checked = state.hideCompleted;
            applyWorkspace(workspace, preferences.activeId);
            catalog = data.courses;
            coursesByKey = new Map(catalog.map(course => [keyOf(course), course]));
            periodCount = Math.max(9, data.maxPeriod);
            dayCount = catalog.some(course => course.meetings.some(meeting => meeting.day > 5)) ? 7 : 5;
            const codes = [...new Set(catalog.map(course => course.code))].sort();
            colors = new Map(codes.map((code, index) => [code, palette[index % palette.length]]));
            buildGrid();
            renderAll();
            byId("save-status").textContent = "DB에서 불러옴";
            for (const control of ["new-timetable", "table-menu-button", "open-completed", "logout"]) byId(control).disabled = false;
        } catch (error) {
            byId("list-message").hidden = false;
            byId("list-message").innerHTML = '강좌 목록을 불러오지 못했습니다.<br><button class="button secondary" type="button" id="retry-catalog">다시 불러오기</button>';
            byId("retry-catalog").addEventListener("click", () => location.reload());
        }
    }

    start();
})();
