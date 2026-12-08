const defaultShare = .53;
const storageKey = "timetable.catalogPanelShare";

export function bindPanelDivider(workspace, divider) {
    let preferredShare = defaultShare;
    let activePointer = null;
    let pointerOffset = 0;

    try {
        const stored = Number(localStorage.getItem(storageKey));
        if (stored >= .35 && stored <= .72) preferredShare = stored;
    } catch {
        // The divider still works when browser storage is unavailable.
    }

    function applyShare(share, remember = false) {
        const available = workspace.clientWidth - divider.offsetWidth;
        if (!divider.offsetWidth || available <= 0) return;
        const min = Math.max(.35, 340 / available);
        const max = Math.min(.72, 1 - 340 / available);
        const clamped = Math.max(min, Math.min(share, max));
        workspace.style.setProperty("--catalog-share", clamped);
        const percent = Math.round(clamped * 100);
        divider.setAttribute("aria-valuemin", Math.round(min * 100));
        divider.setAttribute("aria-valuemax", Math.round(max * 100));
        divider.setAttribute("aria-valuenow", percent);
        divider.setAttribute("aria-valuetext", `개설강좌 ${percent}%`);
        if (remember) preferredShare = clamped;
    }

    function saveShare() {
        try {
            localStorage.setItem(storageKey, preferredShare);
        } catch {
            // A blocked write does not affect the current layout.
        }
    }

    divider.addEventListener("pointerdown", event => {
        if (!event.isPrimary || event.button !== 0 || event.detail > 1) return;
        activePointer = event.pointerId;
        pointerOffset = event.clientX - divider.getBoundingClientRect().left;
        divider.setPointerCapture(event.pointerId);
        workspace.classList.add("resizing");
    });

    divider.addEventListener("pointermove", event => {
        if (event.pointerId !== activePointer) return;
        const available = workspace.clientWidth - divider.offsetWidth;
        const leftWidth = event.clientX - workspace.getBoundingClientRect().left - pointerOffset;
        applyShare(leftWidth / available, true);
    });

    divider.addEventListener("lostpointercapture", () => {
        activePointer = null;
        workspace.classList.remove("resizing");
        saveShare();
    });

    divider.addEventListener("keydown", event => {
        const current = document.getElementById(divider.getAttribute("aria-controls")).offsetWidth
            / (workspace.clientWidth - divider.offsetWidth);
        const target = { ArrowLeft: current - .025, ArrowRight: current + .025, Home: 0, End: 1 }[event.key];
        if (typeof target !== "number") return;
        event.preventDefault();
        applyShare(target, true);
        saveShare();
    });

    divider.addEventListener("dblclick", () => {
        preferredShare = defaultShare;
        applyShare(preferredShare);
        saveShare();
    });

    new ResizeObserver(() => applyShare(preferredShare)).observe(workspace);
    applyShare(preferredShare);
}
