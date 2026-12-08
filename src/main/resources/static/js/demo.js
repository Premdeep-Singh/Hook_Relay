import { $, apiFetch, escapeHtml, showToast, state, statusBadge } from "./api.js";

let demoPollTimer = null;
let demoData = null;

export function stopDemoPolling() {
    if (demoPollTimer) {
        clearInterval(demoPollTimer);
        demoPollTimer = null;
    }
}

function renderDemoResults(demo, liveStatuses = new Map()) {
    const container = $("demoResultsContent");
    const replayBtn = $("replayDemoDlqBtn");
    const dlqLive = demo.dlqEventId ? liveStatuses.get(demo.dlqEventId) : null;

    if (demo.dlqEventId && dlqLive && dlqLive.status === "DEAD_LETTER" && !demo.replayedEventId) {
        replayBtn.classList.remove("hidden");
    } else {
        replayBtn.classList.add("hidden");
    }

    const summaryLine = `<p class="muted">Run <span class="mono">${escapeHtml(demo.runTag)}</span> · Input Port: <strong>${demo.inputPort}</strong> · Target Port: <strong>${demo.targetPort}</strong></p>`;

    const stepsHtml = demo.steps.map((step) => {
        const live = step.eventId ? liveStatuses.get(step.eventId) : null;
        const liveBadge = live
            ? `${statusBadge(live.status)} <span class="muted">Attempts: ${live.attemptCount}/${live.maxAttempts}</span>`
            : `<span class="badge badge-info">${escapeHtml(step.outcome)}</span>`;
        const inspectBtn = step.eventId
            ? `<button class="btn btn-secondary btn-sm" data-inspect-event="${escapeHtml(step.eventId)}">Inspect Event</button>`
            : "";
        const relayText = step.relayId
            ? `<span class="mono muted">Relay: ${escapeHtml(step.relayId)}</span>`
            : "";
        return `
            <div class="demo-step-card">
                <div class="demo-step-header">
                    <div>
                        <span class="badge badge-neutral">${escapeHtml(step.category)}</span>
                        <strong>${escapeHtml(step.title)}</strong>
                    </div>
                    <div>${liveBadge}</div>
                </div>
                <p class="muted" style="margin: 6px 0 4px;">${escapeHtml(step.detail)}</p>
                <div class="demo-step-meta">
                    ${relayText}
                    ${inspectBtn}
                </div>
            </div>
        `;
    }).join("");

    let replaySection = "";
    if (demo.replayedEventId) {
        const replayedLive = liveStatuses.get(demo.replayedEventId);
        const replayedBadge = replayedLive
            ? `${statusBadge(replayedLive.status)} <span class="muted">Attempts: ${replayedLive.attemptCount}/${replayedLive.maxAttempts}</span>`
            : statusBadge("PENDING");
        replaySection = `
            <div class="demo-step-card">
                <div class="demo-step-header">
                    <div>
                        <span class="badge badge-neutral">Manual DLQ Replay</span>
                        <strong>Replayed DLQ Event</strong>
                    </div>
                    <div>${replayedBadge}</div>
                </div>
                <p class="muted" style="margin: 6px 0 4px;">Created replay event with fresh retry budget referencing original DLQ event.</p>
                <div class="demo-step-meta">
                    <span class="mono muted">Event: ${escapeHtml(demo.replayedEventId)}</span>
                    <button class="btn btn-secondary btn-sm" data-inspect-event="${escapeHtml(demo.replayedEventId)}">Inspect Replayed Event</button>
                </div>
            </div>
        `;
    }

    container.innerHTML = summaryLine + stepsHtml + replaySection;
}

async function pollDemoStatuses(refreshAll) {
    if (!demoData) return;
    const ids = demoData.steps.map((s) => s.eventId).filter(Boolean);
    if (demoData.replayedEventId) ids.push(demoData.replayedEventId);
    if (!ids.length) return;

    const details = await Promise.all(
        ids.map((id) => apiFetch(`/api/events/${id}`).catch(() => null))
    );
    const liveMap = new Map();
    let allTerminal = true;
    for (const d of details) {
        if (!d) continue;
        liveMap.set(d.id, d);
        if (d.status !== "DELIVERED" && d.status !== "DEAD_LETTER") {
            allTerminal = false;
        }
    }
    renderDemoResults(demoData, liveMap);
    await refreshAll();
    if (allTerminal) {
        stopDemoPolling();
    }
}

export async function runLiveDemo(refreshAll) {
    stopDemoPolling();
    $("demoModal").classList.remove("hidden");
    $("replayDemoDlqBtn").classList.add("hidden");
    $("demoResultsContent").innerHTML = '<p class="muted">Configuring demo relays and sending real webhooks…</p>';

    const portVal = Number($("demoTargetPortInput").value || state.settings?.demoTargetPort || 8080);
    try {
        const demo = await apiFetch("/api/demo/run", {
            method: "POST",
            body: JSON.stringify({ targetPort: portVal })
        });
        demoData = demo;
        renderDemoResults(demo);
        await refreshAll();
        await pollDemoStatuses(refreshAll);
        demoPollTimer = setInterval(() => {
            pollDemoStatuses(refreshAll).catch(() => stopDemoPolling());
        }, 600);
    } catch (err) {
        $("demoResultsContent").innerHTML = `<p class="error-text">${escapeHtml(err.message)}</p>`;
    }
}

export function bindDemoHandlers(refreshAll) {
    $("demoTargetPortInput").addEventListener("input", () => {
        $("demoTargetPortInput").dataset.userEdited = "true";
    });
    $("runDemoBtn").addEventListener("click", () => runLiveDemo(refreshAll));
    $("rerunDemoBtn").addEventListener("click", () => runLiveDemo(refreshAll));

    const closeDemo = () => {
        stopDemoPolling();
        $("demoModal").classList.add("hidden");
    };
    $("closeDemoModalBtn").addEventListener("click", closeDemo);
    $("doneDemoModalBtn").addEventListener("click", closeDemo);

    $("replayDemoDlqBtn").addEventListener("click", async () => {
        if (!demoData || !demoData.dlqEventId) return;
        try {
            const replayed = await apiFetch(`/api/dlq/${demoData.dlqEventId}/replay`, { method: "POST" });
            demoData.replayedEventId = replayed.id;
            showToast(`Queued replay event ${replayed.id}`);
            stopDemoPolling();
            await pollDemoStatuses(refreshAll);
            demoPollTimer = setInterval(() => {
                pollDemoStatuses(refreshAll).catch(() => stopDemoPolling());
            }, 600);
        } catch (err) {
            showToast(err.message || "Replay failed");
        }
    });
}
