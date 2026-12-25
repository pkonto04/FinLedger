import { api } from "../api.js";
import { navigate } from "../app.js";
import * as fmt from "../format.js";
import {
    h, icon, badge, toast, section, pageHead, kpi, segmented, emptyState,
    errorCallout, withBusy, downloadText
} from "../ui.js";
import { clickableRow } from "./accounts.js";

// Set by the account page's "Reconcile" button, read once here
export const preselect = { accountId: null };

const STATUS = {
    MATCHED: { label: "Matched", tone: "pos" },
    AMOUNT_MISMATCH: { label: "Amount mismatch", tone: "warn" },
    MISSING_IN_LEDGER: { label: "Missing in ledger", tone: "neg" },
    MISSING_IN_STATEMENT: { label: "Missing in statement", tone: "neg" }
};

const METHOD = { REFERENCE: "By reference", AMOUNT_AND_DATE: "By amount and date", NONE: "—" };

function firstOfMonth() {
    return fmt.today().slice(0, 8) + "01";
}

function breaks(run) {
    return run.amountMismatches + run.missingInLedger + run.missingInStatement;
}

function resultBadge(run) {
    const n = breaks(run);
    return run.clean ? badge("Clean", "pos") : badge(`${n} break${n === 1 ? "" : "s"}`, "neg");
}

// ---------- Main page: upload + history ----------

export function reconciliationView() {
    const content = section(async () => {
        const accounts = await api.accounts();
        const runs = (await Promise.all(accounts.map((a) => api.reconciliations(a.id)))).flat()
            .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        return { accounts, runs };
    }, ({ accounts, runs }) => {
        if (!accounts.length) {
            return h("div", { class: "card" }, emptyState({
                iconName: "wallet", title: "Create an account first",
                text: "A reconciliation compares an account's ledger with a bank or custodian statement.",
                action: h("a", { class: "btn btn-primary", href: "#/accounts" }, "Go to accounts")
            }));
        }
        return h("div", { class: "stack" }, uploadCard(accounts), historyCard(accounts, runs));
    });

    return h("div", {},
        pageHead({
            title: "Reconciliation",
            subtitle: "Upload a statement and FinLedger matches every line against the ledger: by reference first, then by amount within a settlement window."
        }),
        content);
}

