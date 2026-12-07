import { isCommonOffering, makeAffiliationMatcher } from "./course-affiliation.js?v=affiliation-filter-1";

const days = ["월", "화", "수", "목", "금", "토", "일"];
const liberalAreas = [
    ["리버럴아츠 기본", ["기초학업", "혜화인성", "균형중점"]],
    ["리버럴아츠 핵심", ["인문학", "사회과학", "자연과학"]]
];
const departmentCommon = "공통 (교양 등)";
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

export function createCatalogFilters(catalog, saved, getStudent, onChange) {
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
        credit: [course.credits !== null && course.credits >= 4 ? "4+" : String(course.credits)],
        lecture: [course.filters.lectureType],
        grading: [course.filters.gradeEvaluation],
        building: course.filters.buildings,
        department: [JSON.stringify(paths[index])]
    }]));
    const dayCount = [...membership.values()].some(values => values.day.includes("7")) ? 7 : 6;
    const roomGroups = [...new Set(catalog.flatMap(course => course.filters.buildings))].sort(collator.compare);
    const groups = new Map([
        ["category", ["이수구분", labeled(["전공필수", "전공선택", "교양", "일반선택", "교직과목"])]],
        ["liberal", ["교양영역", liberalAreas.flatMap(([area, subareas]) => subareas.map(subarea => [areaKey(area, subarea), subarea]))]],
        ["year", ["학년", [...[1, 2, 3, 4, 5].map(value => [String(value), value + "학년"]), ["allYears", "전 학년 대상"]]]],
        ["day", ["요일", [...days.slice(0, dayCount).map((value, index) => [String(index + 1), value]), ["unscheduled", "시간 미정"]]]],
        ["credit", ["학점", [["0", "0학점"], ["1", "1학점"], ["2", "2학점"], ["3", "3학점"], ["4+", "4학점 이상"]]]],
        ["lecture", ["수업 형태", labeled(["오프라인", "블렌디드", "사이버강의", "온라인", "미분류"])]],
        ["grading", ["성적평가", labeled(["상대평가", "절대평가", "P·NP", "미분류"])]],
        ["building", ["건물", labeled(roomGroups)]],
        ["department", ["개설학과", paths.map(path => [JSON.stringify(path), path.at(-1)])]]
    ].map(([id, [label, entries]]) => [id, { label, options: groupValues(entries), checked: new Set(), counts: new Map() }]));
    const departmentTree = makeDepartmentTree(paths);

    function selectedValues(id) {
        return [...groups.get(id).checked];
    }

    function isFull(id) {
        const group = groups.get(id);
        return group.checked.size === group.options.size;
    }

    function setGroup(id, values) {
        const group = groups.get(id);
        group.checked = new Set(values === null ? group.options.keys() : values.filter(value => group.options.has(value)));
    }

    for (const [id, group] of groups) {
        setGroup(id, Array.isArray(saved?.groups?.[id]) ? saved.groups[id] : null);
        for (const values of membership.values()) {
            for (const value of values[id]) group.counts.set(value, (group.counts.get(value) || 0) + 1);
        }
    }
    search.value = typeof saved?.search === "string" ? saved.search : "";
    hideOverlap.checked = saved?.hideOverlap === true;
    showCanceled.checked = saved?.showCanceled === true;
    hideOtherDepartments.checked = saved?.hideOtherDepartments === true;

    function selectionLabel(id) {
        const group = groups.get(id);
        if (isFull(id)) return "전체";
        const values = selectedValues(id);
        return values.length === 1 ? group.options.get(values[0]) : values.length + "개";
    }

    function availableLiberal() {
        return groups.get("category").checked.has("교양");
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
                item.input.disabled = item.id === "liberal" && !availableLiberal();
            }
        }

        const chips = [];
        if (search.value.trim()) chips.push("검색 " + search.value.trim());
        for (const [id, group] of groups) {
            if (!isFull(id) && (id !== "liberal" || availableLiberal())) chips.push(group.label + " " + selectionLabel(id));
        }
        if (hideCompleted.checked) chips.push("이수 과목 제외");
        if (hideOverlap.checked) chips.push("겹치지 않는 강좌만");
        if (hideOtherDepartments.checked) chips.push("타 학과 과목 숨기기");
        if (showCanceled.checked) chips.push("폐강 강좌 표시");
        byId("filter-chips").replaceChildren(...chips.map(text => element("span", text, "filter-chip")));
        byId("filter-chips").hidden = chips.length === 0;
    }

    function changed() {
        sync();
        onChange();
    }

    function option(dropdown, id, label, values) {
        const row = element("label", "", "filter-option");
        const input = element("input");
        input.type = "checkbox";
        if (values.length === 1) input.value = values[0];
        const group = groups.get(id);
        const count = values.reduce((sum, value) => sum + (group.counts.get(value) || 0), 0);
        row.append(input, element("span", label), element("span", String(count), "filter-option-count"));
        dropdown.inputs.push({ id, values, input });
        input.addEventListener("change", () => {
            for (const value of values) {
                if (input.checked) group.checked.add(value);
                else group.checked.delete(value);
            }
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
                if (id === "category") setGroup("liberal", null);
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
        caption.addEventListener("click", () => {
            for (const other of dropdowns) if (other.details !== details) other.details.open = false;
        });
    }

    for (const id of groups.keys()) if (id !== "liberal") mount(id);
    document.addEventListener("click", event => {
        if (event.target.closest(".filter-popup")) return;
        dropdowns.forEach(dropdown => { dropdown.details.open = false; });
    });
    document.addEventListener("keydown", event => {
        if (event.key !== "Escape") return;
        for (const { details } of dropdowns) if (details.open) {
            details.open = false;
            details.querySelector("summary").focus();
        }
    });
    search.addEventListener("input", changed);
    hideOverlap.addEventListener("change", changed);
    showCanceled.addEventListener("change", changed);
    hideOtherDepartments.addEventListener("change", changed);
    byId("reset-filters").addEventListener("click", () => {
        search.value = "";
        hideCompleted.checked = hideOverlap.checked = showCanceled.checked = hideOtherDepartments.checked = false;
        for (const id of groups.keys()) setGroup(id, null);
        changed();
    });
    sync();

    function affiliationMatcher() {
        const selectedOfferings = isFull("department") ? [] : selectedValues("department")
            .map(value => offeringsByPath.get(value)).filter(Boolean);
        return makeAffiliationMatcher(getStudent(), selectedOfferings);
    }

    return {
        sync,
        affiliationDecision(course) {
            return affiliationMatcher()(course);
        },
        preferences() {
            return {
                search: search.value,
                hideOverlap: hideOverlap.checked,
                showCanceled: showCanceled.checked,
                hideOtherDepartments: hideOtherDepartments.checked,
                groups: Object.fromEntries([...groups.keys()].filter(id => !isFull(id)).map(id => [id, selectedValues(id)]))
            };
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
                    const relevant = values[id];
                    const matches = id === "day" || id === "building"
                        ? relevant.every(value => group.checked.has(value))
                        : relevant.some(value => group.checked.has(value));
                    if (!matches) return false;
                }
                return !matchAffiliation || matchAffiliation(course).visible;
            };
        }
    };
}
