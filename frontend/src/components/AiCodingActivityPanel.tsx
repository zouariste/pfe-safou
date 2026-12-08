import { useTranslation } from "react-i18next";
import AiCodingSpecificationForm from "./AiCodingSpecificationForm.tsx";

interface Props {
    onBackToParsons: () => void;
}

const PHASE_KEYS = ["specification", "prediction", "generation", "understanding", "verification", "improvement"] as const;

export default function AiCodingActivityPanel({ onBackToParsons }: Props) {
    const { t } = useTranslation();

    return (
        <div className="card border-primary-subtle shadow-sm mb-3">
            <div className="card-body">
                <div className="d-flex flex-wrap justify-content-between align-items-start gap-2 mb-3">
                    <h2 className="h4 mb-0">{t("aiCoding.title")}</h2>
                    <button type="button" className="btn btn-outline-secondary btn-sm" onClick={onBackToParsons}>
                        ← {t("aiCoding.backToParsons")}
                    </button>
                </div>

                <p className="text-muted">{t("aiCoding.description")}</p>

                <h3 className="h6 fw-semibold mt-4 mb-3">{t("aiCoding.phasesHeading")}</h3>
                <ol className="row g-3 list-unstyled mb-4">
                    {PHASE_KEYS.map((key, index) => (
                        <li key={key} className="col-12 col-md-6 col-lg-4">
                            <div className="border rounded p-3 h-100 bg-light">
                                <span className="badge text-bg-primary me-2">{index + 1}</span>
                                <span className="fw-medium">{t(`aiCoding.phases.${key}`)}</span>
                            </div>
                        </li>
                    ))}
                </ol>

                <AiCodingSpecificationForm />
            </div>
        </div>
    );
}