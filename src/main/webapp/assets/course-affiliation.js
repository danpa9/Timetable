const majorCategories = new Set(["전공필수", "전공선택"]);
const noteCategories = new Set(["교양", "일반선택", "교직과목"]);
const commonNames = new Set(["공통대학", "공통학과"]);

function normalizeName(value = "") {
    return (value ?? "").replace(/\s+/gu, "").replace(/[ㆍ·]/gu, ".");
}

function offeringNames(source) {
    return [source.offeringCollege, source.offeringDepartment, source.offeringMajor].map(normalizeName);
}

export function isCommonOffering(source) {
    return offeringNames(source).some(name => commonNames.has(name));
}

/** Lists the primary affiliation first, followed by double majors and minors. */
function studentAffiliations(student) {
    if (!student?.college || !student.departmentName) return [];
    return [student, ...(student.additionalMajors ?? [])];
}

export function makeOwnMajorMatcher(student) {
    const affiliations = studentAffiliations(student).map(({ college, departmentName, major }) => ({
        college: normalizeName(college), department: normalizeName(departmentName), major: normalizeName(major)
    }));
    if (!affiliations.length) return null;

    return source => {
        if (isCommonOffering(source)) return false;
        const [offeringCollege, offeringDepartment, offeringMajor] = offeringNames(source);
        return affiliations.some(({ college, department, major }) =>
            offeringCollege === college && offeringDepartment === department
                && (!offeringMajor || offeringMajor === department || offeringMajor === major));
    };
}

export function makeAffiliationMatcher(student, selectedOfferings) {
    const affiliations = studentAffiliations(student);
    if (!affiliations.length) {
        return () => ({ visible: true, reason: "학생 소속이 등록되지 않았습니다." });
    }
    const colleges = new Set(affiliations.map(({ college }) => normalizeName(college)));
    const units = new Set(affiliations.flatMap(({ departmentName, major }) => [departmentName, major])
        .map(normalizeName).filter(Boolean));
    for (const offering of selectedOfferings) {
        if (isCommonOffering(offering)) continue;
        const [college, department, major] = offeringNames(offering);
        if (college) colleges.add(college);
        if (department) units.add(department);
        if (major) units.add(major);
    }

    return course => {
        const category = course.filters.category;
        if (majorCategories.has(category)) return majorDecision(course.source, colleges, units);
        if (noteCategories.has(category)) return noteDecision(course, colleges, units);
        return { visible: true, reason: "이수구분으로 수강 대상을 확정할 수 없습니다." };
    };
}

function majorDecision(source, colleges, units) {
    if (isCommonOffering(source)) {
        return { visible: true, reason: "공통 개설 전공 강좌입니다." };
    }
    const [college, department, major] = offeringNames(source);
    const courseUnits = [department, major].filter(Boolean);
    if (!courseUnits.length) {
        return { visible: true, reason: "개설학과 정보로 수강 대상을 확정할 수 없습니다." };
    }
    const collegeWide = college && courseUnits.every(unit => unit === college || unit === college + "대학");
    const visible = collegeWide ? colleges.has(college) : courseUnits.some(unit => units.has(unit));
    return { visible, reason: visible ? "개설 소속이 선택한 소속과 일치합니다." : "개설 소속이 선택한 소속과 다릅니다." };
}

function noteDecision(course, colleges, units) {
    if (normalizeName(course.source.audienceType) === "외국인") {
        return { visible: false, reason: "수강대상구분이 외국인입니다." };
    }
    let restricted = false;
    let hasTarget = false;
    for (const target of course.filters.remarkTargets) {
        switch (target.kind) {
            case "COLLEGE":
                if (colleges.has(target.key)) return { visible: true, reason: "비고의 단과대학이 선택한 소속과 일치합니다." };
                hasTarget = true;
                break;
            case "ACADEMIC_UNIT":
            case "CROSS_RECOGNITION":
                if (units.has(target.key)) return { visible: true, reason: "비고의 학과·전공이 선택한 소속과 일치합니다." };
                hasTarget = true;
                break;
            case "RESTRICTED":
                restricted = true;
                break;
        }
    }
    if (restricted) return { visible: false, reason: "비고에 별도의 수강 대상 제한이 있습니다." };
    if (hasTarget) return { visible: false, reason: "비고의 수강 대상이 선택한 소속에 해당하지 않습니다." };
    return { visible: true, reason: "비고에 확인할 수 있는 소속 제한이 없습니다." };
}