function uploadCard(accounts) {
    const startId = preselect.accountId ?? accounts[0].id;
    preselect.accountId = null;

    let file = null;
    const errorHost = h("div");
    const accountSelect = h("select", { class: "input", id: "rec-account" },
        accounts.map((a) => h("option", { value: a.id, selected: a.id === startId }, `${a.owner} (${a.currency})`)));
    const from = h("input", { class: "input", type: "date", id: "rec-from", value: firstOfMonth() });
    const to = h("input", { class: "input", type: "date", id: "rec-to", value: fmt.today() });

    const fileInput = h("input", { type: "file", accept: ".csv,text/csv", class: "sr-only", id: "rec-file" });
    const fileLabel = h("div", {}, h("strong", {}, "Drop a CSV statement here"), h("div", { class: "subtle" }, "or click to choose a file · up to 2 MB"));
    const drop = h("label", { class: "dropzone", for: "rec-file", tabindex: "0" }, icon("upload"), fileLabel);

    function setFile(f) {
        file = f;
        fileLabel.replaceChildren(
            h("strong", {}, f.name),
            h("div", { class: "subtle" }, `${(f.size / 1024).toFixed(1)} KB · click to choose another file`));
        drop.classList.add("has-file");
        errorHost.replaceChildren();
    }

    fileInput.addEventListener("change", () => fileInput.files[0] && setFile(fileInput.files[0]));
    drop.addEventListener("keydown", (e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); fileInput.click(); } });
    drop.addEventListener("dragover", (e) => { e.preventDefault(); drop.classList.add("dragging"); });
    drop.addEventListener("dragleave", () => drop.classList.remove("dragging"));
    drop.addEventListener("drop", (e) => {
        e.preventDefault();
        drop.classList.remove("dragging");
        const f = e.dataTransfer.files[0];
        if (f) setFile(f);
    });

    const runButton = h("button", { class: "btn btn-primary", type: "button" }, icon("scale"), "Run reconciliation");
    runButton.addEventListener("click", () => {
        errorHost.replaceChildren();
        if (!file) return errorHost.replaceChildren(errorCallout({ message: "Choose a statement file first." }));
        if (!from.value || !to.value || from.value > to.value) return errorHost.replaceChildren(errorCallout({ message: "Choose a period where the start is on or before the end." }));
        withBusy(runButton, async () => {
            try {
                const run = await api.reconcile(accountSelect.value, file, from.value, to.value);
                toast(run.clean ? "Reconciled: everything matches." : `Reconciled with ${breaks(run)} break(s) to review.`);
                navigate(`/reconciliation/${run.accountId}/${run.id}`);
            } catch (error) {
                errorHost.replaceChildren(errorCallout(error));
            }
        });
    });

    const sampleButton = h("button", { class: "btn btn-sm", type: "button" }, icon("file"), "Download a sample statement");
    sampleButton.addEventListener("click", () => withBusy(sampleButton, async () => {
        try {
            const account = accounts.find((a) => String(a.id) === accountSelect.value);
            const csv = await sampleStatement(account.id, from.value, to.value);
            downloadText(`statement-${account.owner.toLowerCase().replace(/[^a-z0-9]+/g, "-")}-${to.value}.csv`, csv);
            toast("Sample downloaded. Drop it into the box to reconcile it.");
        } catch (error) {
            toast(error.message, { tone: "neg" });
        }
    }));

    return h("div", { class: "card" },
        h("div", { class: "card-head" }, h("h2", {}, "Reconcile a statement")),
        h("div", { class: "card-body grid-3" },
            h("div", { class: "form" },
                errorHost,
                h("div", { class: "field" }, h("label", { for: "rec-account" }, "Account"), accountSelect),
                h("div", { class: "form-row" },
                    h("div", { class: "field" }, h("label", { for: "rec-from" }, "Period from"), from),
                    h("div", { class: "field" }, h("label", { for: "rec-to" }, "Period to"), to)),
                fileInput, drop,
                h("div", {}, runButton)),
            h("aside", { class: "help" },
                h("h3", {}, "Statement format"),
                h("p", { class: "subtle" }, "A CSV with a header row. Column order doesn't matter."),
                h("pre", { class: "code" }, "external_id,value_date,type,amount,reference\nBANK-0001,2026-12-01,CREDIT,25000.00,\nBANK-0002,2026-12-02,DEBIT,1250.00,"),
                h("ul", { class: "help-list" },
                    h("li", {}, h("code", {}, "type"), " is CREDIT or DEBIT, ", h("code", {}, "amount"), " is positive with a dot for decimals"),
                    h("li", {}, h("code", {}, "reference"), " is optional; a transfer reference matches exactly"),
                    h("li", {}, "Every problem is reported with its line number")),
                h("p", { class: "subtle", style: "margin:12px 0 8px" }, "No statement to hand? Generate one from this account's ledger, with a few deliberate breaks in it."),
                sampleButton)));
}

