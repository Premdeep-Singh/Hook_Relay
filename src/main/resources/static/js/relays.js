import { $, apiFetch, buildIngestionUrl, escapeHtml, showToast, state } from "./api.js";

export async function loadRelays() {
    const relays = await apiFetch("/api/relays");
    state.relays = relays;
    state.relayMap = new Map(relays.map((r) => [r.id, r]));
    renderRelaysTable(relays);
    populateRelayDropdowns(relays);
}

export function populateRelayDropdowns(relays) {
    const selectors = [$("eventFilterRelay"), $("dlqFilterRelay"), $("attemptFilterRelay")];
    for (const select of selectors) {
        if (!select) continue;
        const current = select.value;
        select.innerHTML = '<option value="">All Relays</option>';
        for (const r of relays) {
            const opt = document.createElement("option");
            opt.value = r.id;
            opt.textContent = r.name;
            select.appendChild(opt);
        }
        select.value = current;
    }
}

export function renderRelaysTable(relays) {
    const tbody = $("relaysTableBody");
    if (!relays.length) {
        tbody.innerHTML = '<tr><td colspan="6" class="empty-cell">No relays configured yet.</td></tr>';
        return;
    }

    tbody.innerHTML = relays.map((r) => {
        const fullEndpoint = buildIngestionUrl(r.ingestionPath);
        const statusHtml = r.enabled
            ? '<span class="badge badge-success">Enabled</span>'
            : '<span class="badge badge-neutral">Disabled</span>';
        const toggleLabel = r.enabled ? "Disable" : "Enable";
        const sigTag = r.signatureVerificationEnabled
            ? `<div class="muted">HMAC: ${escapeHtml(r.signatureHeader)}</div>`
            : "";
        return `
            <tr>
                <td>
                    <strong>${escapeHtml(r.name)}</strong>
                    <div class="mono muted">${escapeHtml(r.id)}</div>
                </td>
                <td>${statusHtml}</td>
                <td class="mono">${escapeHtml(r.destinationUrl)}</td>
                <td>
                    <div class="mono">${escapeHtml(fullEndpoint)}</div>
                    <button class="btn btn-ghost btn-sm" data-copy-url="${escapeHtml(fullEndpoint)}">Copy URL</button>
                </td>
                <td>
                    <div>Max attempts: <strong>${r.maxAttempts}</strong></div>
                    <div class="muted">Delay: ${r.initialRetryDelay}ms → ${r.maxRetryDelay}ms</div>
                    <div class="muted">Retention: ${r.retentionDuration}s</div>
                    ${sigTag}
                </td>
                <td>
                    <div class="action-group">
                        <button class="btn btn-secondary btn-sm" data-toggle-relay="${escapeHtml(r.id)}" data-next-enabled="${!r.enabled}">${toggleLabel}</button>
                        <button class="btn btn-secondary btn-sm" data-edit-relay="${escapeHtml(r.id)}">Edit</button>
                        <button class="btn btn-danger btn-sm" data-delete-relay="${escapeHtml(r.id)}" data-relay-name="${escapeHtml(r.name)}">Delete</button>
                    </div>
                </td>
            </tr>
        `;
    }).join("");
}

function syncPortHelperFromUrl() {
    const urlStr = $("relayDestinationUrl").value.trim();
    try {
        const parsed = new URL(urlStr);
        $("relayDestPort").value = parsed.port || (parsed.protocol === "https:" ? "443" : "80");
    } catch (_) {
        // Ignore partial URLs while typing
    }
}

function applyPortHelperToUrl() {
    const portVal = Number($("relayDestPort").value);
    if (!Number.isInteger(portVal) || portVal < 1 || portVal > 65535) return;
    const urlStr = $("relayDestinationUrl").value.trim();
    try {
        const parsed = new URL(urlStr);
        parsed.port = String(portVal);
        $("relayDestinationUrl").value = parsed.toString();
    } catch (_) {
        // Ignore if destination URL is not yet valid
    }
}

