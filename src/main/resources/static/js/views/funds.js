import { api } from "../api.js";
import { navigate } from "../app.js";
import * as fmt from "../format.js";
import { jCurve } from "../chart.js";
import {
    h, icon, badge, toast, section, pageHead, kpi, segmented, emptyState,
    openForm, field
} from "../ui.js";
import { clickableRow } from "./accounts.js";

const NAV_BASIS = {
    VALUATION: { label: "Reported NAV", tone: "pos" },
    ROLLED_FORWARD: { label: "Rolled forward", tone: "info" },
    COST: { label: "At cost", tone: "warn" }
};

const TIERS = {
    RETURN_OF_CAPITAL: { label: "Return of capital", text: "LPs get their paid-in capital back first." },
    PREFERRED_RETURN: { label: "Preferred return", text: "Then the hurdle, compounding on capital outstanding." },
    GP_CATCH_UP: { label: "GP catch-up", text: "The GP catches up to its share of profit." },
    CARRIED_INTEREST_SPLIT: { label: "Carried interest split", text: "Everything above is split LP/GP." }
};

const rate = (v) => fmt.percent(v, 2);

// ---------- Forms ----------

function newFundForm() {
    openForm({
        title: "New fund commitment",
        description: "Track a commitment to a private fund: capital calls, distributions and NAVs.",
        submitLabel: "Create fund",
        fields: [
            field({ name: "fundName", label: "Fund name", attrs: { maxlength: 200, placeholder: "Example Growth Fund II" } }),
            h("div", { class: "form-row" },
                field({ name: "currency", label: "Currency", options: ["EUR", "USD", "GBP", "CHF"].map((c) => ({ value: c, label: c })), value: "EUR" }),
                field({ name: "commitment", label: "Commitment", attrs: { inputmode: "decimal", placeholder: "1,000,000.00" } }))
        ],
        validate: (v) => {
            const p = {};
            if (!v.fundName.trim()) p.fundName = "Give the fund a name.";
            if (fmt.parseAmount(v.commitment) === null) p.commitment = "Enter a positive amount.";
            return p;
        },
        onSubmit: async (v) => {
            const fund = await api.createInvestment(v.fundName.trim(), v.currency, fmt.parseAmount(v.commitment));
            toast(`${fund.fundName} created.`);
            navigate(`/funds/${fund.id}`);
        }
    });
}

function cashFlowForm(fund, onDone) {
    openForm({
        title: "Record a cash flow",
        description: "A capital call (contribution) or a distribution.",
        submitLabel: "Record cash flow",
        fields: [
            field({ name: "type", label: "Type", options: [{ value: "CONTRIBUTION", label: "Contribution (capital call)" }, { value: "DISTRIBUTION", label: "Distribution" }] }),
            h("div", { class: "form-row" },
                field({ name: "date", label: "Date", type: "date", value: fmt.today(), attrs: { max: fmt.today() } }),
                field({ name: "amount", label: "Amount", affix: { left: fund.currency }, attrs: { inputmode: "decimal", placeholder: "0.00" } })),
            field({ name: "reference", label: "Reference", required: false, hint: "Optional, e.g. the capital call notice number.", attrs: { maxlength: 100 } })
        ],
        validate: (v) => {
            const p = {};
            if (!v.date) p.date = "Choose a date.";
            if (fmt.parseAmount(v.amount) === null) p.amount = "Enter a positive amount.";
            return p;
        },
        onSubmit: async (v) => {
            await api.addCashFlow(fund.id, { date: v.date, type: v.type, amount: fmt.parseAmount(v.amount), reference: v.reference.trim() || null });
            toast("Cash flow recorded.");
            onDone();
        }
    });
}

function valuationForm(fund, onDone) {
    openForm({
        title: "Record a valuation",
        description: "The NAV reported by the fund, usually each quarter-end.",
        submitLabel: "Record valuation",
        fields: [h("div", { class: "form-row" },
            field({ name: "date", label: "Valuation date", type: "date", value: fmt.today(), attrs: { max: fmt.today() } }),
            field({ name: "nav", label: "NAV", affix: { left: fund.currency }, attrs: { inputmode: "decimal", placeholder: "0.00" } }))],
        validate: (v) => {
            const p = {};
            if (!v.date) p.date = "Choose a date.";
            if (fmt.parseAmount(v.nav, { allowZero: true }) === null) p.nav = "Enter an amount (0 or more).";
            return p;
        },
        onSubmit: async (v) => {
            await api.addValuation(fund.id, { date: v.date, nav: fmt.parseAmount(v.nav, { allowZero: true }) });
            toast("Valuation recorded.");
            onDone();
        }
    });
}

