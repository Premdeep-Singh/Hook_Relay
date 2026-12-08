import {
    $, apiFetch, escapeHtml, formatDate, relayNameFor,
    showToast, toIsoParam, updateSortIndicators
} from "./api.js";

const dlqState = {
    page: 0,
    totalPages: 1,
    sortField: "receivedAt",
    sortDir: "desc"
};

export async function loadDlq(clamped = false) {
    const params = new URLSearchParams({
        page: dlqState.page,
        size: 20,
        sort: `${dlqState.sortField},${dlqState.sortDir}`
    });
    const search = $("dlqFilterSearch").value.trim();
    const relayId = $("dlqFilterRelay").value;
    const from = toIsoParam($("dlqFilterFrom").value);
    const to = toIsoParam($("dlqFilterTo").value);
    if (search) params.set("search", search);
    if (relayId) params.set("relayId", relayId);
    if (from) params.set("from", from);
    if (to) params.set("to", to);

    const pageData = await apiFetch(`/api/dlq?${params.toString()}`);
    dlqState.totalPages = Math.max(1, pageData.totalPages || 1);
    if (!clamped && dlqState.page >= dlqState.totalPages) {
        dlqState.page = dlqState.totalPages - 1;
        return loadDlq(true);
    }

    $("dlqPageInfo").textContent = `Page ${pageData.number + 1} of ${dlqState.totalPages} (${pageData.totalElements} total)`;
    $("dlqPrevBtn").disabled = pageData.first;
    $("dlqNextBtn").disabled = pageData.last;
    updateSortIndicators("#tab-dlq th[data-sort-field]", dlqState.sortField, dlqState.sortDir);

    const tbody = $("dlqTableBody");
    if (!pageData.content.length) {
        tbody.innerHTML = '<tr><td colspan="7" class="empty-cell">Dead Letter Queue is empty.</td></tr>';
        return;
    }
    tbody.innerHTML = pageData.content.map((e) => `
        <tr>
            <td class="mono">${escapeHtml(e.id)}</td>
            <td>${escapeHtml(relayNameFor(e.relayId))}</td>
            <td class="mono">${escapeHtml(e.destinationUrl)}</td>
            <td>${e.attemptCount} / ${e.maxAttempts}</td>
            <td>${formatDate(e.receivedAt)}</td>
            <td class="text-danger">${escapeHtml(e.failureReason || "Unknown failure")}</td>
            <td>
                <div class="action-group">
                    <button class="btn btn-secondary btn-sm" data-inspect-event="${escapeHtml(e.id)}">Inspect</button>
                    <button class="btn btn-primary btn-sm" data-replay-event="${escapeHtml(e.id)}">Replay</button>
                    <button class="btn btn-danger btn-sm" data-delete-dlq="${escapeHtml(e.id)}">Delete</button>
                </div>
            </td>
        </tr>
    `).join("");
}

export function bindDlqHandlers() {
    const safeLoad = () => loadDlq().catch((err) => showToast(err.message || "Failed to load DLQ"));

    $("applyDlqFiltersBtn").addEventListener("click", () => {
        dlqState.sortField = $("dlqSortField").value;
        dlqState.sortDir = $("dlqSortDir").value;
        dlqState.page = 0;
        safeLoad();
    });
    $("dlqFilterSearch").addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
            dlqState.page = 0;
            safeLoad();
        }
    });
    $("dlqSortField").addEventListener("change", () => {
        dlqState.sortField = $("dlqSortField").value;
        dlqState.page = 0;
        safeLoad();
    });
    $("dlqSortDir").addEventListener("change", () => {
        dlqState.sortDir = $("dlqSortDir").value;
        dlqState.page = 0;
        safeLoad();
    });
    $("resetDlqFiltersBtn").addEventListener("click", () => {
        $("dlqFilterSearch").value = "";
        $("dlqFilterRelay").value = "";
        $("dlqFilterFrom").value = "";
        $("dlqFilterTo").value = "";
        $("dlqSortField").value = "receivedAt";
        $("dlqSortDir").value = "desc";
        dlqState.sortField = "receivedAt";
        dlqState.sortDir = "desc";
        dlqState.page = 0;
        safeLoad();
    });
    $("dlqPrevBtn").addEventListener("click", () => {
        if (dlqState.page > 0) {
            dlqState.page -= 1;
            safeLoad();
        }
    });
    $("dlqNextBtn").addEventListener("click", () => {
        if (dlqState.page + 1 < dlqState.totalPages) {
            dlqState.page += 1;
            safeLoad();
        }
    });
    document.querySelectorAll("#tab-dlq th[data-sort-field]").forEach((th) => {
        th.addEventListener("click", () => {
            const field = th.dataset.sortField;
            if (dlqState.sortField === field) {
                dlqState.sortDir = dlqState.sortDir === "desc" ? "asc" : "desc";
            } else {
                dlqState.sortField = field;
                dlqState.sortDir = "desc";
            }
            $("dlqSortField").value = dlqState.sortField;
            $("dlqSortDir").value = dlqState.sortDir;
            dlqState.page = 0;
            safeLoad();
        });
    });
}
