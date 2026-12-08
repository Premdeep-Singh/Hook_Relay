import {
    $, apiFetch, clearAuth, hideAuthOverlay, persistAuth,
    setAuthCredentials, showAuthOverlay, showToast, state
} from "./api.js";
import { loadSettings, bindSettingsEvents } from "./settings.js";
import { loadRelays, openRelayModal, bindRelayEvents } from "./relays.js";
import { loadEvents, inspectEvent, bindEventExplorerHandlers } from "./events.js";
import { loadDlq, bindDlqHandlers } from "./dlq.js";
import { loadAttempts, bindAttemptLogHandlers } from "./attempts.js";
import { bindDemoHandlers } from "./demo.js";

async function loadHealth() {
    const badge = $("healthBadge");
    try {
        const resp = await fetch("/actuator/health");
        const data = await resp.json();
        const status = data.status || "UNKNOWN";
        badge.textContent = `Health: ${status}`;
        badge.className = status === "UP" ? "badge badge-success" : "badge badge-danger";
    } catch (_) {
        badge.textContent = "Health: DOWN";
        badge.className = "badge badge-danger";
    }
}

async function loadStats() {
    const stats = await apiFetch("/api/stats");
    $("statTotalRelays").textContent = stats.totalRelays;
    $("statActiveRelays").textContent = stats.activeRelays;
    $("statTotalEvents").textContent = stats.totalEvents;
    $("statQueueDepth").textContent = stats.queueDepth;
    $("statPendingEvents").textContent = stats.pendingEvents;
    $("statProcessingEvents").textContent = stats.processingEvents;
    $("statRetryEvents").textContent = stats.retryScheduledEvents;
    $("statDeliveredEvents").textContent = stats.deliveredEvents;
    $("statSuccessfulAttempts").textContent = stats.successfulAttempts;
    $("statDlqEvents").textContent = stats.deadLetterEvents;
    $("statFailedAttempts").textContent = stats.failedAttempts;
    $("statSuccessRate").textContent = `${stats.deliverySuccessRate}%`;
    $("statWorkers").textContent = `${stats.activeWorkers} / ${stats.workerPoolSize}`;
    $("dlqCountBadge").textContent = stats.deadLetterEvents;
}

export async function refreshAll() {
    await loadHealth();
    if (!state.authHeader) return;
    try {
        await Promise.all([loadStats(), loadRelays()]);
        if (state.activeTab === "events") await loadEvents();
        if (state.activeTab === "dlq") await loadDlq();
        if (state.activeTab === "attempts") await loadAttempts();
        if (state.activeTab === "settings") await loadSettings();
    } catch (_) {
        // Errors are surfaced via toast or auth modal
    }
}

function configureAutoRefresh() {
    if (state.refreshTimer) {
        clearInterval(state.refreshTimer);
        state.refreshTimer = null;
    }
    if ($("autoRefreshToggle").checked) {
        state.refreshTimer = setInterval(refreshAll, 5000);
    }
}

function bindGlobalEvents() {
    $("loginForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        const user = $("loginUsername").value.trim();
        const pass = $("loginPassword").value;
        setAuthCredentials(user, pass);
        try {
            await apiFetch("/api/stats");
            persistAuth();
            hideAuthOverlay();
            await loadSettings();
            await refreshAll();
            await loadEvents();
            await loadDlq();
        } catch (_) {
            // Auth overlay stays visible with error message
        }
    });

    $("signOutBtn").addEventListener("click", () => {
        clearAuth();
        showAuthOverlay();
    });

    $("refreshBtn").addEventListener("click", refreshAll);
    $("autoRefreshToggle").addEventListener("change", configureAutoRefresh);

    document.querySelectorAll(".tab").forEach((btn) => {
        btn.addEventListener("click", async () => {
            document.querySelectorAll(".tab").forEach((t) => t.classList.remove("active"));
            document.querySelectorAll(".tab-panel").forEach((p) => p.classList.remove("active"));
            btn.classList.add("active");
            state.activeTab = btn.dataset.tab;
            $(`tab-${state.activeTab}`).classList.add("active");
            try {
                if (state.activeTab === "events") await loadEvents();
                if (state.activeTab === "dlq") await loadDlq();
                if (state.activeTab === "attempts") await loadAttempts();
                if (state.activeTab === "relays") await loadRelays();
                if (state.activeTab === "settings") await loadSettings();
            } catch (err) {
                showToast(err.message || "Failed to load tab data");
            }
        });
    });

    document.body.addEventListener("click", async (e) => {
        const btn = e.target.closest("button");
        if (!btn) return;

        try {
            if (btn.dataset.copyUrl) {
                await navigator.clipboard.writeText(btn.dataset.copyUrl);
                showToast("Webhook URL copied");
            } else if (btn.dataset.toggleRelay) {
                const enabled = btn.dataset.nextEnabled === "true";
                await apiFetch(`/api/relays/${btn.dataset.toggleRelay}/status`, {
                    method: "PATCH",
                    body: JSON.stringify({ enabled })
                });
                showToast(`Relay ${enabled ? "enabled" : "disabled"}`);
                await refreshAll();
            } else if (btn.dataset.editRelay) {
                const relay = state.relayMap.get(btn.dataset.editRelay);
                if (relay) openRelayModal(relay);
            } else if (btn.dataset.deleteRelay) {
                if (!confirm(`Delete relay "${btn.dataset.relayName}" and its event history?`)) return;
                await apiFetch(`/api/relays/${btn.dataset.deleteRelay}`, { method: "DELETE" });
                showToast("Relay deleted");
                await refreshAll();
            } else if (btn.dataset.inspectEvent) {
                await inspectEvent(btn.dataset.inspectEvent);
            } else if (btn.dataset.replayEvent) {
                const replayed = await apiFetch(`/api/dlq/${btn.dataset.replayEvent}/replay`, { method: "POST" });
                showToast(`Queued replay event ${replayed.id}`);
                await refreshAll();
                await loadDlq();
            } else if (btn.dataset.deleteDlq) {
                if (!confirm("Permanently delete this dead-letter event?")) return;
                await apiFetch(`/api/dlq/${btn.dataset.deleteDlq}`, { method: "DELETE" });
                showToast("Dead-letter event deleted");
                await refreshAll();
                await loadDlq();
            }
        } catch (err) {
            showToast(err.message || "Action failed");
        }
    });
}

async function init() {
    bindGlobalEvents();
    bindSettingsEvents(refreshAll);
    bindRelayEvents(refreshAll);
    bindEventExplorerHandlers();
    bindDlqHandlers();
    bindAttemptLogHandlers();
    bindDemoHandlers(refreshAll);
    configureAutoRefresh();
    await loadHealth();
    if (!state.authHeader) {
        showAuthOverlay();
    } else {
        try {
            await loadSettings();
            await refreshAll();
        } catch (_) {
            // Handled by apiFetch auth modal
        }
    }
}

init();