function feeTermsForm(fund, terms, onDone) {
    const pct = (v, fallback) => (v === undefined || v === null ? fallback : String(+(Number(v) * 100).toFixed(4)));
    const percentField = (name, label, value, hint) =>
        field({ name, label, value, hint, affix: { right: "%" }, attrs: { inputmode: "decimal" } });
    const toRate = (text) => {
        const n = Number(String(text).trim());
        return Number.isFinite(n) && n >= 0 && n <= 100 && String(text).trim() !== "" ? Math.round(n * 10000) / 1000000 : null;
    };

    openForm({
        title: terms ? "Edit fee terms" : "Set fee terms",
        description: "From the fund's limited partnership agreement.",
        submitLabel: "Save terms",
        fields: [
            h("div", { class: "form-row" },
                field({ name: "feeStartDate", label: "Fees start", type: "date", value: terms?.feeStartDate || "" }),
                field({ name: "investmentPeriodEnd", label: "Investment period ends", type: "date", value: terms?.investmentPeriodEnd || "" })),
            h("div", { class: "form-row" },
                percentField("investmentPeriodRate", "Fee in investment period", pct(terms?.investmentPeriodRate, "2"), "On committed capital"),
                percentField("postInvestmentPeriodRate", "Fee afterwards", pct(terms?.postInvestmentPeriodRate, "1.5"), "On net invested capital")),
            h("div", { class: "form-row" },
                percentField("hurdleRate", "Preferred return", pct(terms?.hurdleRate, "8")),
                percentField("carryRate", "Carried interest", pct(terms?.carryRate, "20"))),
            percentField("catchUpRate", "GP catch-up", pct(terms?.catchUpRate, "100"), "100% is a full catch-up")
        ],
        validate: (v) => {
            const p = {};
            if (!v.feeStartDate) p.feeStartDate = "Choose a date.";
            if (!v.investmentPeriodEnd) p.investmentPeriodEnd = "Choose a date.";
            else if (v.feeStartDate && v.investmentPeriodEnd < v.feeStartDate) p.investmentPeriodEnd = "Must be after the fee start.";
            for (const k of ["investmentPeriodRate", "postInvestmentPeriodRate", "hurdleRate", "carryRate", "catchUpRate"]) {
                if (toRate(v[k]) === null) p[k] = "Enter a percentage between 0 and 100.";
            }
            return p;
        },
        onSubmit: async (v) => {
            await api.setFeeTerms(fund.id, {
                feeStartDate: v.feeStartDate,
                investmentPeriodEnd: v.investmentPeriodEnd,
                investmentPeriodRate: toRate(v.investmentPeriodRate),
                postInvestmentPeriodRate: toRate(v.postInvestmentPeriodRate),
                hurdleRate: toRate(v.hurdleRate),
                carryRate: toRate(v.carryRate),
                catchUpRate: toRate(v.catchUpRate)
            });
            toast("Fee terms saved.");
            onDone();
        }
    });
}

// ---------- Funds list ----------

export function fundsView() {
    const body = section(async () => {
        const funds = await api.investments();
        const perf = await Promise.all(funds.map((f) => api.performance(f.id).catch(() => null)));
        return funds.map((f, i) => ({ fund: f, perf: perf[i] }));
    }, (rows) => {
        if (!rows.length) {
            return h("div", { class: "card" }, emptyState({
                iconName: "chart", title: "No funds yet",
                text: "Add a fund commitment to track its performance, fees and carry.",
                action: h("button", { class: "btn btn-primary", onclick: newFundForm }, icon("plus"), "New fund")
            }));
        }
        return h("div", { class: "card" }, h("div", { class: "table-wrap" }, h("table", {},
            h("thead", {}, h("tr", {},
                h("th", {}, "Fund"), h("th", { class: "num" }, "Commitment"), h("th", { class: "num" }, "Paid in"),
                h("th", { class: "num" }, "NAV"), h("th", { class: "num" }, "TVPI"), h("th", { class: "num" }, "Net IRR"))),
            h("tbody", {}, rows.map(({ fund, perf }) => clickableRow(`/funds/${fund.id}`,
                h("td", {}, h("strong", {}, fund.fundName), h("div", { class: "subtle" }, fund.currency)),
                h("td", { class: "num" }, fmt.money(fund.commitment, fund.currency)),
                h("td", { class: "num" }, fmt.money(perf?.paidIn, fund.currency)),
                h("td", { class: "num" }, fmt.money(perf?.nav, fund.currency)),
                h("td", { class: "num" }, fmt.multiple(perf?.tvpi)),
                h("td", { class: "num" }, fmt.percent(perf?.irr))))))));
    });

    return h("div", {},
        pageHead({
            title: "Funds",
            subtitle: "Private-markets commitments, measured as of today. Open a fund for its full report.",
            actions: [h("button", { class: "btn btn-primary", onclick: newFundForm }, icon("plus"), "New fund")]
        }),
        body);
}

