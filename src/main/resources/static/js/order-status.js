(function () {
    const contextPath = document.querySelector('meta[name="context-path"]')?.getAttribute('content') || '';
    const panel = document.querySelector('[data-order-id]');
    const orderId = panel?.getAttribute('data-order-id');
    if (!orderId) return;

    const statusBadge = document.getElementById('orderStatus');
    const pendingBox = document.getElementById('paymentPendingAction');
    const confirmedBox = document.getElementById('confirmedAction');
    const failedBox = document.getElementById('failedAction');
    let pollTimer = null;

    function showSection(status) {
        if (pendingBox) pendingBox.style.display = 'none';
        if (confirmedBox) confirmedBox.style.display = 'none';
        if (failedBox) failedBox.style.display = 'none';

        if (status === 'PENDING_PAYMENT' && pendingBox) {
            pendingBox.style.display = 'block';
        } else if (status === 'CONFIRMED' && confirmedBox) {
            confirmedBox.style.display = 'block';
        } else if ((status === 'PAYMENT_FAILED' || status === 'CANCELLED' || status === 'REFUNDED') && failedBox) {
            failedBox.style.display = 'block';
        }
    }

    function stopPolling() {
        if (pollTimer !== null) {
            clearInterval(pollTimer);
            pollTimer = null;
        }
    }

    async function fetchStatus() {
        try {
            const res = await fetch(contextPath + '/api/orders/' + encodeURIComponent(orderId));
            if (res.status === 404) {
                if (statusBadge) {
                    statusBadge.textContent = 'NOT_FOUND';
                    statusBadge.className = 'status-badge status-payment_failed';
                }
                stopPolling();
                return;
            }
            if (!res.ok) return;

            const order = await res.json();
            const status = order.status || 'PENDING_PAYMENT';
            if (statusBadge) {
                statusBadge.textContent = status;
                statusBadge.className = 'status-badge status-' + status.toLowerCase();
            }
            showSection(status);

            if (status !== 'PENDING_PAYMENT') {
                stopPolling();
            }
        } catch (err) {
            if (statusBadge && statusBadge.textContent === 'checking...') {
                statusBadge.textContent = 'RETRYING';
            }
        }
    }

    document.addEventListener('DOMContentLoaded', () => {
        fetchStatus();
        pollTimer = setInterval(fetchStatus, 2000);
    });
})();
