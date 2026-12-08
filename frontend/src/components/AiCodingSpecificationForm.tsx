import { useEffect, useState, type FormEvent } from "react";
import { useTranslation } from "react-i18next";
import { api, apiErrorMessage, isNotFound } from "../lib/api.ts";

/** Mirrors CodingActivityService.MAX_TEXT_LENGTH / MAX_EXAMPLE_LENGTH. */
const MAX_TEXT_LENGTH = 5000;
const MAX_EXAMPLE_LENGTH = 2000;
const MAX_EXAMPLES = 20;

type ExampleDraft = { input: string; expectedOutput: string };

type StoredSpecification = {
    version: number;
    problemDescription: string;
    inputDescription: string;
    expectedOutput: string;
    constraints: string | null;
    examples: ExampleDraft[];
};

type FieldErrors = {
    problemDescription?: string;
    inputDescription?: string;
    expectedOutput?: string;
    examples?: string;
};

function emptyExample(): ExampleDraft {
    return { input: "", expectedOutput: "" };
}

export default function AiCodingSpecificationForm() {
    const { t } = useTranslation();
    const [loading, setLoading] = useState(true);
    const [saving, setSaving] = useState(false);
    const [attemptId, setAttemptId] = useState<string | null>(null);
    const [version, setVersion] = useState<number | null>(null);
    const [notice, setNotice] = useState<"saved" | "restored" | null>(null);
    const [continued, setContinued] = useState(false);
    const [error, setError] = useState("");
    const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});

    const [problemDescription, setProblemDescription] = useState("");
    const [inputDescription, setInputDescription] = useState("");
    const [expectedOutput, setExpectedOutput] = useState("");
    const [constraints, setConstraints] = useState("");
    const [examples, setExamples] = useState<ExampleDraft[]>([emptyExample()]);

    useEffect(() => {
        let cancelled = false;
        (async () => {
            try {
                const { data } = await api.get("/ai-coding/attempts/current");
                if (cancelled) return;
                setAttemptId(data.attemptId ?? null);
                if (data.specification) {
                    applySpecification(data.specification);
                    setNotice("restored");
                }
            } catch (err) {
                if (!cancelled && !isNotFound(err)) {
                    setError(apiErrorMessage(err, t("aiCoding.specification.loadError")));
                }
            } finally {
                if (!cancelled) setLoading(false);
            }
        })();
        return () => {
            cancelled = true;
        };
    }, [t]);

    function applySpecification(specification: StoredSpecification) {
        setProblemDescription(specification.problemDescription ?? "");
        setInputDescription(specification.inputDescription ?? "");
        setExpectedOutput(specification.expectedOutput ?? "");
        setConstraints(specification.constraints ?? "");
        const rows = specification.examples?.length ? specification.examples : [emptyExample()];
        setExamples(rows.map((row) => ({ input: row.input ?? "", expectedOutput: row.expectedOutput ?? "" })));
        setVersion(specification.version);
    }

    function collectErrors(): FieldErrors {
        const next: FieldErrors = {};
        if (!problemDescription.trim()) next.problemDescription = t("aiCoding.specification.errors.problemDescription");
        if (!inputDescription.trim()) next.inputDescription = t("aiCoding.specification.errors.inputDescription");
        if (!expectedOutput.trim()) next.expectedOutput = t("aiCoding.specification.errors.expectedOutput");
        if (examples.length < 1 || examples.some((row) => !row.input.trim() || !row.expectedOutput.trim())) {
            next.examples = t("aiCoding.specification.errors.examples");
        }
        return next;
    }

    async function save(event: FormEvent) {
        event.preventDefault();
        const nextErrors = collectErrors();
        setFieldErrors(nextErrors);
        setError("");
        if (Object.keys(nextErrors).length > 0) return;

        setSaving(true);
        try {
            let id = attemptId;
            if (!id) {
                const created = await api.post("/ai-coding/attempts");
                id = created.data.attemptId;
                setAttemptId(id);
            }
            const { data } = await api.post(`/ai-coding/attempts/${id}/specifications`, {
                problemDescription: problemDescription.trim(),
                inputDescription: inputDescription.trim(),
                expectedOutput: expectedOutput.trim(),
                constraints: constraints.trim(),
                examples: examples.map((row) => ({
                    input: row.input.trim(),
                    expectedOutput: row.expectedOutput.trim(),
                })),
            });
            applySpecification(data);
            setNotice("saved");
            setContinued(false);
        } catch (err) {
            setError(apiErrorMessage(err, t("aiCoding.specification.saveError")));
        } finally {
            setSaving(false);
        }
    }

    function updateExample(index: number, patch: Partial<ExampleDraft>) {
        setExamples((rows) => rows.map((row, i) => (i === index ? { ...row, ...patch } : row)));
    }

    if (loading) {
        return (
            <div className="border rounded p-3 bg-white" aria-busy="true">
                <div className="d-flex align-items-center gap-2 text-muted">
                    <span className="spinner-border spinner-border-sm" role="status" />
                    {t("aiCoding.specification.loading")}
                </div>
            </div>
        );
    }

    const canContinue = version != null && !saving;

    return (
        <div className="border rounded p-3 bg-white">
            <h3 className="h6 fw-semibold mb-2">{t("aiCoding.specification.heading")}</h3>
            <p className="small text-muted mb-3">{t("aiCoding.specification.intro")}</p>

            {notice && version != null && (
                <div className="alert alert-success" role="status">
                    {t(notice === "saved" ? "aiCoding.specification.saved" : "aiCoding.specification.restored", { version })}
                </div>
            )}
            {error && (
                <div className="alert alert-danger" role="alert">{error}</div>
            )}

            <form onSubmit={save} noValidate aria-busy={saving}>
                <SpecField
                    id="spec-problem"
                    label={t("aiCoding.specification.problemDescription")}
                    help={t("aiCoding.specification.problemDescriptionHelp")}
                    value={problemDescription}
                    onChange={setProblemDescription}
                    error={fieldErrors.problemDescription}
                    required
                    disabled={saving}
                    rows={4}
                    maxLength={MAX_TEXT_LENGTH}
                />
                <SpecField
                    id="spec-input"
                    label={t("aiCoding.specification.inputDescription")}
                    help={t("aiCoding.specification.inputDescriptionHelp")}
                    value={inputDescription}
                    onChange={setInputDescription}
                    error={fieldErrors.inputDescription}
                    required
                    disabled={saving}
                    rows={3}
                    maxLength={MAX_TEXT_LENGTH}
                />
                <SpecField
                    id="spec-output"
                    label={t("aiCoding.specification.expectedOutput")}
                    help={t("aiCoding.specification.expectedOutputHelp")}
                    value={expectedOutput}
                    onChange={setExpectedOutput}
                    error={fieldErrors.expectedOutput}
                    required
                    disabled={saving}
                    rows={3}
                    maxLength={MAX_TEXT_LENGTH}
                />
                <SpecField
                    id="spec-constraints"
                    label={t("aiCoding.specification.constraints")}
                    help={t("aiCoding.specification.constraintsHelp")}
                    value={constraints}
                    onChange={setConstraints}
                    disabled={saving}
                    rows={2}
                    maxLength={MAX_TEXT_LENGTH}
                    optionalLabel={t("aiCoding.specification.optional")}
                />

                <fieldset className="mb-3" disabled={saving}>
                    <legend className="form-label fw-semibold mb-1">{t("aiCoding.specification.examples")}</legend>
                    <p className="form-text mt-0">{t("aiCoding.specification.examplesHelp")}</p>
                    {examples.map((row, index) => (
                        <div key={index} className="row g-2 mb-2">
                            <div className="col-md-6">
                                <label className="form-label small" htmlFor={`spec-example-input-${index}`}>
                                    {t("aiCoding.specification.exampleInput")} {index + 1}
                                </label>
                                <textarea
                                    id={`spec-example-input-${index}`}
                                    className={`form-control ${fieldErrors.examples ? "is-invalid" : ""}`}
                                    rows={2}
                                    maxLength={MAX_EXAMPLE_LENGTH}
                                    value={row.input}
                                    onChange={(event) => updateExample(index, { input: event.target.value })}
                                />
                            </div>
                            <div className="col-md-6">
                                <label className="form-label small" htmlFor={`spec-example-output-${index}`}>
                                    {t("aiCoding.specification.exampleExpectedOutput")} {index + 1}
                                </label>
                                <textarea
                                    id={`spec-example-output-${index}`}
                                    className={`form-control ${fieldErrors.examples ? "is-invalid" : ""}`}
                                    rows={2}
                                    maxLength={MAX_EXAMPLE_LENGTH}
                                    value={row.expectedOutput}
                                    onChange={(event) => updateExample(index, { expectedOutput: event.target.value })}
                                />
                            </div>
                            {examples.length > 1 && (
                                <div className="col-12">
                                    <button
                                        type="button"
                                        className="btn btn-sm btn-outline-secondary"
                                        onClick={() => setExamples((rows) => rows.filter((_, i) => i !== index))}
                                    >
                                        {t("aiCoding.specification.removeExample")} {index + 1}
                                    </button>
                                </div>
                            )}
                        </div>
                    ))}
                    {fieldErrors.examples && <div className="invalid-feedback d-block">{fieldErrors.examples}</div>}
                    <button
                        type="button"
                        className="btn btn-sm btn-outline-primary"
                        disabled={examples.length >= MAX_EXAMPLES}
                        onClick={() => setExamples((rows) => [...rows, emptyExample()])}
                    >
                        {t("aiCoding.specification.addExample")}
                    </button>
                </fieldset>

                <div className="d-flex flex-wrap align-items-center gap-2">
                    <button type="submit" className="btn btn-primary" disabled={saving}>
                        {saving && <span className="spinner-border spinner-border-sm me-2" role="status" aria-hidden="true" />}
                        {saving ? t("aiCoding.specification.saving") : t("aiCoding.specification.save")}
                    </button>
                    <button
                        type="button"
                        className="btn btn-outline-primary"
                        disabled={!canContinue}
                        onClick={() => setContinued(true)}
                    >
                        {t("aiCoding.specification.continue")}
                    </button>
                    {!canContinue && (
                        <span className="small text-muted">{t("aiCoding.specification.continueHint")}</span>
                    )}
                </div>
                {continued && (
                    <p className="small text-muted mt-3 mb-0">{t("aiCoding.specification.continuePending")}</p>
                )}
            </form>
        </div>
    );
}

