import { api } from "../api.js";
import { navigate } from "../app.js";
import { preselect } from "./reconciliation.js";
import * as fmt from "../format.js";
import {
    h, icon, badge, toast, section, pageHead, kpi, segmented, emptyState,
    openForm, field, confirmDialog
} from "../ui.js";

const CURRENCIES = ["EUR", "USD", "GBP", "CHF"];

// ---------- Shared forms (also used from the overview) ----------

export function newAccountForm(onDone) {
    openForm({
        title: "New account",
        description: "Accounts start with a zero balance.",
        submitLabel: "Create account",
        fields: [
            field({ name: "owner", label: "Account name", hint: "For example Operating, Savings or Client money.", attrs: { maxlength: 100 } }),
            field({ name: "currency", label: "Currency", options: CURRENCIES.map((c) => ({ value: c, label: c })), value: "EUR" })
        ],
        validate: (v) => (v.owner.trim() ? {} : { owner: "Give the account a name." }),
        onSubmit: async (v) => {
            const account = await api.createAccount(v.owner.trim(), v.currency);
            toast(`Account "${account.owner}" created.`);
            onDone?.(account);
        }
    });
}

function amountValidator(v) {
    return fmt.parseAmount(v.amount) === null ? { amount: "Enter a positive amount with up to 2 decimals." } : {};
}

function entryForm(account, type, onDone) {
    const credit = type === "CREDIT";
    openForm({
        title: credit ? "Record a credit" : "Record a debit",
        description: `${credit ? "Money into" : "Money out of"} ${account.owner} · balance ${fmt.money(account.balance, account.currency)}`,
        submitLabel: credit ? "Credit account" : "Debit account",
        fields: [field({ name: "amount", label: "Amount", affix: { left: account.currency }, attrs: { inputmode: "decimal", placeholder: "0.00" } })],
        validate: amountValidator,
        onSubmit: async (v) => {
            const amount = fmt.parseAmount(v.amount);
            await api.createTransaction(account.id, type, amount);
            toast(`${credit ? "Credited" : "Debited"} ${fmt.money(amount, account.currency)}.`);
            onDone?.();
        }
    });
}

export async function transferForm(accounts, { fromId, onDone } = {}) {
    if (accounts.length < 2) {
        toast("You need at least two accounts to make a transfer.");
        return;
    }
    const options = accounts.map((a) => ({ value: a.id, label: `${a.owner} · ${fmt.money(a.balance, a.currency)}` }));
    // One key per attempt: a double click or a retry after a timeout can never move the money twice
    const idempotencyKey = crypto.randomUUID();
    const from = fromId ?? accounts[0].id;
    const to = accounts.find((a) => a.id !== from).id;

    openForm({
        title: "Transfer between accounts",
        description: "Both sides are booked together, or not at all.",
        submitLabel: "Transfer",
        fields: [
            h("div", { class: "form-row" },
                field({ name: "from", label: "From", options, value: from }),
                field({ name: "to", label: "To", options, value: to })),
            field({ name: "amount", label: "Amount", attrs: { inputmode: "decimal", placeholder: "0.00" } }),
            h("p", { class: "subtle" }, "Sent with an idempotency key, so retrying can never move the money twice.")
        ],
        validate: (v) => {
            const problems = amountValidator(v);
            if (v.from === v.to) problems.to = "Choose a different account.";
            const source = accounts.find((a) => String(a.id) === v.from);
            const target = accounts.find((a) => String(a.id) === v.to);
            if (source && target && source.currency !== target.currency) problems.to = "Transfers must be in one currency.";
            const amount = fmt.parseAmount(v.amount);
            if (source && amount !== null && amount > Number(source.balance)) problems.amount = `Only ${fmt.money(source.balance, source.currency)} available.`;
            return problems;
        },
        onSubmit: async (v) => {
            const amount = fmt.parseAmount(v.amount);
            await api.transfer(Number(v.from), Number(v.to), amount, idempotencyKey);
            toast(`Transferred ${fmt.money(amount, accounts.find((a) => String(a.id) === v.from).currency)}.`);
            onDone?.();
        }
    });
}