// Builds a statement from the ledger, then introduces one break of each kind,
// so a visitor can see every status without preparing a file.
async function sampleStatement(accountId, from, to) {
    const entries = [];
    for (let page = 0; page < 10; page++) {
        const result = await api.transactions(accountId, { page, size: 100 });
        entries.push(...result.content);
        if (page + 1 >= result.totalPages) break;
    }
    const inPeriod = entries
        .filter((t) => { const d = t.createdAt.slice(0, 10); return d >= from && d <= to; })
        .sort((a, b) => a.createdAt.localeCompare(b.createdAt));

    if (!inPeriod.length) throw new Error("This account has no transactions in the chosen period. Record one, or widen the period.");

    const lines = inPeriod.map((t, i) => ({
        id: `BANK-${String(i + 1).padStart(4, "0")}`,
        date: t.createdAt.slice(0, 10),
        type: t.type,
        amount: Number(t.amount),
        reference: t.transferReferenceId || ""
    }));

    // 1. The bank hasn't processed the latest ledger entry yet → missing in statement
    if (lines.length > 1) lines.pop();
    // 2. A referenced transfer settled at a different amount → amount mismatch
    const referenced = lines.find((l) => l.reference);
    if (referenced) referenced.amount = Math.round((referenced.amount - 0.5) * 100) / 100;
    // 3. A bank charge nobody booked → missing in ledger
    lines.push({ id: `BANK-${String(lines.length + 1).padStart(4, "0")}`, date: to, type: "DEBIT", amount: 15, reference: "" });

    return "external_id,value_date,type,amount,reference\n" +
        lines.map((l) => [l.id, l.date, l.type, l.amount.toFixed(2), l.reference].join(",")).join("\n") + "\n";
}

function historyCard(accounts, runs) {
    const names = Object.fromEntries(accounts.map((a) => [a.id, a]));
    return h("div", { class: "card" },
        h("div", { class: "card-head" }, h("h2", {}, "Past runs"), h("span", { class: "subtle" }, `${runs.length} saved`)),
        runs.length
            ? h("div", { class: "table-wrap" }, h("table", {},
                h("thead", {}, h("tr", {},
                    h("th", {}, "Run"), h("th", {}, "Account"), h("th", {}, "Period"), h("th", {}, "Result"),
                    h("th", { class: "num" }, "Matched"), h("th", { class: "num" }, "Net difference"))),
                h("tbody", {}, runs.map((r) => clickableRow(`/reconciliation/${r.accountId}/${r.id}`,
                    h("td", {}, h("strong", {}, r.fileName || `Run #${r.id}`), h("div", { class: "subtle" }, fmt.dateTime(r.createdAt))),
                    h("td", {}, names[r.accountId]?.owner ?? `#${r.accountId}`),
                    h("td", {}, `${fmt.date(r.periodFrom)} – ${fmt.date(r.periodTo)}`),
                    h("td", {}, resultBadge(r)),
                    h("td", { class: "num" }, r.matched),
                    h("td", { class: `num ${Number(r.netDifference) !== 0 ? "neg" : ""}` },
                        fmt.money(r.netDifference, names[r.accountId]?.currency, { sign: true })))))))
            : emptyState({ iconName: "scale", title: "No reconciliations yet", text: "Your saved runs appear here, as an audit trail." }));
}

// ---------- Run detail ----------

