import { isCommonOffering, makeAffiliationMatcher, makeOwnMajorMatcher } from "./course-affiliation.js?v=my-page-1";

const days = ["월", "화", "수", "목", "금", "토", "일"];
const liberalAreas = [
    ["리버럴아츠 기본", ["기초학업", "혜화인성", "균형중점"]],
    ["리버럴아츠 핵심", ["인문학", "사회과학", "자연과학"]]
];
const departmentCommon = "공통 (교양 등)";
const standardCategories = ["전공필수", "전공선택", "교양", "일반선택", "교직과목"];
const ownCategoryByGeneral = new Map([["전공필수", "내 전공필수"], ["전공선택", "내 전공선택"]]);
const generalCategoryByOwn = new Map([...ownCategoryByGeneral].map(([general, own]) => [own, general]));
const buildingNames = new Map([
    ["1호관", "창학관"],
    ["2호관", "응용과학관"],
    ["3호관", "학생회관"],
    ["4호관", "공학관"],
    ["6호관", "인문사회관"],
    ["7호관", "기초과학관"],
    ["8호관", "The 4th Edu-Park"],
    ["10호관", "지산도서관"],
    ["11호관", "공학실험관"],
    ["12호관", "한의학관"],
    ["14호관", "입학홍보관"],
    ["15호관", "혜화문화관"],
    ["19호관", "문무관"],
    ["22호관", "30주년기념관"],
    ["24호관", "융합과학관"],
    ["25호관", "산학협력관"],
    ["27호관", "하모니동"]
]);
const collator = new Intl.Collator("ko", { numeric: true });
const byId = id => document.getElementById(id);
const labeled = values => values.map(value => [value, value]);
const areaKey = (area, subarea) => area + "/" + subarea;

function departmentPath(course) {
    const { offeringCollege: college = "", offeringDepartment: department = "", offeringMajor: major = "" } = course.source ?? {};
    const path = [college.trim(), department.trim(), major.trim()];
    if (isCommonOffering(course.source ?? {})) return [departmentCommon];
    const names = path.filter((name, index) => name && path.indexOf(name) === index);
    return names.length ? names : ["미분류"];
}

function element(tag, text = "", className = "") {
    const node = document.createElement(tag);
    node.textContent = text;
    node.className = className;
    return node;
}

function makeDepartmentTree(paths) {
    const roots = new Map();
    for (const path of paths) {
        let branch = roots;
        path.forEach((name, index) => {
            if (!branch.has(name)) branch.set(name, { name, children: new Map(), value: null });
            const node = branch.get(name);
            if (index === path.length - 1) node.value = JSON.stringify(path);
            branch = node.children;
        });
    }
    function sections(branch) {
        return [...branch.values()].sort((a, b) => collator.compare(a.name, b.name)).map(node => ({
            label: node.name, value: node.value, children: sections(node.children)
        }));
    }
    return sections(roots);
}

function groupValues(entries) {
    return new Map(entries.map(([value, label]) => [value, label]));
}

