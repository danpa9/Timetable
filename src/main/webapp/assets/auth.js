import { createAffiliationSelector } from "./affiliation.js?v=affiliation-1";

(() => {
    "use strict";
    const form = document.getElementById("auth-form");
    const button = document.getElementById("auth-submit");
    const errorMessage = document.getElementById("auth-error");
    const registering = form.dataset.mode === "register";
    let csrfToken = "";
    let affiliation;
    let submitting = false;

    function showError(message) {
        errorMessage.textContent = message;
        errorMessage.hidden = false;
    }

    async function initialize() {
        try {
            const response = await fetch("api/session", { cache: "no-store", signal: AbortSignal.timeout(20000) });
            if (!response.ok) throw new Error();
            const session = await response.json();
            if (session.authenticated) { location.replace("./"); return; }
            csrfToken = session.csrfToken;
            if (registering) {
                const response = await fetch("api/departments", { cache: "no-store", signal: AbortSignal.timeout(20000) });
                if (!response.ok) throw new Error("소속 목록을 불러오지 못했습니다.");
                affiliation = createAffiliationSelector(form.querySelector("[data-affiliation-fields]"), await response.json());
            }
            button.disabled = false;
        } catch (error) {
            showError((error.message || "서버에 연결하지 못했습니다.") + " 페이지를 새로고침하세요.");
        }
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (submitting || !csrfToken) return;
        const payload = Object.fromEntries(new FormData(form));
        if (registering) {
            try { Object.assign(payload, affiliation.value()); }
            catch (error) { showError(error.message); return; }
            const password = payload.password;
            if ([...password].length < 8 || password.length > 128) {
                showError("비밀번호는 8자 이상 128자 이하로 입력하세요.");
                document.getElementById("password").focus();
                return;
            }
            if (!/\p{L}/u.test(password) || !/\p{Nd}/u.test(password) || !/[\p{P}\p{S}]/u.test(password)) {
                showError("비밀번호에 문자, 숫자, 특수기호를 각각 하나 이상 포함하세요.");
                document.getElementById("password").focus();
                return;
            }
            const confirmation = document.getElementById("password-confirm");
            if (password !== confirmation.value) {
                showError("비밀번호 확인이 일치하지 않습니다.");
                confirmation.focus();
                return;
            }
        }
        submitting = true;
        button.disabled = true;
        errorMessage.hidden = true;
        try {
            const response = await fetch("api/" + form.dataset.mode, {
                method: "POST",
                headers: { "Content-Type": "application/json", "X-CSRF-Token": csrfToken },
                body: JSON.stringify(payload),
                signal: AbortSignal.timeout(20000)
            });
            const result = await response.json();
            if (!response.ok) {
                if (registering && response.status === 409) document.getElementById("student-id").focus();
                throw new Error(result.message || "입력 내용을 확인하세요.");
            }
            try { sessionStorage.setItem("dju.timetable.login-pending", result.user.studentId); }
            catch (error) { /* The login itself does not depend on browser storage. */ }
            location.replace("./");
        } catch (error) {
            showError(error.message || "서버에 연결하지 못했습니다. 다시 시도하세요.");
        } finally {
            submitting = false;
            button.disabled = false;
        }
    });

    initialize();
})();
