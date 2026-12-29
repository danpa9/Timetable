import { requestApi } from "./api.js?v=requests-1";

const statuses = { RECEIVED: "접수", IN_PROGRESS: "진행 중", DONE: "완료" };
const byId = id => document.getElementById(id);
const dateFormat = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeStyle: "short" });
let user = null;
let requests = [];

function show(output, text, isError = false) {
    output.textContent = text;
    output.classList.toggle("error", isError);
}

function renderFilter() {
    const filter = byId("status-filter");
    const selected = filter.value;
    const count = status => requests.filter(request => request.status === status).length;
    filter.replaceChildren(new Option("전체 " + requests.length, ""),
        ...Object.entries(statuses).map(([status, label]) => new Option(label + " " + count(status), status)));
    filter.value = selected;
}

function statusControl(request) {
    const label = document.createElement("label");
    const select = document.createElement("select");
    select.className = "text-input";
    select.setAttribute("aria-label", "‘" + request.title + "’ 처리 상태");
    select.append(...Object.entries(statuses).map(([status, text]) => new Option(text, status)));
    select.value = request.status;
    select.addEventListener("change", () => update(select, "admin/requests/status",
        { id: request.id, status: select.value, expectedStatus: request.status },
        "‘" + request.title + "’ 처리 상태를 바꿨습니다. (" + statuses[select.value] + ")"));
    label.append("처리 상태", select);
    return label;
}

function deleteControl(request) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "text-button danger-text";
    button.textContent = "삭제";
    button.setAttribute("aria-label", "‘" + request.title + "’ 삭제");
    button.addEventListener("click", () => {
        if (confirm("‘" + request.title + "’ 요청을 삭제할까요?")) {
            update(button, "requests/delete", { id: request.id }, "요청을 삭제했습니다.");
        }
    });
    return button;
}

function requestItem(request) {
    const item = byId("request-template").content.firstElementChild.cloneNode(true);
    const status = item.querySelector(".request-status");
    item.querySelector("h3").textContent = request.title;
    status.textContent = statuses[request.status];
    status.dataset.status = request.status;
    const isAdmin = user.role === "ADMIN";
    item.querySelector(".request-meta").textContent = [
        isAdmin ? request.studentName + " (" + request.studentId + ")" : "",
        "등록 " + dateFormat.format(request.createdAt),
        request.statusChangedAt ? "상태 변경 " + dateFormat.format(request.statusChangedAt) : ""
    ].filter(Boolean).join(" · ");
    item.querySelector(".request-text").textContent = request.body;
    const actions = item.querySelector(".request-actions");
    if (request.studentId === user.studentId && request.status === "RECEIVED") actions.append(deleteControl(request));
    if (isAdmin) actions.append(statusControl(request));
    return item;
}

function renderList() {
    const status = byId("status-filter").value;
    const visible = requests.filter(request => !status || request.status === status);
    byId("request-list").replaceChildren(...visible.map(requestItem));
    byId("request-empty").hidden = visible.length > 0;
    byId("request-empty").textContent = status ? "‘" + statuses[status] + "’ 상태의 요청이 없습니다." : "등록된 요청이 없습니다.";
}

async function loadRequests() {
    const listing = await requestApi(user.role === "ADMIN" ? "admin/requests" : "requests");
    requests = listing.requests;
    byId("request-truncated").hidden = !listing.truncated;
    renderFilter();
    renderList();
}

async function update(control, path, payload, done) {
    const message = byId("list-message");
    control.disabled = true;
    show(message, "");
    let failure = "";
    try { await requestApi(path, payload); }
    catch (error) { failure = error.message; }
    // Reload after a failure too: the request may have changed or disappeared in another window.
    try {
        await loadRequests();
        show(message, failure || done, Boolean(failure));
    } catch (error) {
        show(message, failure || done + " 최신 목록을 보려면 페이지를 새로고침하세요.", Boolean(failure));
        control.disabled = false;
    }
}

async function submitRequest(event) {
    event.preventDefault();
    const button = byId("save-request");
    const message = byId("form-message");
    if (button.disabled) return;
    const title = byId("request-title").value.trim();
    const body = byId("request-body").value.trim();
    if (!title || !body) { show(message, "제목과 내용을 입력하세요.", true); return; }
    button.disabled = true;
    show(message, "");
    try {
        await requestApi("requests/create", { title, body });
        byId("request-form").reset();
        byId("status-filter").value = "";
        show(message, "요청을 등록했습니다.");
        await loadRequests();
    } catch (error) {
        show(message, error.message, true);
    } finally {
        button.disabled = false;
    }
}

async function start() {
    try {
        const session = await requestApi("session");
        if (!session.authenticated) { location.replace("login.jsp"); return; }
        user = session.user;
        if (user.role === "ADMIN") byId("request-list-title").textContent = "모든 요청";
        await loadRequests();
        byId("request-form").addEventListener("submit", submitRequest);
        byId("status-filter").addEventListener("change", () => { show(byId("list-message"), ""); renderList(); });
        byId("request-form").hidden = false;
        byId("request-section").hidden = false;
        show(byId("page-message"), "");
    } catch (error) {
        show(byId("page-message"), error.message + " 페이지를 새로고침하세요.", true);
    }
}

start();