function mountSavedFilters(saved, initialName, snapshot, apply, persist) {
    const menu = byId("saved-filters");
    const summary = menu.querySelector("summary");
    const caption = byId("saved-filter-caption");
    const form = byId("save-filter-form");
    const nameInput = byId("save-filter-name");
    const message = byId("save-filter-message");
    const list = byId("saved-filter-list");
    let entries = saved;
    let selectedName = entries.some(entry => entry.name === initialName) ? initialName : "";

    function renderSelection() {
        caption.textContent = selectedName || "저장 필터";
        summary.title = selectedName ? "저장 필터 · " + selectedName : "저장 필터";
        menu.classList.toggle("filter-active", Boolean(selectedName));
    }

    function clearSelection() {
        if (!selectedName) return;
        selectedName = "";
        renderSelection();
    }

    function showMessage(text) {
        message.textContent = text;
        message.hidden = !text;
    }

    function update(next) {
        const previous = entries;
        const previousName = selectedName;
        entries = next;
        if (!entries.some(entry => entry.name === selectedName)) selectedName = "";
        if (!persist()) {
            entries = previous;
            selectedName = previousName;
            showMessage("브라우저에 필터를 저장하지 못했습니다.");
            return false;
        }
        render();
        return true;
    }

    function render() {
        renderSelection();
        byId("saved-filters-empty").hidden = entries.length > 0;
        list.replaceChildren(...entries.map((entry, index) => {
            const item = element("li");
            const load = element("button", entry.name, "apply-saved-filter");
            load.type = "button";
            load.title = entry.name;
            load.setAttribute("aria-label", entry.name + " 불러오기");
            load.addEventListener("click", () => {
                selectedName = entry.name;
                renderSelection();
                apply(entry.settings);
                showMessage("");
                menu.open = false;
                menu.querySelector("summary").focus();
            });
            const defaultLabel = entry.isDefault ? "기본값 해제" : "기본값 지정";
            const defaultButton = element("button", defaultLabel, "text-button default-saved-filter");
            defaultButton.type = "button";
            defaultButton.classList.toggle("is-default", Boolean(entry.isDefault));
            defaultButton.setAttribute("aria-label", entry.name + " " + defaultLabel);
            defaultButton.addEventListener("click", () => {
                if (!update(entries.map((preset, row) => ({ ...preset, isDefault: row === index && !entry.isDefault })))) return;
                showMessage("");
                list.children[index].querySelector(".default-saved-filter").focus();
            });
            const remove = element("button", "삭제", "text-button delete-saved-filter");
            remove.type = "button";
            remove.setAttribute("aria-label", entry.name + " 삭제");
            remove.addEventListener("click", () => {
                if (!update(entries.filter((_, row) => row !== index))) return;
                showMessage("");
                nameInput.focus();
            });
            item.append(load, defaultButton, remove);
            return item;
        }));
    }

    nameInput.addEventListener("input", () => showMessage(""));
    form.addEventListener("submit", event => {
        event.preventDefault();
        const name = nameInput.value.trim();
        if (!name) { showMessage("필터 이름을 입력하세요."); return; }
        if (entries.some(entry => entry.name === name)) {
            showMessage("이미 있는 이름입니다. 다른 이름을 입력하세요.");
            return;
        }
        if (update([...entries, { name, settings: snapshot() }])) {
            form.reset();
            showMessage("");
        }
    });
    render();
    return {
        entries: () => entries,
        selectedName: () => selectedName,
        clearSelection
    };
}

