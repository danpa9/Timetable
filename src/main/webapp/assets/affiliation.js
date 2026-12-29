const collator = new Intl.Collator("ko");

export function createAffiliationSelector(fields, departments) {
    const college = fields.querySelector('[name="college"]');
    const department = fields.querySelector('[name="departmentName"]');
    const major = fields.querySelector('[name="major"]');
    const majorField = major.closest("label");
    const catalog = new Map();
    for (const row of departments) {
        if (!catalog.has(row.college)) catalog.set(row.college, new Map());
        const units = catalog.get(row.college);
        if (!units.has(row.departmentName)) units.set(row.departmentName, new Set());
        if (row.major) units.get(row.departmentName).add(row.major);
    }
    if (!catalog.size) throw new Error("등록할 수 있는 소속이 없습니다.");

    function options(select, values) {
        select.replaceChildren(new Option("선택", ""),
                ...[...values].sort(collator.compare).map(value => new Option(value, value)));
    }

    function selectMajors() {
        const majors = catalog.get(college.value)?.get(department.value) ?? [];
        options(major, majors);
        major.disabled = major.options.length < 2;
        major.required = !major.disabled;
        majorField.hidden = major.disabled;
    }

    function selectDepartments() {
        options(department, catalog.get(college.value)?.keys() ?? []);
        department.disabled = !college.value;
        selectMajors();
    }

    options(college, catalog.keys());
    college.disabled = false;
    college.addEventListener("change", selectDepartments);
    department.addEventListener("change", selectMajors);
    selectDepartments();

    return {
        select(affiliation) {
            college.value = affiliation.college ?? "";
            selectDepartments();
            department.value = affiliation.departmentName ?? "";
            selectMajors();
            major.value = affiliation.major ?? "";
        },
        value() {
            if (!college.value || !department.value || (major.required && !major.value)) {
                throw new Error("단과대학, 학과·학부와 해당 전공을 선택하세요.");
            }
            return { college: college.value, departmentName: department.value, major: major.value || null };
        }
    };
}