// ---------- Accounts list ----------

export function accountsView() {
    const body = section(api.accounts, (accounts) => {
        if (!accounts.length) {
            return h("div", { class: "card" }, emptyState({
                iconName: "wallet",
                title: "No accounts yet",
                text: "Create an account to start recording transactions.",
                action: h("button", { class: "btn btn-primary", onclick: () => newAccountForm(() => navigate("/accounts")) }, icon("plus"), "New account")
            }));
        }

        const totals = totalsByCurrency(accounts);
        return h("div", { class: "stack" },
            h("div", { class: "kpis" },
                Object.entries(totals).map(([currency, total]) => kpi(`Total ${currency}`, fmt.money(total, currency), `${accounts.filter((a) => a.currency === currency).length} account(s)`)),
                kpi("Accounts", String(accounts.length))),
            h("div", { class: "card" },
                h("div", { class: "table-wrap" },
                    h("table", {},
                        h("thead", {}, h("tr", {}, h("th", {}, "Account"), h("th", {}, "Currency"), h("th", { class: "num" }, "Balance"))),
                        h("tbody", {}, accounts.map((a) => clickableRow(`/accounts/${a.id}`,
                            h("td", {}, h("strong", {}, a.owner), h("div", { class: "subtle" }, `#${a.id}`)),
                            h("td", {}, a.currency),
                            h("td", { class: "num" }, fmt.money(a.balance, a.currency)))))))));
    });

    return h("div", {},
        pageHead({
            title: "Accounts",
            subtitle: "Balances are updated with optimistic locking, so concurrent payments can never overdraw an account.",
            actions: [
                h("button", { class: "btn", onclick: async () => transferForm(await api.accounts(), { onDone: () => navigate("/accounts") }) }, icon("arrows"), "Transfer"),
                h("button", { class: "btn btn-primary", onclick: () => newAccountForm((a) => navigate(`/accounts/${a.id}`)) }, icon("plus"), "New account")
            ]
        }),
        body);
}

export function totalsByCurrency(accounts) {
    const totals = {};
    for (const a of accounts) totals[a.currency] = (totals[a.currency] || 0) + Number(a.balance);
    return totals;
}

export function clickableRow(path, ...cells) {
    return h("tr", {
        class: "clickable", tabindex: "0",
        onclick: () => navigate(path),
        onkeydown: (e) => { if (e.key === "Enter") navigate(path); }
    }, cells);
}

// ---------- Account detail ----------

const PAGE_SIZE = 15;

