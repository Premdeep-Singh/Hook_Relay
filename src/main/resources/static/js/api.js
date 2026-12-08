const AUTH_STORAGE_KEY = "hookrelay_basic_auth";

export const state = {
    authHeader: sessionStorage.getItem(AUTH_STORAGE_KEY) || null,
    relays: [],
    relayMap: new Map(),
    settings: {
        inputPort: Number(window.location.port || 8080),
        demoTargetPort: Number(window.location.port || 8080),
        defaultMaxAttempts: 5,
        defaultInitialRetryDelayMs: 10000,
        defaultMaxRetryDelayMs: 1800000,
        defaultRetentionSeconds: 86400
    },
    activeTab: "overview",
    refreshTimer: null
};

export const $ = (id) => document.getElementById(id);

export function escapeHtml(value) {
    if (value === null || value === undefined) return "";
    return String(value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

export function showToast(message) {
    const toast = $("toast");
    toast.textContent = message;
    toast.classList.remove("hidden");
    setTimeout(() => toast.classList.add("hidden"), 3000);
}

export function formatDate(iso) {
    if (!iso) return "—";
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? escapeHtml(iso) : d.toLocaleString();
}

export function toIsoParam(localInputVal) {
    if (!localInputVal) return null;
    const d = new Date(localInputVal);
    return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export function statusBadge(status) {
    switch (status) {
        case "DELIVERED":
            return `<span class="badge badge-success">${escapeHtml(status)}</span>`;
        case "DEAD_LETTER":
            return `<span class="badge badge-danger">${escapeHtml(status)}</span>`;
        case "RETRY_SCHEDULED":
            return `<span class="badge badge-warning">${escapeHtml(status)}</span>`;
        case "PROCESSING":
            return `<span class="badge badge-info">${escapeHtml(status)}</span>`;
        default:
            return `<span class="badge badge-neutral">${escapeHtml(status)}</span>`;
    }
}

export function relayNameFor(relayId) {
    const r = state.relayMap.get(relayId);
    return r ? r.name : relayId;
}

export function buildIngestionUrl(ingestionPath) {
    const proto = window.location.protocol || "http:";
    const host = window.location.hostname || "localhost";
    const port = state.settings?.inputPort || window.location.port || 8080;
    return `${proto}//${host}:${port}${ingestionPath}`;
}

export function setAuthCredentials(username, password) {
    state.authHeader = `Basic ${btoa(`${username}:${password}`)}`;
}

export function persistAuth() {
    if (state.authHeader) {
        sessionStorage.setItem(AUTH_STORAGE_KEY, state.authHeader);
    }
}

export function clearAuth() {
    state.authHeader = null;
    sessionStorage.removeItem(AUTH_STORAGE_KEY);
}

export function showAuthOverlay(errorMsg = "") {
    $("authOverlay").classList.remove("hidden");
    const err = $("loginError");
    if (errorMsg) {
        err.textContent = errorMsg;
        err.classList.remove("hidden");
    } else {
        err.classList.add("hidden");
    }
}

export function hideAuthOverlay() {
    $("authOverlay").classList.add("hidden");
    $("loginError").classList.add("hidden");
}

export async function apiFetch(path, options = {}) {
    if (!state.authHeader) {
        showAuthOverlay();
        throw new Error("Authentication required");
    }
    const headers = new Headers(options.headers || {});
    headers.set("Authorization", state.authHeader);
    if (options.body && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
    }

    const resp = await fetch(path, { ...options, headers });
    if (resp.status === 401) {
        clearAuth();
        showAuthOverlay("Invalid username or password.");
        throw new Error("Unauthorized");
    }
    if (!resp.ok) {
        let msg = `Request failed (${resp.status})`;
        try {
            const payload = await resp.json();
            if (payload && payload.message) {
                msg = payload.message;
            }
        } catch (_) {
            // Ignore non-JSON error bodies
        }
        throw new Error(msg);
    }
    if (resp.status === 204) {
        return null;
    }
    return resp.json();
}

export function updateSortIndicators(selector, activeField, activeDir) {
    document.querySelectorAll(selector).forEach((th) => {
        const indicator = th.querySelector(".sort-ind");
        if (!indicator) return;
        if (th.dataset.sortField === activeField) {
            indicator.textContent = activeDir === "asc" ? " ▲" : " ▼";
        } else {
            indicator.textContent = "";
        }
    });
}