export function reconciliationRunView(accountId, runId) {
    let filter = "breaks";

    return section(() => Promise.all([api.reconciliation(accountId, runId), api.account(accountId)]), ([run, account]) => {
        const currency = account.currency;
        const tableHost = h("div");

        function renderTable() {
            const items = run.items.filter((i) =>
                filter === "all" ? true : filter === "matched" ? i.status === "MATCHED" : i.status !== "MATCHED");
            tableHost.replaceChildren(items.length ? itemsTable(items, currency) : emptyState({
                iconName: "check",
                title: filter === "breaks" ? "No breaks" : "Nothing to show",
                text: filter === "breaks" ? "Every statement line matched a ledger entry." : ""
            }));
        }
        if (run.clean) filter = "all";
        renderTable();

        const total = run.items.length || 1;
        const bar = h("div", { class: "meter", role: "img", "aria-label": `${run.matched} matched, ${breaks(run)} breaks` },
            [["pos", run.matched], ["warn", run.amountMismatches], ["neg", run.missingInLedger + run.missingInStatement]]
                .filter(([, n]) => n > 0)
                .map(([tone, n]) => h("span", { class: tone, style: `width:${(n / total) * 100}%` })));

        return h("div", { class: "stack" },
            pageHead({
                crumbs: [{ label: "Reconciliation", href: "#/reconciliation" }, { label: `Run #${run.id}` }],
                title: run.clean ? "Reconciled: no breaks" : `${breaks(run)} break${breaks(run) === 1 ? "" : "s"} to review`,
                subtitle: `${account.owner} · ${fmt.date(run.periodFrom)} – ${fmt.date(run.periodTo)} · ${run.fileName || "statement"} · run ${fmt.dateTime(run.createdAt)}`,
                actions: [h("a", { class: "btn", href: "#/reconciliation" }, "New reconciliation")]
            }),
            h("div", { class: "kpis" },
                kpi("Matched", String(run.matched), `of ${run.statementLineCount} statement lines`, "pos"),
                kpi("Amount mismatches", String(run.amountMismatches), "same item, different amount", run.amountMismatches ? "warn" : ""),
                kpi("Missing in ledger", String(run.missingInLedger), "on the statement only", run.missingInLedger ? "neg" : ""),
                kpi("Missing in statement", String(run.missingInStatement), "in the ledger only", run.missingInStatement ? "neg" : "")),
            h("div", { class: "card card-body recon-summary" },
                bar,
                h("dl", { class: "totals" },
                    h("div", {}, h("dt", {}, "Statement net"), h("dd", { class: "num" }, fmt.money(run.statementNet, currency, { sign: true }))),
                    h("div", {}, h("dt", {}, "Ledger net"), h("dd", { class: "num" }, fmt.money(run.ledgerNet, currency, { sign: true }))),
                    h("div", {}, h("dt", {}, "Difference"), h("dd", { class: `num ${Number(run.netDifference) ? "neg" : "pos"}` }, fmt.money(run.netDifference, currency, { sign: true }))))),
            h("div", { class: "card" },
                h("div", { class: "card-head" },
                    h("h2", {}, "Items"),
                    segmented("filter", [
                        { value: "breaks", label: `Breaks (${breaks(run)})` },
                        { value: "matched", label: `Matched (${run.matched})` },
                        { value: "all", label: `All (${run.items.length})` }
                    ], filter, (v) => { filter = v; renderTable(); })),
                tableHost));
    });
}

function itemsTable(items, currency) {
    const amount = (v) => (v === null || v === undefined ? h("span", { class: "subtle" }, "—") : fmt.money(v, currency));
    return h("div", { class: "table-wrap" }, h("table", {},
        h("thead", {}, h("tr", {},
            h("th", {}, "Status"), h("th", {}, "Statement line"), h("th", {}, "Ledger entry"),
            h("th", { class: "num" }, "Statement"), h("th", { class: "num" }, "Ledger"), h("th", { class: "num" }, "Difference"))),
        h("tbody", {}, items.map((i) => {
            const s = STATUS[i.status];
            return h("tr", { class: i.status === "MATCHED" ? "" : "row-break" },
                h("td", {}, badge(s.label, s.tone), i.status === "MATCHED" && h("div", { class: "subtle" }, METHOD[i.method])),
                h("td", {}, i.statementExternalId
                    ? [h("strong", { class: "mono" }, i.statementExternalId),
                        h("div", { class: "subtle" }, `Line ${i.statementLineNumber} · ${fmt.date(i.statementValueDate)} · ${i.statementType}`),
                        i.statementReference && h("div", { class: "subtle mono", title: i.statementReference }, `Ref ${fmt.shortId(i.statementReference)}`)]
                    : h("span", { class: "subtle" }, "Not on the statement")),
                h("td", {}, i.ledgerTransactionId
                    ? [h("strong", {}, `#${i.ledgerTransactionId}`), h("div", { class: "subtle" }, `${fmt.date(i.ledgerDate)} · ${i.ledgerType}`)]
                    : h("span", { class: "subtle" }, "Not in the ledger")),
                h("td", { class: "num" }, amount(i.statementAmount)),
                h("td", { class: "num" }, amount(i.ledgerAmount)),
                h("td", { class: `num ${i.difference && Number(i.difference) !== 0 ? "neg" : ""}` },
                    i.difference === null || i.difference === undefined ? h("span", { class: "subtle" }, "—") : fmt.money(i.difference, currency, { sign: true })));
        }))));
}