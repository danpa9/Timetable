import { createAffiliationSelector } from "./affiliation.js?v=my-page-1";
import { requestApi } from "./api.js?v=requests-1";
import { passwordProblem } from "./password-policy.js?v=my-page-1";

const maxAdditionalMajors = 4;
const byId = id => document.getElementById(id);
const additionalSelectors = new Map();
let departments = [];
let primarySelector = null;

function show(output, text, isError = false) {
    output.textContent = text;
    output.classList.toggle("error", isError);
}

function updateAdditionalControls() {
    byId("additional-empty").hidden = additionalSelectors.size > 0;
    byId("add-major").disabled = additionalSelectors.size >= maxAdditionalMajors;
}

function addMajor(saved) {
    const row = byId("additional-major-template").content.firstElementChild.cloneNode(true);
    const selector = createAffiliationSelector(row.querySelector(".affiliation-fields"), departments);
    const type = row.querySelector('[name="type"]');
    if (saved) {
        type.value = saved.type;
        selector.select(saved);
    }
    row.querySelector("[data-remove-major]").addEventListener("click", () => {
        additionalSelectors.delete(row);
        row.remove();
        updateAdditionalControls();
        byId("add-major").focus();
    });
    additionalSelectors.set(row, () => ({ type: type.value, ...selector.value() }));
    byId("additional-majors").append(row);
    updateAdditionalControls();
    return type;
}

function renderStudent(student) {
    byId("profile-id").textContent = student.studentId;
    byId("profile-name").textContent = student.name;
    byId("password-username").value = student.studentId;
    byId("grade").value = String(student.grade);
    primarySelector.select({
        ...student,
        major: student.major === student.departmentName ? "" : student.major
    });
    additionalSelectors.clear();
    byId("additional-majors").replaceChildren();
    student.additionalMajors.forEach(addMajor);
    updateAdditionalControls();
}

function bindForm(formId, buttonId, messageId, save) {
    const button = byId(buttonId);
    const message = byId(messageId);
    byId(formId).addEventListener("submit", async event => {
        event.preventDefault();
        if (button.disabled) return;
        button.disabled = true;
        show(message, "");
        try { show(message, await save()); }
        catch (error) { show(message, error.message, true); }
        finally { button.disabled = false; }
    });
}

async function saveProfile() {
    const session = await requestApi("profile", {
        grade: byId("grade").value,
        ...primarySelector.value(),
        additionalMajors: [...additionalSelectors.values()].map(value => value())
    });
    if (!session.authenticated) {
        location.replace("login.jsp");
        return "";
    }
    renderStudent(session.user);
    return "학적 정보를 저장했습니다.";
}

async function savePassword() {
    const newPassword = byId("new-password").value;
    const problem = passwordProblem(newPassword);
    if (problem) throw new Error(problem);
    if (newPassword !== byId("confirm-password").value) throw new Error("새 비밀번호 확인이 일치하지 않습니다.");
    await requestApi("password", { currentPassword: byId("current-password").value, newPassword });
    byId("password-form").reset();
    return "비밀번호를 변경했습니다.";
}

async function start() {
    try {
        const session = await requestApi("session");
        if (!session.authenticated) {
            location.replace("login.jsp");
            return;
        }
        departments = await requestApi("departments");
        primarySelector = createAffiliationSelector(byId("primary-fields"), departments);
        renderStudent(session.user);
        byId("add-major").addEventListener("click", () => addMajor().focus());
        bindForm("profile-form", "save-profile", "profile-message", saveProfile);
        bindForm("password-form", "save-password", "password-message", savePassword);
        byId("profile-form").hidden = false;
        byId("password-form").hidden = false;
        show(byId("page-message"), "");
    } catch (error) {
        show(byId("page-message"), error.message + " 페이지를 새로고침하세요.", true);
    }
}

start();