export function accountDetailView(accountId) {
    const state = { type: "", page: 0 };
    const head = h("div");
    const table = h("div");
    let account = null;

    const refresh = () => { loadHeader(); loadTable(); };

    function loadHeader() {
        head.replaceChildren(section(() => Promise.all([api.account(accountId), api.accounts()]), ([acc, all]) => {
            account = acc;
            return h("div", {},
                pageHead({
                    crumbs: [{ label: "Accounts", href: "#/accounts" }, { label: acc.owner }],
                    title: acc.owner,
                    subtitle: `Account #${acc.id} · ${acc.currency}`,
                    actions: [
                        h("button", { class: "btn", onclick: () => entryForm(acc, "CREDIT", refresh) }, icon("plus"), "Credit"),
                        h("button", { class: "btn", onclick: () => entryForm(acc, "DEBIT", refresh) }, "Debit"),
                        h("button", { class: "btn", onclick: () => transferForm(all, { fromId: acc.id, onDone: refresh }) }, icon("arrows"), "Transfer"),
                        h("button", { class: "btn btn-primary", onclick: () => { preselect.accountId = acc.id; navigate("/reconciliation"); } }, icon("scale"), "Reconcile")
                    ]
                }),
                h("div", { class: "kpis", style: "margin-bottom:var(--s6)" },
                    kpi("Balance", fmt.money(acc.balance, acc.currency)),
                    kpi("Currency", acc.currency)));
        }, { skeleton: h("div", { class: "skeleton block", style: "height:150px;margin-bottom:24px" }) }));
    }

    function loadTable() {
        table.replaceChildren(section(
            () => api.transactions(accountId, { type: state.type || undefined, page: state.page, size: PAGE_SIZE }),
            (page) => transactionsCard(page)));
    }

    function transactionsCard(page) {
        const reversed = new Set(page.content.map((t) => t.reversesTransferReferenceId).filter(Boolean));
        const currency = account?.currency || "EUR";

        const filter = segmented("type", [
            { value: "", label: "All" }, { value: "CREDIT", label: "Credits" }, { value: "DEBIT", label: "Debits" }
        ], state.type, (value) => { state.type = value; state.page = 0; loadTable(); });

        const rows = page.content.map((t) => {
            const credit = t.type === "CREDIT";
            let kind = credit ? "Credit" : "Debit";
            let tone = "";
            if (t.reversesTransferReferenceId) { kind = "Reversal"; tone = "warn"; }
            else if (t.transferReferenceId) { kind = credit ? "Transfer in" : "Transfer out"; tone = "info"; }

            const canReverse = t.transferReferenceId && !t.reversesTransferReferenceId;
            const action = canReverse && (reversed.has(t.transferReferenceId)
                ? h("span", { class: "subtle" }, "Reversed")
                : h("button", { class: "btn btn-ghost btn-sm", title: "Reverse this transfer", onclick: () => reverse(t) }, icon("undo"), "Reverse"));

            return h("tr", {},
                h("td", {}, fmt.dateTime(t.createdAt)),
                h("td", {}, badge(kind, tone)),
                h("td", {}, t.transferReferenceId ? h("span", { class: "mono", title: t.transferReferenceId }, fmt.shortId(t.transferReferenceId)) : h("span", { class: "subtle" }, "—")),
                h("td", { class: `num ${credit ? "pos" : ""}` }, fmt.money(credit ? t.amount : -t.amount, currency, { sign: true })),
                h("td", { class: "num" }, action || ""));
        });

        const pager = page.totalPages > 1 && h("div", { class: "card-head", style: "border-top:1px solid var(--border);border-bottom:0" },
            h("span", { class: "subtle" }, `Page ${page.page + 1} of ${page.totalPages} · ${page.totalElements} transactions`),
            h("div", { class: "actions" },
                h("button", { class: "btn btn-sm", disabled: page.page === 0, onclick: () => { state.page--; loadTable(); } }, "Previous"),
                h("button", { class: "btn btn-sm", disabled: page.page + 1 >= page.totalPages, onclick: () => { state.page++; loadTable(); } }, "Next")));

        return h("div", { class: "card" },
            h("div", { class: "card-head" }, h("h2", {}, "Transactions"), filter),
            page.content.length
                ? h("div", { class: "table-wrap" }, h("table", {},
                    h("thead", {}, h("tr", {}, h("th", {}, "Date"), h("th", {}, "Type"), h("th", {}, "Transfer ref"), h("th", { class: "num" }, "Amount"), h("th", { class: "num" }, h("span", { class: "sr-only" }, "Actions")))),
                    h("tbody", {}, rows)))
                : emptyState({ iconName: "file", title: state.type ? "No matching transactions" : "No transactions yet", text: "Record a credit to get started." }),
            pager);
    }

    async function reverse(t) {
        const ok = await confirmDialog({
            title: "Reverse this transfer?",
            text: `A compensating transfer of ${fmt.money(t.amount, account?.currency)} is booked in the opposite direction. The original stays in the history.`,
            confirmLabel: "Reverse transfer",
            danger: true
        });
        if (!ok) return;
        try {
            await api.reverse(t.transferReferenceId);
            toast("Transfer reversed.");
            refresh();
        } catch (error) {
            toast(error.message, { tone: "neg" });
        }
    }

    refresh();
    return h("div", {}, head, table);
}