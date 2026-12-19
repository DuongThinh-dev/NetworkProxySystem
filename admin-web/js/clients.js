(async function () {
    const user = await requireAuth();
    if (!user) {
        return;
    }

    initLayout("clients", "Clients", "Tổng hợp lưu lượng theo IP, thiết bị và MAC");

    const state = {
        page: 0,
        size: 25,
        q: ""
    };

    const table = document.getElementById("clients-table");
    const pagination = document.getElementById("clients-pagination");
    const searchInput = document.getElementById("client-search");

    const initialQuery = new URLSearchParams(window.location.search).get("q");
    if (initialQuery) {
        searchInput.value = initialQuery;
        state.q = initialQuery;
    }

    document.getElementById("client-filters")?.addEventListener("submit", (event) => {
        event.preventDefault();
        state.q = searchInput.value.trim();
        state.page = 0;
        load();
    });

    document.getElementById("reset-client-filters")?.addEventListener("click", () => {
        searchInput.value = "";
        state.q = "";
        state.page = 0;
        load();
    });

    searchInput?.addEventListener("input", debounce(() => {
        state.q = searchInput.value.trim();
        state.page = 0;
        load();
    }));

    function renderTable(data) {
        if (!data.content.length) {
            table.innerHTML = emptyState(
                "Chưa có client nào",
                "Dữ liệu sẽ xuất hiện sau khi proxy ghi nhận kết nối.",
                "◉"
            );
            return;
        }

        table.innerHTML = `
            <table>
                <thead>
                    <tr>
                        <th>Client IP</th>
                        <th>Thiết bị</th>
                        <th>Địa chỉ MAC</th>
                        <th>Tổng request</th>
                        <th>ALLOW</th>
                        <th>BLOCK</th>
                        <th>ERROR</th>
                        <th>Tỉ lệ block</th>
                        <th>Lần cuối</th>
                        <th></th>
                    </tr>
                </thead>
                <tbody>
                    ${data.content.map((client) => `
                        <tr>
                            <td class="mono"><strong>${escapeHtml(client.clientIp || "—")}</strong></td>
                            <td class="cell-target" title="${escapeHtml(client.manualAlias ? "Tên do quản trị viên đặt" : (client.deviceName || ""))}">
                                ${escapeHtml(client.deviceName || "—")}
                                ${client.manualAlias ? '<span class="badge badge--info">Thủ công</span>' : ""}
                            </td>
                            <td class="mono">${escapeHtml(client.macAddress || "—")}</td>
                            <td>${formatNumber(client.totalRequests)}</td>
                            <td><span class="text-success">${formatNumber(client.allowed)}</span></td>
                            <td><span class="text-danger">${formatNumber(client.blocked)}</span></td>
                            <td>${formatNumber(client.errors)}</td>
                            <td>${formatPercent(client.blocked, client.totalRequests)}</td>
                            <td>${formatDateTime(client.lastSeen)}</td>
                            <td>
                                <div class="cell-actions">
                                    <button class="btn btn-secondary btn-sm" type="button"
                                            data-rename="${escapeHtml(client.clientIp || "")}">
                                        ${client.manualAlias ? "Sửa tên" : "Đặt tên"}
                                    </button>
                                    <a class="btn btn-secondary btn-sm"
                                       href="connection-logs.html?clientIp=${encodeURIComponent(client.clientIp || "")}">
                                        Xem log
                                    </a>
                                </div>
                            </td>
                        </tr>
                    `).join("")}
                </tbody>
            </table>
        `;

        table.querySelectorAll("[data-rename]").forEach((button) => {
            button.addEventListener("click", () => {
                const client = data.content.find((item) => item.clientIp === button.dataset.rename);
                if (client) {
                    openRenameModal(client);
                }
            });
        });
    }

    function openRenameModal(client) {
        const root = document.getElementById("modal-root");
        const hasManualAlias = Boolean(client.manualAlias);
        const currentAutoName = client.deviceName && !hasManualAlias
            ? `Tên tự động hiện tại: ${escapeHtml(client.deviceName)}. `
            : "";
        root.innerHTML = `
            <div class="modal-backdrop">
                <div class="modal" role="dialog" aria-modal="true" aria-labelledby="client-alias-title">
                    <div class="modal-header">
                        <div>
                            <h2 id="client-alias-title">Đặt tên thiết bị</h2>
                            <p>Đặt tên dễ nhớ cho <span class="mono">${escapeHtml(client.clientIp)}</span>. Tên này áp dụng cho cả log cũ và log mới của thiết bị.</p>
                        </div>
                        <button class="icon-btn" type="button" data-close aria-label="Đóng">×</button>
                    </div>
                    <form class="modal-body" id="client-alias-form">
                        <label class="field">
                            <span>Tên thiết bị</span>
                            <input class="input" id="client-alias-input" maxlength="128"
                                   autocomplete="off" placeholder="Ví dụ: Điện thoại của tôi"
                                   value="${escapeHtml(client.manualAlias || "")}">
                        </label>
                        <p class="form-hint">
                            ${currentAutoName}Tên tự động chỉ hiển thị khi thiết bị công bố hostname hoặc model trong traffic.
                        </p>
                        <div class="form-error" id="client-alias-error"></div>
                        <div class="modal-footer">
                            ${hasManualAlias ? '<button class="btn btn-ghost" type="button" id="client-alias-clear">Xóa tên thủ công</button>' : ""}
                            <button class="btn btn-ghost" type="button" data-close>Hủy</button>
                            <button class="btn btn-primary" type="submit" id="client-alias-submit">Lưu tên</button>
                        </div>
                    </form>
                </div>
            </div>
        `;

        const input = document.getElementById("client-alias-input");
        const error = document.getElementById("client-alias-error");
        const submit = document.getElementById("client-alias-submit");
        input?.focus();

        document.getElementById("client-alias-form")?.addEventListener("submit", async (event) => {
            event.preventDefault();
            error.textContent = "";
            const displayName = input.value.trim();
            if (!displayName) {
                error.textContent = "Tên thiết bị không được để trống.";
                return;
            }
            submit.disabled = true;
            submit.textContent = "Đang lưu...";
            try {
                await API.put(`/api/clients/${encodeURIComponent(client.clientIp)}/alias`, { displayName });
                showToast(`Đã đặt tên cho thiết bị ${client.clientIp}.`, "success");
                closeModal();
                await load();
            } catch (exception) {
                error.textContent = exception.message;
            } finally {
                submit.disabled = false;
                submit.textContent = "Lưu tên";
            }
        });

        document.getElementById("client-alias-clear")?.addEventListener("click", async () => {
            if (!window.confirm(`Xóa tên thủ công của thiết bị ${client.clientIp}?`)) {
                return;
            }
            error.textContent = "";
            try {
                await API.delete(`/api/clients/${encodeURIComponent(client.clientIp)}/alias`);
                showToast("Đã xóa tên thủ công. Thiết bị quay lại dùng tên tự động.", "success");
                closeModal();
                await load();
            } catch (exception) {
                error.textContent = exception.message;
            }
        });
    }

    async function load() {
        table.innerHTML = '<div class="table-empty">Đang tải danh sách client...</div>';
        try {
            const data = await API.get(`/api/clients${queryString({
                page: state.page,
                size: state.size,
                q: state.q
            })}`);
            renderTable(data);
            renderPagination(pagination, data, (page) => {
                state.page = page;
                load();
            });
        } catch (error) {
            table.innerHTML = emptyState("Không tải được client", error.message, "!");
            pagination.innerHTML = "";
            showToast(error.message, "error");
        }
    }

    await load();
})();
