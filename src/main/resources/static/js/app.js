// Entry point: decides between the login screen and the app shell,
// and maps the URL hash (#/accounts/1, #/funds/2 ...) to a view.

import { session, setUnauthorizedHandler } from "./api.js";
import { h, icon, toast } from "./ui.js";
import { loginView } from "./views/login.js";
import { overviewView } from "./views/overview.js";
import { accountsView, accountDetailView } from "./views/accounts.js";
import { reconciliationView, reconciliationRunView } from "./views/reconciliation.js";
import { fundsView, fundDetailView } from "./views/funds.js";

const routes = [
    { pattern: /^\/$/, view: overviewView, nav: "overview", title: "Overview" },
    { pattern: /^\/accounts$/, view: accountsView, nav: "accounts", title: "Accounts" },
    { pattern: /^\/accounts\/(\d+)$/, view: accountDetailView, nav: "accounts", title: "Account" },
    { pattern: /^\/reconciliation$/, view: reconciliationView, nav: "reconciliation", title: "Reconciliation" },
    { pattern: /^\/reconciliation\/(\d+)\/(\d+)$/, view: reconciliationRunView, nav: "reconciliation", title: "Reconciliation run" },
    { pattern: /^\/funds$/, view: fundsView, nav: "funds", title: "Funds" },
    { pattern: /^\/funds\/(\d+)$/, view: fundDetailView, nav: "funds", title: "Fund" }
];

const navItems = [
    { id: "overview", href: "#/", label: "Overview", icon: "home" },
    { id: "accounts", href: "#/accounts", label: "Accounts", icon: "wallet" },
    { id: "reconciliation", href: "#/reconciliation", label: "Reconciliation", icon: "scale" },
    { id: "funds", href: "#/funds", label: "Funds", icon: "chart" }
];

const app = document.getElementById("app");
let shell = null;   // { main, links, sidebar } once logged in

export function navigate(path) {
    if (location.hash === "#" + path) render();
    else location.hash = path;
}

export function logout(message) {
    session.token = null;
    shell = null;
    if (message) toast(message);
    location.hash = "/";
    render();
}

setUnauthorizedHandler(() => logout("Your session has expired. Please log in again."));

function buildShell() {
    const username = session.claims?.sub || "user";
    const links = {};
    const sidebar = h("aside", { class: "sidebar", "aria-label": "Main navigation" },
        h("a", { class: "brand", href: "#/" }, h("span", { class: "brand-mark" }, "F"), "FinLedger"),
        h("nav", { class: "nav" },
            h("div", { class: "nav-label" }, "Workspace"),
            navItems.map((item) => (links[item.id] = h("a", { href: item.href }, icon(item.icon), item.label)))),
        h("nav", { class: "nav" },
            h("div", { class: "nav-label" }, "Developers"),
            h("a", { href: "/swagger-ui.html", target: "_blank", rel: "noopener" }, icon("file"), "API docs")),
        h("div", { class: "sidebar-foot" },
            h("div", { class: "avatar", "aria-hidden": "true" }, username.slice(0, 1).toUpperCase()),
            h("div", { class: "who" }, h("strong", {}, username), h("span", { class: "subtle" }, "Signed in")),
            h("button", { class: "btn btn-ghost icon-btn", title: "Log out", "aria-label": "Log out", onclick: () => logout() }, icon("logout"))));

    const topbar = h("header", { class: "topbar" },
        h("a", { class: "brand", href: "#/" }, h("span", { class: "brand-mark" }, "F"), "FinLedger"),
        h("button", { class: "btn btn-ghost icon-btn", "aria-label": "Open menu", onclick: () => sidebar.classList.toggle("open") }, icon("menu")));

    const main = h("main", { class: "main", id: "main", tabindex: "-1" });
    app.replaceChildren(h("div", { class: "shell" }, sidebar, h("div", {}, topbar, main)));
    sidebar.addEventListener("click", (e) => { if (e.target.closest("a")) sidebar.classList.remove("open"); });
    return { main, links, sidebar };
}

let renderId = 0;

async function render() {
    if (!session.valid) {
        shell = null;
        app.replaceChildren(loginView({ onLoggedIn: () => { shell = null; navigate("/"); } }));
        document.title = "Log in · FinLedger";
        return;
    }
    if (!shell) shell = buildShell();

    const path = location.hash.slice(1) || "/";
    const route = routes.find((r) => r.pattern.test(path));
    const current = ++renderId;

    for (const [id, link] of Object.entries(shell.links)) {
        if (route && id === route.nav) link.setAttribute("aria-current", "page");
        else link.removeAttribute("aria-current");
    }

    if (!route) {
        shell.main.replaceChildren(h("div", { class: "empty" }, h("h3", {}, "Page not found"), h("a", { href: "#/" }, "Back to overview")));
        return;
    }

    document.title = `${route.title} · FinLedger`;
    const params = path.match(route.pattern).slice(1).map(Number);
    const content = await route.view(...params);
    if (current !== renderId) return;   // a newer navigation started while this one loaded
    shell.main.replaceChildren(content);
    shell.main.focus({ preventScroll: true });
    window.scrollTo(0, 0);
}

window.addEventListener("hashchange", render);
render();