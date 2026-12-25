// All number and date formatting lives here, so every screen shows money the same way.
// The API sends amounts as JSON numbers with at most 2 decimals; we only format, never calculate.

const LOCALE = "en-GB";
const moneyFormats = new Map();

export function money(value, currency = "EUR", { sign = false } = {}) {
    if (value === null || value === undefined) return "—";
    const key = currency + sign;
    if (!moneyFormats.has(key)) {
        moneyFormats.set(key, new Intl.NumberFormat(LOCALE, {
            style: "currency",
            currency,
            minimumFractionDigits: 2,
            maximumFractionDigits: 2,
            signDisplay: sign ? "exceptZero" : "auto"
        }));
    }
    return moneyFormats.get(key).format(Number(value));
}

// Compact form for KPI tiles: €1.55m, €291.3k
export function moneyShort(value, currency = "EUR") {
    if (value === null || value === undefined) return "—";
    return new Intl.NumberFormat(LOCALE, {
        style: "currency", currency, notation: "compact", maximumFractionDigits: 2
    }).format(Number(value));
}

export function percent(fraction, digits = 1) {
    if (fraction === null || fraction === undefined) return "—";
    return new Intl.NumberFormat(LOCALE, {
        style: "percent", minimumFractionDigits: digits, maximumFractionDigits: digits
    }).format(Number(fraction));
}

export function multiple(value) {
    if (value === null || value === undefined) return "—";
    return Number(value).toFixed(2) + "x";
}

export function date(iso) {
    if (!iso) return "—";
    const d = new Date(iso.length === 10 ? iso + "T00:00:00" : iso);
    return d.toLocaleDateString(LOCALE, { day: "2-digit", month: "short", year: "numeric" });
}

export function dateTime(iso) {
    if (!iso) return "—";
    return new Date(iso).toLocaleString(LOCALE, {
        day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit"
    });
}

export function today() {
    const d = new Date();
    return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
}

export function shortId(uuid) {
    return uuid ? uuid.slice(0, 8) : "—";
}

// Parses what a person types in an amount field: "1,250.50" or "1250.5" → 1250.5.
// Returns null unless it's an amount with at most 2 decimals (zero only if allowZero).
export function parseAmount(text, { allowZero = false } = {}) {
    const cleaned = String(text).trim().replace(/[\s,]/g, "");
    if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) return null;
    const value = Number(cleaned);
    if (value < 0 || (!allowZero && value === 0)) return null;
    return value;
}