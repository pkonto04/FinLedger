// Small building blocks shared by every screen.
// h() creates elements without innerHTML, so data from the API can never inject markup.

export function h(tag, props = {}, ...children) {
    const el = document.createElement(tag);
    for (const [key, value] of Object.entries(props || {})) {
        if (value === null || value === undefined || value === false) continue;
        if (key === "class") el.className = value;
        else if (key === "style") el.style.cssText = value;
        else if (key.startsWith("on") && typeof value === "function") el.addEventListener(key.slice(2).toLowerCase(), value);
        else if (key === "html") el.innerHTML = value;           // only ever used with our own static icons
        else if (value === true) el.setAttribute(key, "");
        else el.setAttribute(key, value);
    }
    append(el, children);
    return el;
}

function append(el, children) {
    for (const child of children.flat(Infinity)) {
        if (child === null || child === undefined || child === false) continue;
        el.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
}

// Inline SVG icons (stroke style, 24px grid)
const paths = {
    home: '<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z"/>',
    wallet: '<path d="M3 7a2 2 0 0 1 2-2h13v4"/><path d="M3 7v11a2 2 0 0 0 2 2h15V9H5a2 2 0 0 1-2-2z"/><circle cx="16" cy="14.5" r="1.2"/>',
    check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>',
    scale: '<path d="M12 3v18M5 21h14M6 7h12M6 7l-3 7a3 3 0 0 0 6 0zM18 7l-3 7a3 3 0 0 0 6 0z"/>',
    chart: '<path d="M4 20V4M4 20h16"/><path d="m7 15 4-4 3 3 6-7"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    arrows: '<path d="M7 7h12l-3-3M17 17H5l3 3"/>',
    undo: '<path d="M9 14 4 9l5-5"/><path d="M4 9h10a6 6 0 0 1 0 12h-3"/>',
    upload: '<path d="M12 16V4M7 9l5-5 5 5"/><path d="M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3"/>',
    file: '<path d="M14 3H6a1 1 0 0 0-1 1v16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V8z"/><path d="M14 3v5h5"/>',
    logout: '<path d="M15 4h4a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-4M10 17l5-5-5-5M15 12H3"/>',
    menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
    x: '<path d="M6 6l12 12M18 6 6 18"/>',
    alert: '<path d="M12 9v4M12 17h.01"/><path d="M10.3 3.9 2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"/>',
    briefcase: '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="M8 7V5a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M3 13h18"/>',
    shield: '<path d="M12 3 4 6v6c0 4.5 3.4 8.3 8 9 4.6-.7 8-4.5 8-9V6z"/><path d="m9 12 2 2 4-4"/>',
    bolt: '<path d="M13 3 4 14h7l-1 7 9-11h-7z"/>'
};

export function icon(name) {
    const span = h("span", { class: "icon", "aria-hidden": "true", style: "display:inline-flex" });
    span.innerHTML = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${paths[name] || ""}</svg>`;
    return span;
}

// ---------- Feedback ----------

export function toast(message, { tone = "default", timeout = 4000 } = {}) {
    const host = document.getElementById("toasts");
    const close = h("button", { class: "btn btn-ghost", "aria-label": "Dismiss", onclick: () => item.remove() }, icon("x"));
    const item = h("div", { class: `toast ${tone === "neg" ? "neg" : ""}` }, h("span", {}, message), close);
    host.append(item);
    setTimeout(() => item.remove(), timeout);
}

export function badge(text, tone = "") {
    return h("span", { class: `badge ${tone}` }, text);
}

export function emptyState({ iconName = "file", title, text, action }) {
    return h("div", { class: "empty" },
        h("div", { class: "empty-icon" }, icon(iconName)),
        h("h3", {}, title),
        text && h("p", { class: "subtle" }, text),
        action);
}

export function errorState(error, retry) {
    return h("div", { class: "empty" },
        h("div", { class: "empty-icon", style: "color:var(--neg)" }, icon("alert")),
        h("h3", {}, "Something went wrong"),
        h("p", { class: "subtle" }, error.message),
        retry && h("button", { class: "btn", onclick: retry }, "Try again"));
}

export function skeletonRows(count = 4) {
    return h("div", { class: "card-body", "aria-busy": "true" },
        Array.from({ length: count }, (_, i) =>
            h("div", { class: "skeleton line", style: `width:${90 - i * 12}%` })));
}

export function errorCallout(error) {
    return h("div", { class: "callout neg", role: "alert" },
        icon("alert"),
        h("div", {},
            h("strong", {}, error.message),
            error.details?.length ? h("ul", {}, error.details.slice(0, 8).map((d) => h("li", {}, d))) : null));
}

// ---------- Buttons with a busy state ----------

export async function withBusy(button, task) {
    const label = button.innerHTML;
    button.disabled = true;
    button.innerHTML = "";
    button.append(h("span", { class: "spinner sm", "aria-hidden": "true" }), "Working…");
    try {
        return await task();
    } finally {
        button.disabled = false;
        button.innerHTML = label;
    }
}

// ---------- Modal forms ----------
// openForm builds a <dialog> with fields, validates on submit, and calls onSubmit(values).
// Server errors are shown inside the dialog, so the person never loses what they typed.

export function field({ name, label, type = "text", value = "", hint, required = true, options, affix, attrs = {} }) {
    const id = `f-${name}-${Math.random().toString(36).slice(2, 7)}`;
    let control;
    if (options) {
        control = h("select", { class: "input", id, name, required }, options.map((o) =>
            h("option", { value: o.value, selected: String(o.value) === String(value) }, o.label)));
    } else {
        control = h("input", {
            class: `input ${attrs.inputmode === "decimal" ? "num" : ""} ${affix?.left ? "has-left" : ""} ${affix?.right ? "has-right" : ""}`,
            id, name, type, value, required, autocomplete: "off", ...attrs
        });
    }
    const errorId = id + "-error";
    const error = h("div", { class: "error-text", id: errorId, hidden: true });
    control.setAttribute("aria-describedby", errorId);
    const wrapped = affix
        ? h("div", { class: "input-affix" },
            affix.left && h("span", { class: "affix left" }, affix.left),
            control,
            affix.right && h("span", { class: "affix right" }, affix.right))
        : control;
    return h("div", { class: "field" }, h("label", { for: id }, label), wrapped, hint && h("div", { class: "hint" }, hint), error);
}

export function openForm({ title, description, fields, submitLabel = "Save", validate, onSubmit }) {
    const formId = "form-" + Math.random().toString(36).slice(2, 8);
    const errorHost = h("div");
    const form = h("form", { class: "form", id: formId, novalidate: true }, errorHost, fields);
    // form= links the button in the footer to the form, so Enter in any field submits it
    const submit = h("button", { class: "btn btn-primary", type: "submit", form: formId }, submitLabel);
    const cancel = h("button", { class: "btn", type: "button", onclick: () => dialog.close() }, "Cancel");

    const dialog = h("dialog", { class: "modal", "aria-labelledby": "modal-title" },
        h("div", { class: "modal-head" },
            h("div", {}, h("h2", { id: "modal-title" }, title), description && h("p", { class: "subtle" }, description)),
            h("button", { class: "btn btn-ghost icon-btn", type: "button", "aria-label": "Close", onclick: () => dialog.close() }, icon("x"))),
        h("div", { class: "modal-body" }, form),
        h("div", { class: "modal-foot" }, cancel, submit));

    form.addEventListener("submit", async (event) => {
        event.preventDefault();
        errorHost.replaceChildren();
        const values = Object.fromEntries(new FormData(form).entries());
        const problems = validate ? validate(values) : {};
        showFieldErrors(form, problems);
        if (Object.keys(problems).length) {
            form.querySelector('[aria-invalid="true"]')?.focus();
            return;
        }
        try {
            await withBusy(submit, () => onSubmit(values));
            dialog.close();
        } catch (error) {
            errorHost.replaceChildren(errorCallout(error));
        }
    });

    dialog.addEventListener("close", () => dialog.remove());
    document.body.append(dialog);
    dialog.showModal();
    form.querySelector("input, select")?.focus();
    return dialog;
}

function showFieldErrors(form, problems) {
    for (const control of form.querySelectorAll("input, select")) {
        const message = problems[control.name];
        const error = form.querySelector("#" + CSS.escape(control.getAttribute("aria-describedby")));
        control.setAttribute("aria-invalid", message ? "true" : "false");
        if (error) {
            error.hidden = !message;
            error.textContent = message || "";
        }
    }
}

export function confirmDialog({ title, text, confirmLabel = "Confirm", danger = false }) {
    return new Promise((resolve) => {
        let result = false;
        const ok = h("button", { class: `btn ${danger ? "btn-danger" : "btn-primary"}`, onclick: () => { result = true; dialog.close(); } }, confirmLabel);
        const dialog = h("dialog", { class: "modal", "aria-labelledby": "confirm-title" },
            h("div", { class: "modal-head" }, h("div", {}, h("h2", { id: "confirm-title" }, title))),
            h("div", { class: "modal-body" }, h("p", { class: "muted" }, text)),
            h("div", { class: "modal-foot" }, h("button", { class: "btn", onclick: () => dialog.close() }, "Cancel"), ok));
        dialog.addEventListener("close", () => { dialog.remove(); resolve(result); });
        document.body.append(dialog);
        dialog.showModal();
        ok.focus();
    });
}

// ---------- Async sections ----------
// Shows a skeleton, runs load(), then render(data). On failure shows the error with a retry button.
// Returns the container immediately so a page can lay out all its sections at once.

export function section(load, render, { skeleton = skeletonRows() } = {}) {
    const host = h("div");
    const run = async () => {
        host.replaceChildren(skeleton.cloneNode(true));
        try {
            const data = await load();
            host.replaceChildren(render(data, run) ?? "");
        } catch (error) {
            if (error.status === 401) return;
            host.replaceChildren(errorState(error, run));
        }
    };
    run();
    return host;
}

export function pageHead({ crumbs, title, subtitle, actions }) {
    return h("header", { class: "page-head" },
        h("div", {},
            crumbs && h("nav", { class: "crumbs", "aria-label": "Breadcrumb" },
                crumbs.map((c, i) => [i > 0 && " / ", c.href ? h("a", { href: c.href }, c.label) : c.label])),
            h("h1", {}, title),
            subtitle && h("p", { class: "muted" }, subtitle)),
        actions && h("div", { class: "actions" }, actions));
}

export function kpi(label, value, hint, tone = "") {
    return h("div", { class: "card kpi" },
        h("div", { class: "kpi-label" }, label),
        h("div", { class: `kpi-value ${tone}` }, value),
        hint && h("div", { class: "kpi-hint" }, hint));
}

export function segmented(name, options, value, onChange) {
    return h("div", { class: "segmented", role: "radiogroup" },
        options.map((o) => h("label", {},
            h("input", {
                type: "radio", name, value: o.value, checked: o.value === value,
                onchange: (e) => e.target.checked && onChange(o.value)
            }),
            h("span", {}, o.label))));
}

export function downloadText(fileName, text, type = "text/csv") {
    const url = URL.createObjectURL(new Blob([text], { type }));
    const a = h("a", { href: url, download: fileName });
    document.body.append(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}