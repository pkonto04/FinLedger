// A small, dependency-free SVG chart for the fund J-curve.
// Series: cumulative net cash flow (distributions minus contributions) as a step line,
// and total value (net cash flow plus NAV) at each valuation date.

import { h } from "./ui.js";
import * as fmt from "./format.js";

const NS = "http://www.w3.org/2000/svg";

function svg(tag, attrs = {}, ...children) {
    const el = document.createElementNS(NS, tag);
    for (const [k, v] of Object.entries(attrs)) if (v !== undefined && v !== null) el.setAttribute(k, v);
    for (const c of children.flat()) if (c) el.append(c);
    return el;
}

function niceStep(range, targetTicks = 5) {
    const raw = range / targetTicks;
    const magnitude = 10 ** Math.floor(Math.log10(raw));
    const residual = raw / magnitude;
    const nice = residual > 5 ? 10 : residual > 2 ? 5 : residual > 1 ? 2 : 1;
    return nice * magnitude;
}

export function jCurve({ cashFlows, valuations, asOf, currency }) {
    const flows = [...cashFlows].sort((a, b) => a.date.localeCompare(b.date));
    if (!flows.length) return null;

    // Cumulative net cash flow after each flow date
    const net = [];
    let running = 0;
    for (const f of flows) {
        running += f.type === "DISTRIBUTION" ? Number(f.amount) : -Number(f.amount);
        const last = net[net.length - 1];
        if (last && last.date === f.date) last.value = running;
        else net.push({ date: f.date, value: running });
    }
    const netAt = (date) => {
        let v = 0;
        for (const p of net) if (p.date <= date) v = p.value;
        return v;
    };
    const value = valuations
        .filter((v) => v.date <= asOf)
        .sort((a, b) => a.date.localeCompare(b.date))
        .map((v) => ({ date: v.date, value: netAt(v.date) + Number(v.nav), nav: Number(v.nav) }));

    const endDate = asOf > net[net.length - 1].date ? asOf : net[net.length - 1].date;
    const t = (d) => new Date(d + "T00:00:00").getTime();
    const t0 = t(net[0].date), t1 = Math.max(t(endDate), t0 + 86400000);

    const all = [0, ...net.map((p) => p.value), ...value.map((p) => p.value)];
    let lo = Math.min(...all), hi = Math.max(...all);
    const step = niceStep(hi - lo || 1);
    lo = Math.floor(lo / step) * step;
    hi = Math.ceil(hi / step) * step;

    const W = 720, H = 280, pad = { l: 64, r: 16, t: 16, b: 32 };
    const x = (d) => pad.l + ((t(d) - t0) / (t1 - t0)) * (W - pad.l - pad.r);
    const y = (v) => pad.t + ((hi - v) / (hi - lo)) * (H - pad.t - pad.b);

    // Step path: the balance holds until the next flow
    let d = `M ${x(net[0].date)} ${y(0)} L ${x(net[0].date)} ${y(net[0].value)}`;
    for (let i = 1; i < net.length; i++) d += ` L ${x(net[i].date)} ${y(net[i - 1].value)} L ${x(net[i].date)} ${y(net[i].value)}`;
    d += ` L ${x(endDate)} ${y(net[net.length - 1].value)}`;
    const area = d + ` L ${x(endDate)} ${y(0)} Z`;

    const grid = [];
    for (let v = lo; v <= hi + step / 2; v += step) {
        grid.push(svg("line", { x1: pad.l, x2: W - pad.r, y1: y(v), y2: y(v), class: v === 0 ? "axis-zero" : "grid" }));
        grid.push(svg("text", { x: pad.l - 8, y: y(v) + 4, "text-anchor": "end", class: "tick" }, fmt.moneyShort(v, currency)));
    }
    const years = [];
    for (let year = new Date(t0).getFullYear() + 1; year <= new Date(t1).getFullYear(); year++) {
        const xx = x(`${year}-01-01`);
        years.push(svg("text", { x: xx, y: H - 10, "text-anchor": "middle", class: "tick" }, String(year)));
        years.push(svg("line", { x1: xx, x2: xx, y1: H - pad.b, y2: H - pad.b + 4, class: "grid" }));
    }

    const valuePath = value.length > 1
        ? svg("path", { d: value.map((p, i) => `${i ? "L" : "M"} ${x(p.date)} ${y(p.value)}`).join(" "), class: "line-value" })
        : null;
    const valueDots = value.map((p) => svg("circle", { cx: x(p.date), cy: y(p.value), r: 3.5, class: "dot-value" }));
    const netDots = net.map((p) => svg("circle", { cx: x(p.date), cy: y(p.value), r: 3, class: "dot-net" }));

    // Hover: snap to the nearest event and show both series
    const events = [...new Set([...net.map((p) => p.date), ...value.map((p) => p.date)])].sort();
    const guide = svg("line", { y1: pad.t, y2: H - pad.b, class: "guide", visibility: "hidden" });
    const tooltip = h("div", { class: "chart-tip", hidden: true });

    const chart = svg("svg", {
            viewBox: `0 0 ${W} ${H}`, class: "chart", role: "img",
            "aria-label": `J-curve: cumulative net cash flow reached ${fmt.money(Math.min(...net.map((p) => p.value)), currency)} at its lowest and ${fmt.money(net[net.length - 1].value, currency)} by ${fmt.date(endDate)}.`
        },
        grid, years,
        svg("path", { d: area, class: "area-net" }),
        svg("path", { d, class: "line-net" }),
        valuePath, netDots, valueDots, guide);

    const wrap = h("div", { class: "chart-wrap" }, chart, tooltip);
    chart.addEventListener("pointermove", (e) => {
        const box = chart.getBoundingClientRect();
        const px = ((e.clientX - box.left) / box.width) * W;
        let best = events[0];
        for (const ev of events) if (Math.abs(x(ev) - px) < Math.abs(x(best) - px)) best = ev;
        const total = value.find((p) => p.date === best);
        guide.setAttribute("x1", x(best));
        guide.setAttribute("x2", x(best));
        guide.setAttribute("visibility", "visible");
        tooltip.hidden = false;
        tooltip.replaceChildren(...[
            h("strong", {}, fmt.date(best)),
            h("div", {}, h("span", { class: "key net" }), "Net cash flow ", h("b", { class: "num" }, fmt.money(netAt(best), currency))),
            total && h("div", {}, h("span", { class: "key value" }), "Total value ", h("b", { class: "num" }, fmt.money(total.value, currency)))
        ].filter(Boolean));
        const left = (x(best) / W) * box.width;
        tooltip.style.left = `${Math.min(Math.max(left, 90), box.width - 90)}px`;
    });
    chart.addEventListener("pointerleave", () => { guide.setAttribute("visibility", "hidden"); tooltip.hidden = true; });

    return h("div", {},
        wrap,
        h("div", { class: "legend" },
            h("span", {}, h("span", { class: "key net" }), "Cumulative net cash flow"),
            value.length > 0 && h("span", {}, h("span", { class: "key value" }), "Net cash flow + NAV")));
}