function SpecField({
    id,
    label,
    help,
    value,
    onChange,
    error,
    required,
    disabled,
    rows,
    maxLength,
    optionalLabel,
}: {
    id: string;
    label: string;
    help: string;
    value: string;
    onChange: (value: string) => void;
    error?: string;
    required?: boolean;
    disabled: boolean;
    rows: number;
    maxLength: number;
    optionalLabel?: string;
}) {
    const helpId = `${id}-help`;
    return (
        <div className="mb-3">
            <label className="form-label fw-semibold mb-1" htmlFor={id}>
                {label}
                {required && <span className="text-danger ms-1" aria-hidden="true">*</span>}
                {optionalLabel && <span className="text-muted fw-normal small ms-2">({optionalLabel})</span>}
            </label>
            <p id={helpId} className="form-text mt-0">{help}</p>
            <textarea
                id={id}
                className={`form-control ${error ? "is-invalid" : ""}`}
                rows={rows}
                maxLength={maxLength}
                value={value}
                disabled={disabled}
                required={required}
                aria-required={required || undefined}
                aria-invalid={error ? true : undefined}
                aria-describedby={helpId}
                onChange={(event) => onChange(event.target.value)}
            />
            {error && <div className="invalid-feedback">{error}</div>}
        </div>
    );
}
