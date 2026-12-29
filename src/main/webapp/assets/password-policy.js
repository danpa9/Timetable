/** Returns a message when the password cannot be used, or an empty string. The server applies the same rules. */
export function passwordProblem(password) {
    if ([...password].length < 8 || password.length > 128) return "비밀번호는 8자 이상 128자 이하로 입력하세요.";
    if (!/\p{L}/u.test(password) || !/\p{Nd}/u.test(password) || !/[\p{P}\p{S}]/u.test(password)) {
        return "비밀번호에 문자, 숫자, 특수기호를 각각 하나 이상 포함하세요.";
    }
    return "";
}
