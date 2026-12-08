import {
    $, apiFetch, escapeHtml, formatDate, showToast,
    toIsoParam, updateSortIndicators
} from "./api.js";

const attemptState = {
    page: 0,
    totalPages: 1,
    sortField: "attemptedAt",
    sortDir: "desc"
};

export async function loadAttempts(clamped = false) {
    const params = new URLSearchParams({
        page: attemptState.page,
        size: 20,
        sort: `${attemptState.sortField},${attemptState.sortDir}`
    });
    const search = $("attemptFilterSearch").value.trim();
    const relayId = $("attemptFilterRelay").value;
    const outcome = $("attemptFilterOutcome").value;
    const statusCode = $("attemptFilterStatusCode").value.trim();
    const from = toIsoParam($("attemptFilterFrom").value);
    const to = toIsoParam($("attemptFilterTo").value);

    if (search) params.set("search", search);
    if (relayId) params.set("relayId", relayId);
    if (outcome !== "") params.set("successful", outcome);
    if (statusCode) params.set("statusCode", statusCode);
    if (from) params.set("from", from);
    if (to) params.set("to", to);

    const pageData = await apiFetch(`/api/attempts?${params.toString()}`);
    attemptState.totalPages = Math.max(1, pageData.totalPages || 1);
    if (!clamped && attemptState.page >= attemptState.totalPages) {
        attemptState.page = attemptState.totalPages - 1;
        return loadAttempts(true);
    }

    $("attemptsPageInfo").textContent = `Page ${pageData.number + 1} of ${attemptState.totalPages} (${pageData.totalElements} total)`;
    $("attemptsPrevBtn").disabled = pageData.first;
    $("attemptsNextBtn").disabled = pageData.last;
    updateSortIndicators("#tab-attempts th[data-sort-field]", attemptState.sortField, attemptState.sortDir);

    const tbody = $("attemptsTableBody");
    if (!pageData.content.length) {
        tbody.innerHTML = '<tr><td colspan="8" class="empty-cell">No delivery attempt logs match the current filters.</td></tr>';
        return;
    }

    tbody.innerHTML = pageData.content.map((a) => `
        <tr>
            <td class="mono">${escapeHtml(a.eventId)}</td>
            <td>#${a.attemptNumber}</td>
            <td>${a.successful ? '<span class="badge badge-success">Success</span>' : '<span class="badge badge-danger">Failed</span>'}</td>
            <td>${a.responseStatusCode ?? "—"}</td>
            <td>${a.responseDurationMs} ms</td>
            <td>${formatDate(a.attemptedAt)}</td>
            <td class="muted">${escapeHtml(a.errorMessage || "—")}</td>
            <td>
                <button class="btn btn-secondary btn-sm" data-inspect-event="${escapeHtml(a.eventId)}">Inspect Event</button>
            </td>
        </tr>
    `).join("");
}

export function bindAttemptLogHandlers() {
    const safeLoad = () => loadAttempts().catch((err) => showToast(err.message || "Failed to load delivery logs"));

    $("applyAttemptFiltersBtn").addEventListener("click", () => {
        attemptState.sortField = $("attemptSortField").value;
        attemptState.sortDir = $("attemptSortDir").value;
        attemptState.page = 0;
        safeLoad();
    });
    $("attemptFilterSearch").addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
            attemptState.page = 0;
            safeLoad();
        }
    });
    $("attemptSortField").addEventListener("change", () => {
        attemptState.sortField = $("attemptSortField").value;
        attemptState.page = 0;
        safeLoad();
    });
    $("attemptSortDir").addEventListener("change", () => {
        attemptState.sortDir = $("attemptSortDir").value;
        attemptState.page = 0;
        safeLoad();
    });
    $("resetAttemptFiltersBtn").addEventListener("click", () => {
        $("attemptFilterSearch").value = "";
        $("attemptFilterRelay").value = "";
        $("attemptFilterOutcome").value = "";
        $("attemptFilterStatusCode").value = "";
        $("attemptFilterFrom").value = "";
        $("attemptFilterTo").value = "";
        $("attemptSortField").value = "attemptedAt";
        $("attemptSortDir").value = "desc";
        attemptState.sortField = "attemptedAt";
        attemptState.sortDir = "desc";
        attemptState.page = 0;
        safeLoad();
    });
    $("attemptsPrevBtn").addEventListener("click", () => {
        if (attemptState.page > 0) {
            attemptState.page -= 1;
            safeLoad();
        }
    });
    $("attemptsNextBtn").addEventListener("click", () => {
        if (attemptState.page + 1 < attemptState.totalPages) {
            attemptState.page += 1;
            safeLoad();
        }
    });
    document.querySelectorAll("#tab-attempts th[data-sort-field]").forEach((th) => {
        th.addEventListener("click", () => {
            const field = th.dataset.sortField;
            if (attemptState.sortField === field) {
                attemptState.sortDir = attemptState.sortDir === "desc" ? "asc" : "desc";
            } else {
                attemptState.sortField = field;
                attemptState.sortDir = "desc";
            }
            $("attemptSortField").value = attemptState.sortField;
            $("attemptSortDir").value = attemptState.sortDir;
            attemptState.page = 0;
            safeLoad();
        });
    });
}
