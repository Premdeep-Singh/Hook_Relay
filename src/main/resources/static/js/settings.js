import { $, apiFetch, state, showToast } from "./api.js";

export async function loadSettings() {
    const s = await apiFetch("/api/settings");
    state.settings = s;
    $("settingInputPort").value = s.inputPort;
    $("settingDemoTargetPort").value = s.demoTargetPort;
    $("settingDefaultMaxAttempts").value = s.defaultMaxAttempts;
    $("settingDefaultInitialDelay").value = s.defaultInitialRetryDelayMs;
    $("settingDefaultMaxDelay").value = s.defaultMaxRetryDelayMs;
    $("settingDefaultRetention").value = s.defaultRetentionSeconds;

    const activeInputBadge = $("activeInputPortBadge");
    if (activeInputBadge) {
        activeInputBadge.textContent = `Input Port: ${s.inputPort}`;
    }
    const demoPortInput = $("demoTargetPortInput");
    if (demoPortInput && !demoPortInput.dataset.userEdited) {
        demoPortInput.value = s.demoTargetPort;
    }
    return s;
}

export function bindSettingsEvents(onSettingsSaved) {
    $("settingsForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = $("settingsFormError");
        errEl.classList.add("hidden");

        const payload = {
            inputPort: Number($("settingInputPort").value),
            demoTargetPort: Number($("settingDemoTargetPort").value),
            defaultMaxAttempts: Number($("settingDefaultMaxAttempts").value),
            defaultInitialRetryDelayMs: Number($("settingDefaultInitialDelay").value),
            defaultMaxRetryDelayMs: Number($("settingDefaultMaxDelay").value),
            defaultRetentionSeconds: Number($("settingDefaultRetention").value)
        };

        try {
            state.settings = await apiFetch("/api/settings", {
                method: "PUT",
                body: JSON.stringify(payload)
            });
            $("activeInputPortBadge").textContent = `Input Port: ${state.settings.inputPort}`;
            const demoPortInput = $("demoTargetPortInput");
            if (demoPortInput) {
                demoPortInput.value = state.settings.demoTargetPort;
                delete demoPortInput.dataset.userEdited;
            }
            showToast("Runtime UI settings saved");
            if (onSettingsSaved) {
                await onSettingsSaved();
            }
        } catch (err) {
            errEl.textContent = err.message;
            errEl.classList.remove("hidden");
        }
    });
}
