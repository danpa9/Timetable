(() => {
    "use strict";
    const form = document.getElementById("auth-form");
    const button = document.getElementById("auth-submit");
    const errorMessage = document.getElementById("auth-error");
    let csrfToken = "";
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
            button.disabled = false;
        } catch (error) {
            showError("서버에 연결하지 못했습니다. 페이지를 새로고침하세요.");
        }
    }

    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (submitting || !csrfToken) return;
        const payload = Object.fromEntries(new FormData(form));
        if (form.dataset.mode === "register" && payload.password !== document.getElementById("password-confirm").value) {
            showError("비밀번호 확인이 일치하지 않습니다.");
            document.getElementById("password-confirm").focus();
            return;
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
            if (!response.ok) throw new Error(result.message || "입력 내용을 확인하세요.");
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
