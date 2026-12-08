import {
    $, apiFetch, escapeHtml, formatDate, relayNameFor,
    showToast, statusBadge, toIsoParam, updateSortIndicators
} from "./api.js";

const eventState = {
    page: 0,
    totalPages: 1,
    sortField: "receivedAt",
    sortDir: "desc"
};

export async function loadEvents(clamped = false) {
    const params = new URLSearchParams({
        page: eventState.page,
        size: 20,
        sort: `${eventState.sortField},${eventState.sortDir}`
    });
    const search = $("eventFilterSearch").value.trim();
    const relayId = $("eventFilterRelay").value;
    const status = $("eventFilterStatus").value;
    const from = toIsoParam($("eventFilterFrom").value);
    const to = toIsoParam($("eventFilterTo").value);
    if (search) params.set("search", search);
    if (relayId) params.set("relayId", relayId);
    if (status) params.set("status", status);
    if (from) params.set("from", from);
    if (to) params.set("to", to);

    const pageData = await apiFetch(`/api/events?${params.toString()}`);
    eventState.totalPages = Math.max(1, pageData.totalPages || 1);
    if (!clamped && eventState.page >= eventState.totalPages) {
        eventState.page = eventState.totalPages - 1;
        return loadEvents(true);
    }

    $("eventsPageInfo").textContent = `Page ${pageData.number + 1} of ${eventState.totalPages} (${pageData.totalElements} total)`;
    $("eventsPrevBtn").disabled = pageData.first;
    $("eventsNextBtn").disabled = pageData.last;
    updateSortIndicators("#tab-events th[data-sort-field]", eventState.sortField, eventState.sortDir);

    const tbody = $("eventsTableBody");
    if (!pageData.content.length) {
        tbody.innerHTML = '<tr><td colspan="8" class="empty-cell">No events match the current filters.</td></tr>';
        return;
    }
    tbody.innerHTML = pageData.content.map((e) => `
        <tr>
            <td class="mono">${escapeHtml(e.id)}</td>
            <td>${escapeHtml(relayNameFor(e.relayId))}</td>
            <td>${statusBadge(e.status)}</td>
            <td>${e.attemptCount} / ${e.maxAttempts}</td>
            <td>${formatDate(e.receivedAt)}</td>
            <td>${e.deliveredAt ? formatDate(e.deliveredAt) : formatDate(e.nextAttemptAt)}</td>
            <td class="muted">${escapeHtml(e.failureReason || "—")}</td>
            <td>
                <button class="btn btn-secondary btn-sm" data-inspect-event="${escapeHtml(e.id)}">Inspect</button>
            </td>
        </tr>
    `).join("");
}

