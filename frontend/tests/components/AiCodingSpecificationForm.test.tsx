import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import AiCodingSpecificationForm from "../../src/components/AiCodingSpecificationForm.tsx";

vi.mock("react-i18next", () => ({
    useTranslation: () => ({
        t: (key: string, options?: { version?: number }) =>
            options?.version != null ? `${key}:${options.version}` : key,
    }),
}));

const { api } = await import("../../src/lib/api.ts");

vi.mock("../../src/lib/api.ts", async () => {
    const actual = await vi.importActual<typeof import("../../src/lib/api.ts")>("../../src/lib/api.ts");
    return {
        ...actual,
        api: {
            get: vi.fn(),
            post: vi.fn(),
        },
    };
});

type Stored = {
    id: string;
    attemptId: string;
    version: number;
    problemDescription: string;
    inputDescription: string;
    expectedOutput: string;
    constraints: string | null;
    examples: { input: string; expectedOutput: string }[];
    createdAt: string;
};

function notFound(): Error & { response: { status: number } } {
    const error = new Error("missing") as Error & { response: { status: number } };
    error.response = { status: 404 };
    return error;
}

async function ready() {
    expect(await screen.findByRole("button", { name: "aiCoding.specification.save" })).toBeInTheDocument();
}

function fillRequired(problem = "Sum two numbers") {
    fireEvent.change(screen.getByLabelText(/aiCoding.specification.problemDescription/), {
        target: { value: problem },
    });
    fireEvent.change(screen.getByLabelText(/aiCoding.specification.inputDescription/), {
        target: { value: "Two integers" },
    });
    fireEvent.change(screen.getByLabelText(/aiCoding.specification.expectedOutput/), {
        target: { value: "Their sum" },
    });
    fireEvent.change(screen.getByLabelText(/aiCoding.specification.exampleInput 1/), {
        target: { value: "2 3" },
    });
    fireEvent.change(screen.getByLabelText(/aiCoding.specification.exampleExpectedOutput 1/), {
        target: { value: "5" },
    });
}

describe("AiCodingSpecificationForm", () => {
    let stored: Stored | null;

    beforeEach(() => {
        stored = null;
        vi.mocked(api.get).mockImplementation(async () => {
            if (!stored) throw notFound();
            return { data: { attemptId: stored.attemptId, specification: stored } };
        });
        vi.mocked(api.post).mockImplementation(async (url: string, body?: unknown) => {
            if (url === "/ai-coding/attempts") {
                return { data: { attemptId: "attempt-1", specification: null } };
            }
            const sent = body as Omit<Stored, "id" | "attemptId" | "version" | "createdAt">;
            stored = {
                id: "spec-1",
                attemptId: "attempt-1",
                version: 1,
                problemDescription: sent.problemDescription,
                inputDescription: sent.inputDescription,
                expectedOutput: sent.expectedOutput,
                constraints: sent.constraints ? sent.constraints : null,
                examples: sent.examples,
                createdAt: "2026-11-18T12:00:00",
            };
            return { data: stored };
        });
    });

    it("explains the fields and keeps Continue unavailable until a specification is saved", async () => {
        render(<AiCodingSpecificationForm />);
        await ready();

        expect(screen.getByText("aiCoding.specification.intro")).toBeInTheDocument();
        expect(screen.getByText("aiCoding.specification.problemDescriptionHelp")).toBeInTheDocument();
        expect(screen.getByText("aiCoding.specification.examplesHelp")).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "aiCoding.specification.continue" })).toBeDisabled();
    });

    it("shows validation messages and does not save when required fields are missing", async () => {
        render(<AiCodingSpecificationForm />);
        await ready();

        fireEvent.click(screen.getByRole("button", { name: "aiCoding.specification.save" }));

        expect(screen.getByText("aiCoding.specification.errors.problemDescription")).toBeInTheDocument();
        expect(screen.getByText("aiCoding.specification.errors.inputDescription")).toBeInTheDocument();
        expect(screen.getByText("aiCoding.specification.errors.expectedOutput")).toBeInTheDocument();
        expect(screen.getByText("aiCoding.specification.errors.examples")).toBeInTheDocument();
        expect(api.post).not.toHaveBeenCalled();
    });

    it("rejects an example that has no expected output", async () => {
        render(<AiCodingSpecificationForm />);
        await ready();
        fillRequired();
        fireEvent.change(screen.getByLabelText(/aiCoding.specification.exampleExpectedOutput 1/), {
            target: { value: "   " },
        });

        fireEvent.click(screen.getByRole("button", { name: "aiCoding.specification.save" }));

        expect(screen.getByText("aiCoding.specification.errors.examples")).toBeInTheDocument();
        expect(api.post).not.toHaveBeenCalled();
    });

    it("saves, enables Continue, and shows the same specification after a remount", async () => {
        const { unmount } = render(<AiCodingSpecificationForm />);
        await ready();
        fillRequired("  Sum two numbers  ");
        fireEvent.change(screen.getByLabelText(/aiCoding.specification.constraints/), {
            target: { value: "Non-negative" },
        });

        fireEvent.click(screen.getByRole("button", { name: "aiCoding.specification.save" }));

        expect(await screen.findByRole("status")).toHaveTextContent("aiCoding.specification.saved:1");
        const continueButton = screen.getByRole("button", { name: "aiCoding.specification.continue" });
        expect(continueButton).toBeEnabled();
        fireEvent.click(continueButton);
        expect(screen.getByText("aiCoding.specification.continuePending")).toBeInTheDocument();

        await waitFor(() => expect(stored?.problemDescription).toBe("Sum two numbers"));
        expect(stored?.constraints).toBe("Non-negative");
        expect(stored?.examples).toEqual([{ input: "2 3", expectedOutput: "5" }]);

        unmount();
        render(<AiCodingSpecificationForm />);

        expect(await screen.findByLabelText(/aiCoding.specification.problemDescription/)).toHaveValue("Sum two numbers");
        expect(screen.getByLabelText(/aiCoding.specification.inputDescription/)).toHaveValue("Two integers");
        expect(screen.getByLabelText(/aiCoding.specification.expectedOutput/)).toHaveValue("Their sum");
        expect(screen.getByLabelText(/aiCoding.specification.constraints/)).toHaveValue("Non-negative");
        expect(screen.getByLabelText(/aiCoding.specification.exampleInput 1/)).toHaveValue("2 3");
        expect(screen.getByLabelText(/aiCoding.specification.exampleExpectedOutput 1/)).toHaveValue("5");
        expect(screen.getByRole("status")).toHaveTextContent("aiCoding.specification.restored:1");
        expect(screen.getByRole("button", { name: "aiCoding.specification.continue" })).toBeEnabled();
    });

    it("shows the server error when saving fails", async () => {
        vi.mocked(api.post).mockImplementation(async (url: string) => {
            if (url === "/ai-coding/attempts") {
                return { data: { attemptId: "attempt-1", specification: null } };
            }
            throw {
                response: {
                    status: 400,
                    data: { error: "Ungültige Eingabe", message: "Each example needs an input and an expected output." },
                },
            };
        });

        render(<AiCodingSpecificationForm />);
        await ready();
        fillRequired();
        fireEvent.click(screen.getByRole("button", { name: "aiCoding.specification.save" }));

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "Ungültige Eingabe: Each example needs an input and an expected output.",
        );
        expect(screen.getByRole("button", { name: "aiCoding.specification.continue" })).toBeDisabled();
    });
});