export function createCatalogFilters(catalog, saved, { getStudent, onChange, persist, periodHours, freshLogin }) {
    const search = byId("search");
    const showCanceled = byId("show-canceled");
    const hideOverlap = byId("hide-overlap");
    const hideCompleted = byId("hide-completed");
    const hideOtherDepartments = byId("hide-other-departments");
    const dropdowns = [];
    const paths = catalog.map(departmentPath);
    const offeringsByPath = new Map(paths.map((path, index) => [JSON.stringify(path), catalog[index].source]));
    const membership = new Map(catalog.map((course, index) => [course, {
        category: [course.filters.category],
        liberal: [areaKey(course.filters.area, course.filters.subarea)],
        year: [course.year === null ? "allYears" : String(course.year)],
        day: course.meetings.length ? [...new Set(course.meetings.map(meeting => String(meeting.day)))] : ["unscheduled"],
        period: course.meetings.some(meeting => meeting.periods.length)
            ? [...new Set(course.meetings.flatMap(meeting => meeting.periods.map(String)))]
            : ["unscheduled"],
        credit: [course.credits !== null && course.credits >= 4 ? "4+" : String(course.credits)],
        lecture: [course.filters.lectureType],
        grading: [course.filters.gradeEvaluation],
        building: course.filters.buildings,
        department: [JSON.stringify(paths[index])]
    }]));
    const dayCount = [...membership.values()].some(values => values.day.includes("7")) ? 7 : 6;
    const periods = new Set(periodHours.keys());
    for (const values of membership.values()) {
        for (const value of values.period) {
            if (value !== "unscheduled") periods.add(Number(value));
        }
    }
    const periodOptions = [...periods].sort((a, b) => a - b).map(period => {
        const clock = periodHours[period]?.[0];
        return [String(period), period + "교시" + (clock ? " (" + clock + ")" : "")];
    });
    periodOptions.push(["unscheduled", "시간 미정"]);
    const roomGroups = [...new Set(catalog.flatMap(course => course.filters.buildings))].sort(collator.compare);
    const buildingOptions = roomGroups.map(value => {
        const name = buildingNames.get(value);
        return [value, name ? `${value} (${name})` : value];
    });
    const groups = new Map([
        ["category", ["이수구분", labeled([...ownCategoryByGeneral.values(), ...standardCategories])]],
        ["liberal", ["교양영역", liberalAreas.flatMap(([area, subareas]) => subareas.map(subarea => [areaKey(area, subarea), subarea]))]],
        ["year", ["학년", [...[1, 2, 3, 4, 5, 6].map(value => [String(value), value + "학년"]), ["allYears", "전 학년 대상"]]]],
        ["day", ["요일", [...days.slice(0, dayCount).map((value, index) => [String(index + 1), value]), ["unscheduled", "시간 미정"]]]],
        ["period", ["시간", periodOptions]],
        ["credit", ["학점", [["0", "0학점"], ["1", "1학점"], ["2", "2학점"], ["3", "3학점"], ["4+", "4학점 이상"]]]],
        ["lecture", ["수업 형태", labeled(["오프라인", "블렌디드", "사이버강의", "온라인", "미분류"])]],
        ["grading", ["성적평가", labeled(["상대평가", "절대평가", "P·NP", "미분류"])]],
        ["building", ["건물", buildingOptions]],
        ["department", ["개설학과", paths.map(path => [JSON.stringify(path), path.at(-1)])]]
    ].map(([id, [label, entries]]) => [id, { label, options: groupValues(entries), checked: new Set(), counts: new Map() }]));
    const departmentTree = makeDepartmentTree(paths);
    const ownCategoryByCourse = new Map();
    let matchOwnMajor = null;

    function selectedValues(id) {
        return [...groups.get(id).checked];
    }

    function isFull(id) {
        const group = groups.get(id);
        if (id === "category") return standardCategories.every(value => group.checked.has(value));
        return group.checked.size === group.options.size;
    }

    function setGroup(id, values) {
        const group = groups.get(id);
        const defaults = id === "category" ? standardCategories : group.options.keys();
        group.checked = new Set(values === null ? defaults : values.filter(value =>
            group.options.has(value) && (id !== "category" || !generalCategoryByOwn.has(value) || matchOwnMajor)));
    }

    for (const [id, group] of groups) {
        for (const values of membership.values()) {
            for (const value of values[id]) group.counts.set(value, (group.counts.get(value) || 0) + 1);
        }
    }

    function refreshOwnMajor() {
        matchOwnMajor = makeOwnMajorMatcher(getStudent());
        ownCategoryByCourse.clear();
        const counts = groups.get("category").counts;
        for (const own of generalCategoryByOwn.keys()) counts.delete(own);
        if (matchOwnMajor) {
            for (const course of catalog) {
                const own = ownCategoryByGeneral.get(course.filters.category);
                if (own && matchOwnMajor(course.source)) {
                    ownCategoryByCourse.set(course, own);
                    counts.set(own, (counts.get(own) ?? 0) + 1);
                }
            }
        }
        sync();
    }

    function defaultYears() {
        const grade = Number(getStudent()?.grade);
        if (!Number.isInteger(grade) || grade < 1) return null;
        return [...groups.get("year").options.keys()].filter(value => value === "allYears" || Number(value) <= grade);
    }

    function filterSettings(forPreset = false) {
        const years = groups.get("year");
        const defaultSelection = defaultYears() ?? [...years.options.keys()];
        const hasDefaultYears = years.checked.size === defaultSelection.length
            && defaultSelection.every(value => years.checked.has(value));
        const selectedGroups = [...groups.keys()].filter(id => id === "year" ? forPreset || !hasDefaultYears : !isFull(id));
        return {
            search: search.value,
            hideOverlap: hideOverlap.checked,
            showCanceled: showCanceled.checked,
            hideOtherDepartments: hideOtherDepartments.checked,
            groups: Object.fromEntries(selectedGroups.map(id => [id, selectedValues(id)]))
        };
    }

    function restoreFilters(settings, fromPreset = false) {
        search.value = typeof settings?.search === "string" ? settings.search : "";
        hideOverlap.checked = settings?.hideOverlap ?? hideOverlap.defaultChecked;
        showCanceled.checked = settings?.showCanceled ?? showCanceled.defaultChecked;
        hideOtherDepartments.checked = settings?.hideOtherDepartments ?? hideOtherDepartments.defaultChecked;
        for (const id of groups.keys()) {
            const values = settings?.groups?.[id];
            const defaults = id === "year" && !fromPreset ? defaultYears() : null;
            setGroup(id, Array.isArray(values) ? values : defaults);
        }
        alignLiberal();
    }

    const presets = Array.isArray(saved?.presets)
        ? saved.presets.filter(entry => typeof entry?.name === "string" && entry.settings) : [];
    const defaultPreset = freshLogin ? presets.find(entry => entry.isDefault) : undefined;
    refreshOwnMajor();
    restoreFilters(defaultPreset?.settings ?? saved, Boolean(defaultPreset));
    if (defaultPreset) hideCompleted.checked = defaultPreset.settings.hideCompleted ?? hideCompleted.defaultChecked;

    function selectionLabel(id) {
        const group = groups.get(id);
        if (isFull(id)) return "전체";
        const values = selectedValues(id);
        return values.length === 1 ? group.options.get(values[0]) : values.length + "개";
    }

    function availableLiberal() {
        return groups.get("category").checked.has("교양");
    }

    // The liberal arts category is on exactly when at least one of its areas is selected.
    function alignLiberal() {
        const areas = groups.get("liberal").checked;
        if (!availableLiberal()) areas.clear();
        else if (!areas.size) groups.get("category").checked.delete("교양");
    }

    function sync() {
        for (const dropdown of dropdowns) {
            let summary = selectionLabel(dropdown.id);
            if (dropdown.id === "category" && availableLiberal() && !isFull("liberal")) {
                const liberalLabel = selectionLabel("liberal");
                summary = summary === "전체" ? liberalLabel : summary + " · " + liberalLabel;
            }
            dropdown.summary.textContent = summary;
            dropdown.summary.parentElement.title = dropdown.label + " " + summary;
            dropdown.details.classList.toggle("filter-active", !isFull(dropdown.id) || summary !== "전체");
            for (const item of dropdown.inputs) {
                const group = groups.get(item.id);
                const count = item.values.filter(value => group.checked.has(value)).length;
                item.input.checked = count === item.values.length;
                item.input.indeterminate = count > 0 && count < item.values.length;
                if (item.id === "category" && item.values[0] === "교양" && availableLiberal() && !isFull("liberal")) {
                    item.input.checked = false;
                    item.input.indeterminate = true;
                }
                if (item.id === "category" && generalCategoryByOwn.has(item.values[0])) {
                    item.input.disabled = !matchOwnMajor;
                    item.row.title = matchOwnMajor ? "" : "상단에서 소속을 등록하면 사용할 수 있습니다.";
                    item.counter.textContent = group.counts.get(item.values[0]) ?? 0;
                }
            }
        }
    }

    function changed() {
        savedFilters.clearSelection();
        sync();
        onChange();
    }

    function selectCategory(value) {
        const checked = groups.get("category").checked;
        const general = generalCategoryByOwn.get(value);
        if (general) {
            if (isFull("category")) checked.clear();
            checked.delete(general);
        } else {
            checked.delete(ownCategoryByGeneral.get(value));
        }
        checked.add(value);
    }

    function option(dropdown, id, label, values) {
        const row = element("label", "", "filter-option");
        const input = element("input");
        input.type = "checkbox";
        if (values.length === 1) input.value = values[0];
        const group = groups.get(id);
        const count = values.reduce((sum, value) => sum + (group.counts.get(value) || 0), 0);
        const counter = element("span", String(count), "filter-option-count");
        row.append(input, element("span", label), counter);
        dropdown.inputs.push({ id, values, input, row, counter });
        input.addEventListener("change", () => {
            for (const value of values) {
                if (!input.checked) group.checked.delete(value);
                else if (id === "category") selectCategory(value);
                else group.checked.add(value);
            }
            if (id === "category" && values[0] === "교양") setGroup("liberal", input.checked ? null : []);
            if (id === "liberal" && group.checked.size) selectCategory("교양");
            alignLiberal();
            changed();
        });
        return row;
    }

    function liberalOptions(dropdown) {
        const options = element("div", "", "filter-branch liberal-options");
        for (const [area, subareas] of liberalAreas) {
            const values = subareas.map(subarea => areaKey(area, subarea));
            const children = element("div", "", "filter-branch");
            children.append(...subareas.map((label, index) => option(dropdown, "liberal", label, [values[index]])));
            options.append(option(dropdown, "liberal", area, values), children);
        }
        return options;
    }

    function departmentOptions(dropdown, node) {
        if (!node.children.length) return option(dropdown, "department", node.label, [node.value]);
        const branch = element("div");
        const children = element("div", "", "filter-branch");
        const descendants = current => [...(current.value === null ? [] : [current.value]), ...current.children.flatMap(descendants)];
        if (node.value !== null) children.append(option(dropdown, "department", node.label + " 전체 개설", [node.value]));
        children.append(...node.children.map(child => departmentOptions(dropdown, child)));
        branch.append(option(dropdown, "department", node.label, descendants(node)), children);
        return branch;
    }

    function mount(id) {
        const group = groups.get(id);
        const details = byId(id + "-filter");
        const summary = element("strong");
        const caption = element("summary");
        caption.append(element("span", group.label), summary);
        const menu = element("div", "", "filter-menu");
        const controls = element("div", "", "filter-menu-actions");
        const options = element("div", "", "filter-options");
        const dropdown = { id, label: group.label, details, summary, inputs: [] };
        dropdowns.push(dropdown);
        for (const [action, label] of [[null, "전체 선택"], [[], "전체 해제"]]) {
            const button = element("button", label, "text-button");
            button.type = "button";
            button.addEventListener("click", () => {
                setGroup(id, action);
                if (id === "category") setGroup("liberal", action);
                changed();
            });
            controls.append(button);
        }
        if (id === "department") {
            options.append(...departmentTree.map(node => departmentOptions(dropdown, node)));
        } else {
            for (const [value, label] of group.options) {
                options.append(option(dropdown, id, label, [value]));
                if (id === "category" && value === "교양") options.append(liberalOptions(dropdown));
            }
        }
        menu.append(controls, options);
        details.append(caption, menu);
    }

    for (const id of groups.keys()) if (id !== "liberal") mount(id);
    const menus = [...document.querySelectorAll(".filters .filter-popup")];
    for (const details of menus) {
        details.querySelector("summary").addEventListener("click", () => {
            for (const other of menus) if (other !== details) other.open = false;
        });
    }
    document.addEventListener("click", event => {
        if (event.composedPath().some(node => menus.includes(node))) return;
        menus.forEach(details => { details.open = false; });
    });
    document.addEventListener("keydown", event => {
        if (event.key !== "Escape") return;
        for (const details of menus) if (details.open) {
            details.open = false;
            details.querySelector("summary").focus();
        }
    });
    search.addEventListener("input", changed);
    hideOverlap.addEventListener("change", changed);
    showCanceled.addEventListener("change", changed);
    hideOtherDepartments.addEventListener("change", changed);
    byId("reset-filters").addEventListener("click", () => {
        restoreFilters();
        hideCompleted.checked = hideCompleted.defaultChecked;
        changed();
    });
    const savedFilters = mountSavedFilters(
        presets,
        defaultPreset?.name ?? saved?.selectedPresetName,
        () => ({ ...filterSettings(true), hideCompleted: hideCompleted.checked }),
        settings => {
            restoreFilters(settings, true);
            hideCompleted.checked = settings.hideCompleted ?? hideCompleted.defaultChecked;
            sync();
            onChange();
        },
        persist
    );
    sync();

    function affiliationMatcher() {
        const selectedOfferings = isFull("department") ? [] : selectedValues("department")
            .map(value => offeringsByPath.get(value)).filter(Boolean);
        return makeAffiliationMatcher(getStudent(), selectedOfferings);
    }

    return {
        refreshOwnMajor,
        clearSavedFilterSelection: savedFilters.clearSelection,
        affiliationDecision(course) {
            return affiliationMatcher()(course);
        },
        preferences() {
            return { ...filterSettings(), presets: savedFilters.entries(), selectedPresetName: savedFilters.selectedName() };
        },
        matcher() {
            const query = search.value.trim().toLocaleLowerCase("ko");
            const showClosed = showCanceled.checked;
            const activeGroups = [...groups].filter(([id]) => !isFull(id) && (id !== "liberal" || availableLiberal()));
            const matchAffiliation = hideOtherDepartments.checked ? affiliationMatcher() : null;
            return course => {
                if (!showClosed && !course.offered) return false;
                if (query && ![course.name, course.code, course.professor, ...course.meetings.map(meeting => meeting.room)]
                    .some(value => value.toLocaleLowerCase("ko").includes(query))) return false;
                const values = membership.get(course);
                for (const [id, group] of activeGroups) {
                    if (id === "liberal" && course.filters.category !== "교양") continue;
                    if (id === "category" && group.checked.has(ownCategoryByCourse.get(course))) continue;
                    const relevant = values[id];
                    const matches = id === "day" || id === "period" || id === "building"
                        ? relevant.every(value => group.checked.has(value))
                        : relevant.some(value => group.checked.has(value));
                    if (!matches) return false;
                }
                return !matchAffiliation || matchAffiliation(course).visible;
            };
        }
    };
}
