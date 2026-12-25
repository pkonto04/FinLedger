import { api, session } from "../api.js";
import { navigate } from "../app.js";
import * as fmt from "../format.js";
import { h, icon, badge, section, pageHead, kpi, emptyState } from "../ui.js";
import { totalsByCurrency, clickableRow, newAccountForm, transferForm } from "./accounts.js";

function greeting() {
    const hour = new Date().getHours();
    return hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
}

export function overviewView() {
    const name = session.claims?.sub || "";

    const body = section(async () => {
        const [accounts, funds] = await Promise.all([api.accounts(), api.investments()]);
        const runs = (await Promise.all(accounts.map((a) => api.reconciliations(a.id)))).flat()
            .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const perf = await Promise.all(funds.map((f) => api.performance(f.id).catch(() => null)));
        return { accounts, funds, runs, perf };
    }, ({ accounts, funds, runs, perf }) => {
        const totals = totalsByCurrency(accounts);
        const latest = runs[0];
        const openBreaks = latest ? latest.amountMismatches + latest.missingInLedger + latest.missingInStatement : 0;
        const committed = funds.reduce((s, f) => s + Number(f.commitment), 0);
        const fundCurrency = funds[0]?.currency || "EUR";
        const sameCurrency = funds.every((f) => f.currency === fundCurrency);

        const tiles = [
            ...Object.entries(totals).map(([c, v]) => kpi(`Cash (${c})`, fmt.money(v, c), `${accounts.filter((a) => a.currency === c).length} account(s)`)),
            latest
                ? kpi("Latest reconciliation", latest.clean ? "Clean" : `${openBreaks} break${openBreaks === 1 ? "" : "s"}`, fmt.dateTime(latest.createdAt), latest.clean ? "pos" : "neg")
                : kpi("Latest reconciliation", "None yet", "upload a statement to start"),
            funds.length && sameCurrency ? kpi("Fund commitments", fmt.moneyShort(committed, fundCurrency), `${funds.length} fund(s)`) : null
        ].filter(Boolean);

        if (!accounts.length && !funds.length) {
            return h("div", { class: "card" }, emptyState({
                iconName: "home", title: "Your ledger is empty",
                text: "Start with an account for the money, or a fund commitment for performance and fees.",
                action: h("div", { class: "actions", style: "justify-content:center" },
                    h("button", { class: "btn btn-primary", onclick: () => newAccountForm((a) => navigate(`/accounts/${a.id}`)) }, "New account"),
                    h("a", { class: "btn", href: "#/funds" }, "Add a fund"))
            }));
        }

        return h("div", { class: "stack" },
            h("div", { class: "kpis" }, tiles),
            h("div", { class: "grid-2" },
                h("div", { class: "card" },
                    h("div", { class: "card-head" }, h("h2", {}, "Accounts"), h("a", { href: "#/accounts", class: "btn btn-ghost btn-sm" }, "View all")),
                    accounts.length
                        ? h("div", { class: "table-wrap" }, h("table", {}, h("tbody", {}, accounts.slice(0, 5).map((a) =>
                            clickableRow(`/accounts/${a.id}`, h("td", {}, h("strong", {}, a.owner)), h("td", { class: "num" }, fmt.money(a.balance, a.currency)))))))
                        : emptyState({ iconName: "wallet", title: "No accounts yet" })),
                h("div", { class: "card" },
                    h("div", { class: "card-head" }, h("h2", {}, "Funds"), h("a", { href: "#/funds", class: "btn btn-ghost btn-sm" }, "View all")),
                    funds.length
                        ? h("div", { class: "table-wrap" }, h("table", {},
                            h("thead", {}, h("tr", {}, h("th", {}, "Fund"), h("th", { class: "num" }, "TVPI"), h("th", { class: "num" }, "Net IRR"))),
                            h("tbody", {}, funds.slice(0, 5).map((f, i) => clickableRow(`/funds/${f.id}`,
                                h("td", {}, h("strong", {}, f.fundName)),
                                h("td", { class: "num" }, fmt.multiple(perf[i]?.tvpi)),
                                h("td", { class: "num" }, fmt.percent(perf[i]?.irr)))))))
                        : emptyState({ iconName: "chart", title: "No funds yet" }))),
            latest && h("div", { class: "card" },
                h("div", { class: "card-head" }, h("h2", {}, "Recent reconciliations"), h("a", { href: "#/reconciliation", class: "btn btn-ghost btn-sm" }, "Open")),
                h("div", { class: "table-wrap" }, h("table", {}, h("tbody", {}, runs.slice(0, 3).map((r) => {
                    const n = r.amountMismatches + r.missingInLedger + r.missingInStatement;
                    return clickableRow(`/reconciliation/${r.accountId}/${r.id}`,
                        h("td", {}, h("strong", {}, r.fileName || `Run #${r.id}`), h("div", { class: "subtle" }, `${fmt.date(r.periodFrom)} – ${fmt.date(r.periodTo)}`)),
                        h("td", {}, r.clean ? badge("Clean", "pos") : badge(`${n} break${n === 1 ? "" : "s"}`, "neg")),
                        h("td", { class: "num subtle" }, fmt.dateTime(r.createdAt)));
                }))))));
    });

    return h("div", {},
        pageHead({
            title: `${greeting()}${name ? ", " + name : ""}`,
            subtitle: "Here's where your books stand today.",
            actions: [
                h("button", { class: "btn", onclick: async () => transferForm(await api.accounts(), { onDone: () => navigate("/") }) }, icon("arrows"), "Transfer"),
                h("a", { class: "btn btn-primary", href: "#/reconciliation" }, icon("scale"), "Reconcile a statement")
            ]
        }),
        body);
}