export function openRelayModal(relay = null) {
    $("relayFormError").classList.add("hidden");
    const defaults = state.settings || {};
    if (relay) {
        $("relayModalTitle").textContent = "Edit Relay";
        $("relayFormId").value = relay.id;
        $("relayName").value = relay.name;
        $("relayDestinationUrl").value = relay.destinationUrl;
        syncPortHelperFromUrl();
        $("relayMaxAttempts").value = relay.maxAttempts;
        $("relayInitialDelay").value = relay.initialRetryDelay;
        $("relayMaxDelay").value = relay.maxRetryDelay;
        $("relayRetention").value = relay.retentionDuration;
        $("relayEnabled").checked = relay.enabled;
        $("relaySecret").value = "";
        $("relaySignatureHeader").value = relay.signatureHeader || "";
        $("relaySignatureSecret").value = "";
        $("relaySignatureSecret").placeholder = relay.signatureVerificationEnabled
            ? "Leave blank to keep existing HMAC secret"
            : "Optional HMAC-SHA256 shared secret";
        $("relayRotateSecret").checked = false;
        $("rotateSecretWrap").classList.remove("hidden");
        $("relayDisableSignature").checked = false;
        $("disableSignatureWrap").classList.toggle("hidden", !relay.signatureVerificationEnabled);
        $("relayEndpointPreview").textContent = buildIngestionUrl(relay.ingestionPath);
    } else {
        $("relayModalTitle").textContent = "Create Relay";
        $("relayForm").reset();
        $("relayFormId").value = "";
        $("relayMaxAttempts").value = defaults.defaultMaxAttempts ?? 5;
        $("relayInitialDelay").value = defaults.defaultInitialRetryDelayMs ?? 10000;
        $("relayMaxDelay").value = defaults.defaultMaxRetryDelayMs ?? 1800000;
        $("relayRetention").value = defaults.defaultRetentionSeconds ?? 86400;
        $("relayEnabled").checked = true;
        $("relayDestPort").value = "";
        $("relaySignatureSecret").placeholder = "Optional HMAC-SHA256 shared secret";
        $("rotateSecretWrap").classList.add("hidden");
        $("disableSignatureWrap").classList.add("hidden");
        $("relayEndpointPreview").textContent = buildIngestionUrl("/hook/{generated-id}");
    }
    $("relayModal").classList.remove("hidden");
}

export function bindRelayEvents(refreshAll) {
    $("openCreateRelayBtn").addEventListener("click", () => openRelayModal(null));
    $("closeRelayModalBtn").addEventListener("click", () => $("relayModal").classList.add("hidden"));
    $("cancelRelayModalBtn").addEventListener("click", () => $("relayModal").classList.add("hidden"));
    $("relayDestinationUrl").addEventListener("input", syncPortHelperFromUrl);
    $("relayDestPort").addEventListener("input", applyPortHelperToUrl);

    $("copySecretBtn").addEventListener("click", async () => {
        try {
            await navigator.clipboard.writeText($("secretBannerValue").textContent);
            showToast("Relay secret copied to clipboard");
        } catch (_) {
            showToast("Clipboard permission denied");
        }
    });
    $("dismissSecretBtn").addEventListener("click", () => $("secretBanner").classList.add("hidden"));

    $("relayForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = $("relayFormError");
        errEl.classList.add("hidden");
        const id = $("relayFormId").value;
        const body = {
            name: $("relayName").value.trim(),
            destinationUrl: $("relayDestinationUrl").value.trim(),
            enabled: $("relayEnabled").checked,
            maxAttempts: Number($("relayMaxAttempts").value),
            initialRetryDelay: Number($("relayInitialDelay").value),
            maxRetryDelay: Number($("relayMaxDelay").value),
            retentionDuration: Number($("relayRetention").value)
        };
        const secretVal = $("relaySecret").value.trim();
        if (secretVal) body.secret = secretVal;
        const sigHeader = $("relaySignatureHeader").value.trim();
        const sigSecret = $("relaySignatureSecret").value.trim();
        if (id) {
            body.rotateSecret = $("relayRotateSecret").checked;
            if ($("relayDisableSignature").checked) {
                body.signatureHeader = "";
                body.signatureSecret = "";
            } else if (sigSecret) {
                body.signatureHeader = sigHeader || null;
                body.signatureSecret = sigSecret;
            }
        } else if (sigSecret) {
            body.signatureHeader = sigHeader || null;
            body.signatureSecret = sigSecret;
        }

        try {
            const saved = id
                ? await apiFetch(`/api/relays/${id}`, { method: "PUT", body: JSON.stringify(body) })
                : await apiFetch("/api/relays", { method: "POST", body: JSON.stringify(body) });
            $("relayModal").classList.add("hidden");
            if (saved.secret) {
                $("secretBannerValue").textContent = saved.secret;
                $("secretBanner").classList.remove("hidden");
            }
            showToast(id ? "Relay updated" : "Relay created");
            await refreshAll();
        } catch (err) {
            errEl.textContent = err.message;
            errEl.classList.remove("hidden");
        }
    });
}
