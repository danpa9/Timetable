let csrfToken = "";

export async function requestApi(path, payload) {
    const options = { cache: "no-store", signal: AbortSignal.timeout(20000) };
    if (payload !== undefined) {
        options.method = "POST";
        options.headers = { "Content-Type": "application/json", "X-CSRF-Token": csrfToken };
        options.body = JSON.stringify(payload);
    }
    let response;
    let result;
    try {
        response = await fetch("api/" + path, options);
        result = await response.json();
    } catch (cause) {
        throw new Error("서버에 연결하지 못했습니다. 연결 상태를 확인한 뒤 다시 시도하세요.");
    }
    if (response.status === 401) location.replace("login.jsp");
    if (!response.ok) throw new Error(result.message || "요청을 처리하지 못했습니다.");
    if (path === "session") csrfToken = result.csrfToken;
    return result;
}
