// Thin wrapper around fetch: adds the bearer token, parses JSON,
// and turns every failure into an ApiError with a readable message.

const TOKEN_KEY = "finledger.token";

export class ApiError extends Error {
    constructor(status, message, details = []) {
        super(message);
        this.status = status;
        this.details = details;
    }
}

// sessionStorage: the token survives a page refresh but not closing the tab.
export const session = {
    get token() {
        try { return sessionStorage.getItem(TOKEN_KEY); } catch { return null; }
    },
    set token(value) {
        try {
            if (value) sessionStorage.setItem(TOKEN_KEY, value);
            else sessionStorage.removeItem(TOKEN_KEY);
        } catch { /* storage blocked: stays logged in until refresh */ }
    },
    // Reads the username and expiry from the JWT payload (display only; the server verifies it)
    get claims() {
        const token = this.token;
        if (!token) return null;
        try {
            const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
            return JSON.parse(atob(payload));
        } catch {
            return null;
        }
    },
    get valid() {
        const claims = this.claims;
        return !!claims && claims.exp * 1000 > Date.now();
    }
};

let onUnauthorized = () => {};
export function setUnauthorizedHandler(handler) {
    onUnauthorized = handler;
}

async function request(method, path, { body, form, headers = {} } = {}) {
    const init = { method, headers: { Accept: "application/json", ...headers } };

    if (session.token) init.headers.Authorization = `Bearer ${session.token}`;
    if (form) {
        init.body = form;                       // the browser sets the multipart boundary
    } else if (body !== undefined) {
        init.headers["Content-Type"] = "application/json";
        init.body = JSON.stringify(body);
    }

    let response;
    try {
        response = await fetch(path, init);
    } catch {
        throw new ApiError(0, "Can't reach the server. Check your connection and try again.");
    }

    if (response.status === 401 && !path.startsWith("/api/auth/")) {
        session.token = null;
        onUnauthorized();
        throw new ApiError(401, "Your session has expired. Please log in again.");
    }

    const text = await response.text();
    const data = text ? safeJson(text) : null;

    if (!response.ok) {
        const message = data?.message || `Request failed (${response.status})`;
        throw new ApiError(response.status, message, data?.details || []);
    }
    return data;
}

function safeJson(text) {
    try { return JSON.parse(text); } catch { return null; }
}

function query(params) {
    const entries = Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== "");
    return entries.length ? "?" + new URLSearchParams(entries).toString() : "";
}

// One function per endpoint, so views never build URLs themselves.
export const api = {
    login: (username, password) => request("POST", "/api/auth/login", { body: { username, password } }),
    register: (username, password) => request("POST", "/api/auth/register", { body: { username, password } }),

    accounts: () => request("GET", "/api/accounts"),
    account: (id) => request("GET", `/api/accounts/${id}`),
    createAccount: (owner, currency) => request("POST", "/api/accounts", { body: { owner, currency } }),

    transactions: (accountId, { type, page = 0, size = 20 } = {}) =>
        request("GET", `/api/accounts/${accountId}/transactions${query({ type, page, size })}`),
    createTransaction: (accountId, type, amount) =>
        request("POST", `/api/accounts/${accountId}/transactions`, { body: { type, amount } }),

    transfer: (fromAccountId, toAccountId, amount, idempotencyKey) =>
        request("POST", "/api/transfers", {
            body: { fromAccountId, toAccountId, amount },
            headers: { "Idempotency-Key": idempotencyKey }
        }),
    reverse: (transferReferenceId) => request("POST", `/api/transfers/${transferReferenceId}/reversal`),

    reconciliations: (accountId) => request("GET", `/api/accounts/${accountId}/reconciliations`),
    reconciliation: (accountId, runId) => request("GET", `/api/accounts/${accountId}/reconciliations/${runId}`),
    reconcile: (accountId, file, from, to) => {
        const form = new FormData();
        form.append("file", file);
        return request("POST", `/api/accounts/${accountId}/reconciliations${query({ from, to })}`, { form });
    },

    investments: () => request("GET", "/api/investments"),
    investment: (id) => request("GET", `/api/investments/${id}`),
    createInvestment: (fundName, currency, commitment) =>
        request("POST", "/api/investments", { body: { fundName, currency, commitment } }),
    cashFlows: (id) => request("GET", `/api/investments/${id}/cash-flows`),
    addCashFlow: (id, flow) => request("POST", `/api/investments/${id}/cash-flows`, { body: flow }),
    valuations: (id) => request("GET", `/api/investments/${id}/valuations`),
    addValuation: (id, valuation) => request("POST", `/api/investments/${id}/valuations`, { body: valuation }),
    performance: (id, asOf) => request("GET", `/api/investments/${id}/performance${query({ asOf })}`),
    feeTerms: (id) => request("GET", `/api/investments/${id}/fee-terms`),
    setFeeTerms: (id, terms) => request("PUT", `/api/investments/${id}/fee-terms`, { body: terms }),
    fees: (id, from, to) => request("GET", `/api/investments/${id}/fees${query({ from, to })}`),
    waterfall: (id, asOf, basis) => request("GET", `/api/investments/${id}/waterfall${query({ asOf, basis })}`)
};