export async function inspectEvent(eventId) {
    $("eventModal").classList.remove("hidden");
    $("eventDetailContent").innerHTML = '<p class="muted">Loading event details…</p>';
    try {
        const [detail, attempts] = await Promise.all([
            apiFetch(`/api/events/${eventId}`),
            apiFetch(`/api/events/${eventId}/attempts`)
        ]);
        const headersJson = JSON.stringify(detail.headers || {}, null, 2);
        const attemptsHtml = attempts.length
            ? `<table>
                <thead><tr><th>#</th><th>Attempted</th><th>Status Code</th><th>Duration</th><th>Outcome</th><th>Error</th></tr></thead>
                <tbody>
                    ${attempts.map((a) => `
                        <tr>
                            <td>${a.attemptNumber}</td>
                            <td>${formatDate(a.attemptedAt)}</td>
                            <td>${a.responseStatusCode ?? "—"}</td>
                            <td>${a.responseDurationMs} ms</td>
                            <td>${a.successful ? '<span class="badge badge-success">Success</span>' : '<span class="badge badge-danger">Failed</span>'}</td>
                            <td>${escapeHtml(a.errorMessage || "—")}</td>
                        </tr>
                    `).join("")}
                </tbody>
            </table>`
            : '<p class="muted">No delivery attempts recorded yet.</p>';

        $("eventDetailContent").innerHTML = `
            <div class="detail-grid">
                <div class="detail-item"><span class="label">Event ID</span><span class="mono">${escapeHtml(detail.id)}</span></div>
                <div class="detail-item"><span class="label">Status</span>${statusBadge(detail.status)}</div>
                <div class="detail-item"><span class="label">Destination</span><span class="mono">${escapeHtml(detail.destinationUrl)}</span></div>
                <div class="detail-item"><span class="label">Attempts</span>${detail.attemptCount} / ${detail.maxAttempts}</div>
                <div class="detail-item"><span class="label">Received At</span>${formatDate(detail.receivedAt)}</div>
                <div class="detail-item"><span class="label">Expires At</span>${formatDate(detail.expiresAt)}</div>
                <div class="detail-item"><span class="label">Replay Of</span><span class="mono">${escapeHtml(detail.replayOfEventId || "—")}</span></div>
                <div class="detail-item"><span class="label">Payload Size</span>${detail.payloadSizeBytes} bytes</div>
            </div>
            <h4>Permitted Headers</h4>
            <pre class="code-block">${escapeHtml(headersJson)}</pre>
            <h4>Payload Preview</h4>
            <pre class="code-block">${escapeHtml(detail.payloadPreview || "(empty)")}</pre>
            <h4>Delivery Attempts</h4>
            <div class="table-wrap">${attemptsHtml}</div>
        `;
    } catch (err) {
        $("eventDetailContent").innerHTML = `<p class="error-text">${escapeHtml(err.message)}</p>`;
    }
}

export function bindEventExplorerHandlers() {
    const safeLoad = () => loadEvents().catch((err) => showToast(err.message || "Failed to load events"));
    $("closeEventModalBtn").addEventListener("click", () => $("eventModal").classList.add("hidden"));

    $("applyEventFiltersBtn").addEventListener("click", () => {
        eventState.sortField = $("eventSortField").value;
        eventState.sortDir = $("eventSortDir").value;
        eventState.page = 0;
        safeLoad();
    });
    $("eventFilterSearch").addEventListener("keydown", (e) => {
        if (e.key === "Enter") {
            eventState.page = 0;
            safeLoad();
        }
    });
    $("eventSortField").addEventListener("change", () => {
        eventState.sortField = $("eventSortField").value;
        eventState.page = 0;
        safeLoad();
    });
    $("eventSortDir").addEventListener("change", () => {
        eventState.sortDir = $("eventSortDir").value;
        eventState.page = 0;
        safeLoad();
    });
    $("resetEventFiltersBtn").addEventListener("click", () => {
        $("eventFilterSearch").value = "";
        $("eventFilterRelay").value = "";
        $("eventFilterStatus").value = "";
        $("eventFilterFrom").value = "";
        $("eventFilterTo").value = "";
        $("eventSortField").value = "receivedAt";
        $("eventSortDir").value = "desc";
        eventState.sortField = "receivedAt";
        eventState.sortDir = "desc";
        eventState.page = 0;
        safeLoad();
    });
    $("eventsPrevBtn").addEventListener("click", () => {
        if (eventState.page > 0) {
            eventState.page -= 1;
            safeLoad();
        }
    });
    $("eventsNextBtn").addEventListener("click", () => {
        if (eventState.page + 1 < eventState.totalPages) {
            eventState.page += 1;
            safeLoad();
        }
    });
    document.querySelectorAll("#tab-events th[data-sort-field]").forEach((th) => {
        th.addEventListener("click", () => {
            const field = th.dataset.sortField;
            if (eventState.sortField === field) {
                eventState.sortDir = eventState.sortDir === "desc" ? "asc" : "desc";
            } else {
                eventState.sortField = field;
                eventState.sortDir = "desc";
            }
            $("eventSortField").value = eventState.sortField;
            $("eventSortDir").value = eventState.sortDir;
            eventState.page = 0;
            safeLoad();
        });
    });
}
