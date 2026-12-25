import { api, session } from "../api.js";
import { h, icon, errorCallout, toast } from "../ui.js";

// The demo account is public (it's in the README); its data resets on every restart.
const DEMO = { username: "demo", password: "finledger-demo" };

export function loginView({ onLoggedIn }) {
    let mode = "login";   // or "register"
    const errorHost = h("div");
    const wake = h("div", { class: "callout", hidden: true },
        h("span", { class: "spinner sm", "aria-hidden": "true" }),
        h("span", {}, "Waking up the server. On the free tier the first request can take a couple of minutes."));

    const username = h("input", { class: "input", id: "username", name: "username", autocomplete: "username", required: true });
    const password = h("input", { class: "input", id: "password", name: "password", type: "password", autocomplete: "current-password", required: true });
    const submit = h("button", { class: "btn btn-primary btn-lg btn-block", type: "submit" }, "Log in");
    const demoButton = h("button", { class: "btn btn-lg btn-block", type: "button" }, icon("bolt"), "Explore the demo");
    const heading = h("h2", {}, "Welcome back");
    const sub = h("p", { class: "muted", style: "margin-top:4px" }, "Log in to your ledger.");
    const switchLink = h("button", { class: "btn btn-ghost btn-sm", type: "button" }, "Create an account");
    const passwordHint = h("div", { class: "hint", hidden: true }, "At least 8 characters.");

    async function signIn(name, pass, button) {
        errorHost.replaceChildren();
        const buttons = [submit, demoButton];
        const labels = buttons.map((b) => b.innerHTML);
        buttons.forEach((b) => (b.disabled = true));
        button.innerHTML = "";
        button.append(h("span", { class: "spinner sm", "aria-hidden": "true" }), "Signing in…");
        const slow = setTimeout(() => (wake.hidden = false), 4000);
        try {
            if (mode === "register" && button === submit) {
                await api.register(name, pass);
                toast("Account created. Welcome to FinLedger!");
            }
            const token = await api.login(name, pass);
            session.token = token.accessToken;
            onLoggedIn();
        } catch (error) {
            errorHost.replaceChildren(errorCallout(
                error.status === 401 ? { message: "That username and password don't match." } : error));
        } finally {
            clearTimeout(slow);
            wake.hidden = true;
            buttons.forEach((b, i) => { b.disabled = false; b.innerHTML = labels[i]; });
        }
    }

    const form = h("form", { class: "form", novalidate: true },
        h("div", { class: "field" }, h("label", { for: "username" }, "Username"), username),
        h("div", { class: "field" }, h("label", { for: "password" }, "Password"), password, passwordHint),
        submit);

    form.addEventListener("submit", (e) => {
        e.preventDefault();
        if (!username.value.trim() || !password.value) {
            errorHost.replaceChildren(errorCallout({ message: "Enter a username and a password." }));
            (username.value.trim() ? password : username).focus();
            return;
        }
        signIn(username.value.trim(), password.value, submit);
    });
    demoButton.addEventListener("click", () => signIn(DEMO.username, DEMO.password, demoButton));
    switchLink.addEventListener("click", () => {
        mode = mode === "login" ? "register" : "login";
        const registering = mode === "register";
        heading.textContent = registering ? "Create your account" : "Welcome back";
        sub.textContent = registering ? "Your own private ledger, separate from the demo." : "Log in to your ledger.";
        submit.textContent = registering ? "Create account" : "Log in";
        switchLink.textContent = registering ? "I already have an account" : "Create an account";
        password.autocomplete = registering ? "new-password" : "current-password";
        passwordHint.hidden = !registering;
        errorHost.replaceChildren();
        username.focus();
    });

    const point = (iconName, text) => h("li", {}, icon(iconName), h("span", {}, text));

    return h("div", { class: "auth" },
        h("section", { class: "auth-aside" },
            h("a", { class: "brand", href: "#/" }, h("span", { class: "brand-mark" }, "F"), "FinLedger"),
            h("div", { class: "auth-pitch" },
                h("h1", {}, "The books, the bank and the fund, in agreement."),
                h("p", {}, "A ledger built for fund operations: reconciliation, performance and fees, calculated from the same records."),
                h("ul", { class: "auth-points" },
                    point("scale", "Reconcile a bank statement in seconds, with every break explained."),
                    point("chart", "IRR, TVPI and time-weighted return as of any date."),
                    point("briefcase", "Management fees and a European carry waterfall, to the cent."),
                    point("shield", "Concurrency-safe balances and retry-safe transfers."))),
            h("p", { class: "auth-foot" }, "Built with Java 21, Spring Boot and PostgreSQL. ",
                h("a", { href: "https://github.com/pkonto04/FinLedger", target: "_blank", rel: "noopener" }, "Source on GitHub"))),
        h("section", { class: "auth-main" },
            h("div", { class: "auth-card" },
                h("div", {}, heading, sub),
                demoButton,
                h("div", { class: "divider" }, "or"),
                errorHost,
                form,
                wake,
                h("div", { style: "text-align:center" }, switchLink))));
}