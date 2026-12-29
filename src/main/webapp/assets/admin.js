(() => {
    "use strict";
    const $ = id => document.getElementById(id);
    const days = ["월", "화", "수", "목", "금", "토", "일"];
    const labels = {added:"추가",changed:"변경",removed:"삭제",unchanged:"유지"};
    let csrf = "", preview = null, busy = false, controller = null;
    const escape = value => String(value ?? "").replace(/[&<>"']/g, char => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[char]));
    const mode = () => document.querySelector('input[name="import-mode"]:checked').value;
    function message(text, kind = "") { $("admin-message").textContent = text; $("admin-message").className = "admin-message " + kind; }
    async function api(path, options = {}) {
        const response = await fetch("api/" + path, {cache:"no-store", signal:AbortSignal.timeout(60000), ...options});
        if (response.status === 401) { location.replace("login.jsp"); throw new Error("로그인 후 이용하세요."); }
        const result = await response.json();
        if (!response.ok) { const error = new Error(result.message || "처리하지 못했습니다. 다시 시도하세요."); error.status = response.status; throw error; }
        return result;
    }
    function updateControls() {
        $("catalog-file").disabled = busy || !csrf;
        $("import-modes").disabled = busy || !preview;
        $("confirm-affected").disabled = busy;
        const impact = preview && (mode() === "NEW_TERM" ? preview.plan.newTermImpact : preview.plan.updateImpact);
        const needsConfirm = preview && (mode() === "NEW_TERM" || impact.items > 0);
        $("confirm-label").hidden = !needsConfirm;
        $("confirm-text").textContent = mode() === "NEW_TERM"
            ? "모든 시간표의 선택 강좌를 비우는 데 동의합니다. 시간표 이름은 유지됩니다."
            : "삭제·폐강된 분반의 선택 강좌가 시간표에서 제거되는 데 동의합니다.";
        $("impact-note").hidden = !preview;
        if (impact) {
            $("impact-note").classList.toggle("attention", !!needsConfirm);
            $("impact-note").textContent = needsConfirm
                ? (mode() === "NEW_TERM" ? "새 학기로 교체합니다. " : "삭제·폐강 분반을 정리합니다. ") + impact.timetables + "개 시간표에서 선택 강좌 " + impact.items + "건이 제거됩니다."
                : "현재 선택된 강좌는 유지됩니다. 강좌 정보와 수업 시간은 새 파일 기준으로 갱신됩니다.";
        }
        const noChanges = preview && mode() === "UPDATE" && preview.plan.added + preview.plan.changed + preview.plan.removed === 0;
        $("apply-import").disabled = busy || !preview?.canApply || (needsConfirm && !$("confirm-affected").checked) || noChanges;
        $("apply-import").textContent = busy ? "처리 중…" : noChanges ? "현재 강좌와 같습니다" : "미리보기 내용 반영";
    }
    async function refreshVisits() {
        try {
            const visits = await api("admin/visits");
            $("active-count").textContent = visits.active.toLocaleString("ko-KR") + "명";
            $("visit-total").textContent = visits.visits.toLocaleString("ko-KR") + "회";
            $("account-count").textContent = visits.accounts.toLocaleString("ko-KR") + "개";
        } catch (error) { /* The catalog tools stay available without the counts. */ }
    }
    async function refreshCurrent() {
        const data = await api("catalog");
        $("current-note").textContent = "현재 " + new Set(data.courses.map(c => c.code)).size + "개 과목 · " + data.courses.length + "개 분반";
    }
    function renderPreview(result, filename) {
        preview = result; const plan = result.plan;
        $("preview-empty").hidden = true; $("import-table-scroll").hidden = false;
        $("preview-count").hidden = false; $("preview-count").textContent = plan.incoming.sections + "개 분반";
        $("preview-description").textContent = filename + " · " + result.sheet + " · " + plan.incoming.courses + "개 과목 · 개설 " + plan.incoming.offered + " / 폐강 " + (plan.incoming.sections - plan.incoming.offered);
        $("change-stats").hidden = !result.canApply;
        $("change-stats").innerHTML = ["added","changed","removed","unchanged"].map(key => '<div class="change-stat ' + key + '"><span>' + labels[key] + '</span><strong>' + plan[key] + '</strong></div>').join("");
        $("import-issues").hidden = result.errorCount + result.warningCount === 0;
        $("import-issues").innerHTML = '<strong>오류 ' + result.errorCount + '건 · 안내 ' + result.warningCount + '건</strong>' + (result.errorCount ? '<p>오류를 수정하고 파일을 다시 선택하세요. 현재 DB에는 반영되지 않았습니다.</p>' : '') + '<ul>' + result.issues.map(issue => '<li class="' + issue.level + '">' + issue.row + '행: ' + escape(issue.message) + '</li>').join('') + '</ul>' + (result.errorCount + result.warningCount > 100 ? '<p>안내는 최대 100건까지 표시합니다.</p>' : '');
        $("import-rows").innerHTML = plan.rows.filter(row => result.canApply || row.change !== "removed").map(row => {
            const c = row.course;
            const times = c.meetings.length ? c.meetings.map(m => escape(days[m.day - 1] + " " + m.periods.join(",") + "교시") + '<small>' + escape(m.room || "강의실 미정") + '</small>').join('') : '시간 미정';
            return '<tr><td><span class="change-label ' + row.change + '">' + labels[row.change] + '</span></td><td>' + escape(c.name) + '<small>' + escape(c.code) + '</small></td><td>' + escape(c.section) + '</td><td>' + escape(c.professor || "미정") + '</td><td>' + escape(c.credits ?? "—") + '</td><td>' + escape(c.category || "미정") + '<small>' + (c.year ? c.year + '학년' : '전체 학년') + '</small></td><td>' + times + '</td><td>' + (c.offered ? '개설' : '폐강') + '</td></tr>';
        }).join('');
        $("preview-footer").textContent = '제목 ' + result.headerRow + '행에서 읽음 · 파일의 전체 목록으로 교체됩니다. 빠진 분반은 삭제 대상입니다.';
        message(result.canApply ? "미리보기를 확인하고 반영 방식을 선택하세요." : "오류가 있어 반영할 수 없습니다.", result.canApply ? "" : "error");
    }
    $("catalog-file").addEventListener("change", async event => {
        const file = event.target.files[0]; if (!file) return;
        if (controller) controller.abort(); controller = new AbortController();
        preview = null; $("confirm-affected").checked = false;
        $("file-name").textContent = file.name;
        $("preview-empty").hidden = false; $("import-table-scroll").hidden = true; $("change-stats").hidden = true; $("import-issues").hidden = true; $("preview-count").hidden = true;
        $("preview-description").textContent = "선택한 엑셀을 읽고 있습니다.";
        if (!/\.xlsx?$/i.test(file.name) || file.size > 5 * 1024 * 1024) { message("5MB 이하의 .xls 또는 .xlsx 파일을 선택하세요.", "error"); updateControls(); return; }
        busy = true; updateControls(); message("엑셀을 읽고 기존 강좌와 비교하는 중입니다…");
        try { renderPreview(await api("admin/preview", {method:"POST", headers:{"Content-Type":"application/octet-stream","X-CSRF-Token":csrf}, body:file, signal:controller.signal}), file.name); }
        catch (error) { if (error.name !== "AbortError") { message(error.message || "파일을 읽지 못했습니다.", "error"); $("preview-description").textContent = "파일을 확인하고 다시 선택하세요."; } }
        finally { busy = false; event.target.value = ""; updateControls(); }
    });
    $("import-modes").addEventListener("change", () => { $("confirm-affected").checked = false; updateControls(); });
    $("confirm-affected").addEventListener("change", updateControls);
    $("apply-import").addEventListener("click", async () => {
        if (busy || !preview?.canApply || $("apply-import").disabled) return;
        busy = true; updateControls(); message("전체 개설강좌에 반영하는 중입니다…");
        try {
            const result = await api("admin/apply", {method:"POST",headers:{"Content-Type":"application/json","X-CSRF-Token":csrf},body:JSON.stringify({token:preview.token,mode:mode(),confirmAffected:$("confirm-affected").checked})});
            preview = null;
            message(result.sections + "개 분반을 반영했습니다. 시간표의 선택 강좌 " + result.clearedItems + "건을 정리했습니다.", "success");
            $("preview-footer").textContent = "반영 완료 · 내 시간표로 돌아가 확인하세요. 다른 창에서 열린 시간표는 새로고침하면 갱신됩니다.";
            $("preview-description").textContent += " · 반영 완료";
            try { await refreshCurrent(); } catch (error) { $("current-note").textContent = "반영 완료 · 새로고침하여 현황을 확인하세요."; }
        } catch (error) {
            message(error.message || "반영 결과를 확인하지 못했습니다. 새로고침하여 현재 강좌를 확인하세요.", "error");
            if (error.status === 409) preview = null;
        } finally { busy = false; updateControls(); }
    });
    (async () => {
        try {
            const session = await api("session");
            if (!session.authenticated) { location.replace("login.jsp"); return; }
            if (session.user.role !== "ADMIN") { location.replace("./"); return; }
            csrf = session.csrfToken; $("admin-user").textContent = session.user.name;
            refreshVisits();
            await refreshCurrent(); updateControls();
        } catch (error) { message(error.message || "서버에 연결하지 못했습니다. 새로고침하세요.", "error"); }
    })();
})();