// ---------- Fund detail ----------

export function fundDetailView(fundId) {
    const state = { tab: "performance", asOf: null, basis: "HYPOTHETICAL_LIQUIDATION", feeFrom: null, feeTo: null };
    const host = h("div");

    const load = () => host.replaceChildren(section(
        () => Promise.all([api.investment(fundId), api.cashFlows(fundId), api.valuations(fundId)]),
        ([fund, flows, valuations]) => {
            // Report as of the latest NAV by default, like a quarterly fund report
            if (!state.asOf) {
                const latest = valuations.map((v) => v.date).sort().pop();
                state.asOf = latest || fmt.today();
            }
            if (!state.feeFrom) {
                const year = state.asOf.slice(0, 4);
                state.feeFrom = `${year}-01-01`;
                state.feeTo = `${year}-12-31` > fmt.today() ? fmt.today() : `${year}-12-31`;
            }
            return detail(fund, flows, valuations);
        }));

    function detail(fund, flows, valuations) {
        const panel = h("div", { role: "tabpanel", id: "fund-panel" });
        const tabs = [
            { id: "performance", label: "Performance" },
            { id: "activity", label: "Cash flows & NAV" },
            { id: "fees", label: "Management fees" },
            { id: "waterfall", label: "Carry waterfall" }
        ];
        const tabButtons = tabs.map((t) => h("button", {
            class: "tab", role: "tab", id: `tab-${t.id}`, "aria-controls": "fund-panel",
            "aria-selected": String(state.tab === t.id), tabindex: state.tab === t.id ? "0" : "-1",
            onclick: () => select(t.id)
        }, t.label));
        const tabBar = h("div", { class: "tabs", role: "tablist", "aria-label": "Fund sections" }, tabButtons);
        // Arrow keys move between tabs (WAI-ARIA tabs pattern)
        tabBar.addEventListener("keydown", (e) => {
            const i = tabs.findIndex((t) => t.id === state.tab);
            const next = e.key === "ArrowRight" ? i + 1 : e.key === "ArrowLeft" ? i - 1 : null;
            if (next === null) return;
            const t = tabs[(next + tabs.length) % tabs.length];
            select(t.id);
            tabButtons[tabs.indexOf(t)].focus();
        });

        function select(id) {
            state.tab = id;
            tabButtons.forEach((b, i) => {
                const on = tabs[i].id === id;
                b.setAttribute("aria-selected", String(on));
                b.tabIndex = on ? 0 : -1;
            });
            panel.setAttribute("aria-labelledby", `tab-${id}`);
            const views = { performance: performanceTab, activity: activityTab, fees: feesTab, waterfall: waterfallTab };
            panel.replaceChildren(views[id](fund, flows, valuations));
        }

        const asOfInput = h("input", { class: "input", type: "date", value: state.asOf, max: fmt.today(), "aria-label": "As of date", style: "width:auto" });
        asOfInput.addEventListener("change", () => {
            if (!asOfInput.value) return;
            state.asOf = asOfInput.value;
            select(state.tab);
        });

        select(state.tab);
        return h("div", {},
            pageHead({
                crumbs: [{ label: "Funds", href: "#/funds" }, { label: fund.fundName }],
                title: fund.fundName,
                subtitle: `${fmt.money(fund.commitment, fund.currency)} commitment · ${fund.currency}`,
                actions: [
                    h("label", { class: "asof" }, h("span", { class: "subtle" }, "As of"), asOfInput),
                    h("button", { class: "btn", onclick: () => valuationForm(fund, load) }, "Add valuation"),
                    h("button", { class: "btn btn-primary", onclick: () => cashFlowForm(fund, load) }, icon("plus"), "Add cash flow")
                ]
            }),
            tabBar, panel);
    }

    // ----- Performance -----
    function performanceTab(fund, flows, valuations) {
        if (!flows.length) {
            return h("div", { class: "card" }, emptyState({
                iconName: "chart", title: "No cash flows yet",
                text: "Record the first capital call to start measuring performance.",
                action: h("button", { class: "btn btn-primary", onclick: () => cashFlowForm(fund, load) }, icon("plus"), "Add cash flow")
            }));
        }
        return section(() => api.performance(fund.id, state.asOf), (p) => {
            const basis = NAV_BASIS[p.navBasis];
            const called = Number(p.commitment) ? Number(p.paidIn) / Number(p.commitment) : 0;
            const chart = jCurve({ cashFlows: flows.filter((f) => f.date <= state.asOf), valuations, asOf: state.asOf, currency: fund.currency });

            return h("div", { class: "stack" },
                h("div", { class: "kpis" },
                    kpi("Net IRR", fmt.percent(p.irr), "money-weighted, XIRR convention"),
                    kpi("TVPI", fmt.multiple(p.tvpi), "total value / paid in"),
                    kpi("DPI", fmt.multiple(p.dpi), "distributed / paid in"),
                    kpi("RVPI", fmt.multiple(p.rvpi), "NAV / paid in"),
                    kpi("TWR", fmt.percent(p.twr), "time-weighted, linked Modified Dietz")),
                h("div", { class: "grid-3" },
                    h("div", { class: "card" },
                        h("div", { class: "card-head" }, h("h2", {}, "J-curve"), h("span", { class: "subtle" }, `to ${fmt.date(state.asOf)}`)),
                        h("div", { class: "card-body" }, chart)),
                    h("div", { class: "card" },
                        h("div", { class: "card-head" }, h("h2", {}, "Capital")),
                        h("div", { class: "card-body" },
                            h("dl", { class: "facts" },
                                fact("Commitment", fmt.money(p.commitment, p.currency)),
                                fact("Paid in", fmt.money(p.paidIn, p.currency)),
                                h("div", { class: "progress", role: "img", "aria-label": `${fmt.percent(called, 0)} of commitment called` },
                                    h("span", { style: `width:${Math.min(called, 1) * 100}%` })),
                                fact("Unfunded", fmt.money(p.unfunded, p.currency), `${fmt.percent(1 - Math.min(called, 1), 0)} of commitment`),
                                fact("Distributed", fmt.money(p.distributed, p.currency)),
                                fact("NAV", fmt.money(p.nav, p.currency), [badge(basis.label, basis.tone), p.lastValuationDate && ` last valuation ${fmt.date(p.lastValuationDate)}`]),
                                fact("Total value", fmt.money(p.totalValue, p.currency), null, true))))));
        });
    }

    // ----- Cash flows & valuations -----
    function activityTab(fund, flows, valuations) {
        const sortedFlows = [...flows].sort((a, b) => b.date.localeCompare(a.date));
        const sortedVals = [...valuations].sort((a, b) => b.date.localeCompare(a.date));
        const contributions = flows.filter((f) => f.type === "CONTRIBUTION").reduce((s, f) => s + Number(f.amount), 0);
        const distributions = flows.filter((f) => f.type === "DISTRIBUTION").reduce((s, f) => s + Number(f.amount), 0);

        return h("div", { class: "grid-3" },
            h("div", { class: "card" },
                h("div", { class: "card-head" }, h("h2", {}, "Cash flows"),
                    h("button", { class: "btn btn-sm", onclick: () => cashFlowForm(fund, load) }, icon("plus"), "Add")),
                sortedFlows.length
                    ? h("div", { class: "table-wrap" }, h("table", {},
                        h("thead", {}, h("tr", {}, h("th", {}, "Date"), h("th", {}, "Type"), h("th", {}, "Reference"), h("th", { class: "num" }, "Amount"))),
                        h("tbody", {}, sortedFlows.map((f) => {
                            const out = f.type === "CONTRIBUTION";
                            return h("tr", {},
                                h("td", {}, fmt.date(f.date)),
                                h("td", {}, badge(out ? "Contribution" : "Distribution", out ? "info" : "pos")),
                                h("td", {}, f.reference || h("span", { class: "subtle" }, "—")),
                                h("td", { class: `num ${out ? "" : "pos"}` }, fmt.money(out ? -f.amount : f.amount, fund.currency, { sign: true })));
                        })),
                        h("tfoot", {}, h("tr", {},
                            h("td", { colspan: "3" }, "Net cash flow"),
                            h("td", { class: "num" }, fmt.money(distributions - contributions, fund.currency, { sign: true }))))))
                    : emptyState({ iconName: "file", title: "No cash flows yet" })),
            h("div", { class: "card" },
                h("div", { class: "card-head" }, h("h2", {}, "Valuations"),
                    h("button", { class: "btn btn-sm", onclick: () => valuationForm(fund, load) }, icon("plus"), "Add")),
                sortedVals.length
                    ? h("div", { class: "table-wrap" }, h("table", {},
                        h("thead", {}, h("tr", {}, h("th", {}, "Date"), h("th", { class: "num" }, "NAV"))),
                        h("tbody", {}, sortedVals.map((v) => h("tr", {}, h("td", {}, fmt.date(v.date)), h("td", { class: "num" }, fmt.money(v.nav, fund.currency)))))))
                    : emptyState({ iconName: "file", title: "No valuations yet", text: "Until a NAV is recorded, performance uses cost." })));
    }

    // ----- Management fees -----
    function feesTab(fund) {
        return section(() => api.feeTerms(fund.id).catch((e) => (e.status === 404 ? null : Promise.reject(e))), (terms) => {
            if (!terms) {
                return h("div", { class: "card" }, emptyState({
                    iconName: "briefcase", title: "No fee terms yet",
                    text: "Add the fee and carry terms from the fund's agreement to calculate fees and the waterfall.",
                    action: h("button", { class: "btn btn-primary", onclick: () => feeTermsForm(fund, null, load) }, "Set fee terms")
                }));
            }

            const from = h("input", { class: "input", type: "date", value: state.feeFrom, "aria-label": "From" });
            const to = h("input", { class: "input", type: "date", value: state.feeTo, "aria-label": "To" });
            const scheduleHost = h("div");
            const loadSchedule = () => {
                if (!from.value || !to.value) return;
                state.feeFrom = from.value;
                state.feeTo = to.value;
                scheduleHost.replaceChildren(section(() => api.fees(fund.id, from.value, to.value), (s) => feeTable(s, fund)));
            };
            from.addEventListener("change", loadSchedule);
            to.addEventListener("change", loadSchedule);
            loadSchedule();

            return h("div", { class: "grid-3" },
                h("div", { class: "card" },
                    h("div", { class: "card-head" }, h("h2", {}, "Fee schedule"),
                        h("div", { class: "range" }, from, h("span", { class: "subtle" }, "to"), to)),
                    scheduleHost),
                termsCard(fund, terms));
        });
    }

    function termsCard(fund, terms) {
        return h("div", { class: "card" },
            h("div", { class: "card-head" }, h("h2", {}, "Terms"),
                h("button", { class: "btn btn-sm", onclick: () => feeTermsForm(fund, terms, load) }, "Edit")),
            h("div", { class: "card-body" }, h("dl", { class: "facts" },
                fact("Fees start", fmt.date(terms.feeStartDate)),
                fact("Investment period ends", fmt.date(terms.investmentPeriodEnd)),
                fact("Fee, investment period", rate(terms.investmentPeriodRate), "of committed capital"),
                fact("Fee, afterwards", rate(terms.postInvestmentPeriodRate), "of net invested capital"),
                fact("Preferred return", rate(terms.hurdleRate)),
                fact("Carried interest", rate(terms.carryRate)),
                fact("GP catch-up", rate(terms.catchUpRate)))),
            h("div", { class: "card-body subtle", style: "border-top:1px solid var(--border)" },
                "Fees accrue daily on an ACT/365 basis and are rounded to the cent per quarter, so a schedule always adds up line by line."));
    }

    function feeTable(s, fund) {
        if (!s.periods.length) return emptyState({ iconName: "briefcase", title: "No fees in this period" });
        return h("div", { class: "table-wrap" }, h("table", {},
            h("thead", {}, h("tr", {}, h("th", {}, "Period"), h("th", { class: "num" }, "Days charged"), h("th", { class: "num" }, "Fee"))),
            h("tbody", {}, s.periods.map((p) => h("tr", {},
                h("td", {}, `${fmt.date(p.start)} – ${fmt.date(p.end)}`),
                h("td", { class: "num" }, p.chargeableDays),
                h("td", { class: "num" }, fmt.money(p.amount, fund.currency))))),
            h("tfoot", {}, h("tr", {}, h("td", { colspan: "2" }, "Total"), h("td", { class: "num" }, fmt.money(s.total, fund.currency))))));
    }

    // ----- Waterfall -----
    function waterfallTab(fund) {
        const body = h("div");
        const loadWaterfall = () => body.replaceChildren(section(
            () => api.waterfall(fund.id, state.asOf, state.basis),
            (w) => waterfallBody(w, fund),
            { skeleton: h("div", { class: "skeleton block" }) }));

        const basis = segmented("basis", [
            { value: "HYPOTHETICAL_LIQUIDATION", label: "If liquidated at NAV" },
            { value: "REALISED", label: "Realised only" }
        ], state.basis, (v) => { state.basis = v; loadWaterfall(); });

        loadWaterfall();
        return h("div", { class: "stack" },
            h("div", { class: "toolbar" }, basis,
                h("span", { class: "subtle" }, state.basis === "REALISED"
                    ? "Carry earned on distributions actually paid."
                    : "Accrued carry: distributions plus NAV, as if the fund sold everything on the as-of date.")),
            body);
    }

    function waterfallBody(w, fund) {
        const c = fund.currency;
        const total = Number(w.distributable) || 1;
        const gpTotal = Number(w.gpCarry);

        return h("div", { class: "stack" },
            h("div", { class: "kpis" },
                kpi("Distributable", fmt.money(w.distributable, c), w.nav !== null && w.nav !== undefined ? `incl. NAV of ${fmt.moneyShort(w.nav, c)}` : "distributions paid"),
                kpi("Profit", fmt.money(w.profit, c), `over ${fmt.moneyShort(w.paidIn, c)} paid in`),
                kpi("To LPs", fmt.money(w.lpTotal, c)),
                kpi("GP carry", fmt.money(w.gpCarry, c), `effective rate ${fmt.percent(w.effectiveCarryRate)} of profit`)),
            h("div", { class: "card" },
                h("div", { class: "card-head" }, h("h2", {}, "Distribution waterfall"), h("span", { class: "subtle" }, `European, as of ${fmt.date(w.asOf)}`)),
                h("div", { class: "card-body" },
                    h("div", { class: "split", role: "img", "aria-label": `LPs ${fmt.percent(Number(w.lpTotal) / total)}, GP ${fmt.percent(gpTotal / total)}` },
                        h("span", { class: "lp", style: `width:${(Number(w.lpTotal) / total) * 100}%` }),
                        h("span", { class: "gp", style: `width:${(gpTotal / total) * 100}%` })),
                    h("div", { class: "legend" },
                        h("span", {}, h("span", { class: "key lp" }), `LPs ${fmt.percent(Number(w.lpTotal) / total)}`),
                        h("span", {}, h("span", { class: "key gp" }), `GP ${fmt.percent(gpTotal / total)}`))),
                h("div", { class: "table-wrap" }, h("table", {},
                    h("thead", {}, h("tr", {}, h("th", {}, "Tier"), h("th", { class: "num" }, "To LPs"), h("th", { class: "num" }, "To GP"), h("th", { class: "num" }, "Total"))),
                    h("tbody", {}, w.tiers.map((t) => {
                        const meta = TIERS[t.tier] || { label: t.tier };
                        return h("tr", {},
                            h("td", {}, h("strong", {}, meta.label), meta.text && h("div", { class: "subtle" }, meta.text)),
                            h("td", { class: "num" }, fmt.money(t.lpAmount, c)),
                            h("td", { class: "num" }, fmt.money(t.gpAmount, c)),
                            h("td", { class: "num" }, fmt.money(Number(t.lpAmount) + Number(t.gpAmount), c)));
                    })),
                    h("tfoot", {}, h("tr", {},
                        h("td", {}, "Total"),
                        h("td", { class: "num" }, fmt.money(w.lpTotal, c)),
                        h("td", { class: "num" }, fmt.money(w.gpCarry, c)),
                        h("td", { class: "num" }, fmt.money(w.distributable, c))))))),
            h("p", { class: "subtle" }, `Preferred return accrued to date: ${fmt.money(w.preferredReturn, c)}.`));
    }

    load();
    return host;
}

function fact(label, value, note, strong = false) {
    return h("div", { class: `fact ${strong ? "strong" : ""}` },
        h("dt", {}, label),
        h("dd", {}, h("span", { class: "num" }, value), note && h("div", { class: "subtle" }, note)));
}