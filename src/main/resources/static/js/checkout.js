(function () {
    const contextPath = document.querySelector('meta[name="context-path"]')?.getAttribute('content') || '';
    const container = document.querySelector('[data-show-id]');
    const showId = container?.getAttribute('data-show-id');
    if (!showId) return;

    const unitPriceEl = document.getElementById('unitPriceValue');
    const defaultPrice = parseFloat(unitPriceEl?.getAttribute('data-price') || '50.00');
    const selectedSeats = new Set();
    let seatMap = new Map();
    let currentPrice = Number.isFinite(defaultPrice) ? defaultPrice : 50.0;

    function showToast(message, isError = false) {
        const toast = document.getElementById('seatNoticeToast');
        if (!toast) return;
        toast.textContent = message;
        toast.className = 'seat-toast ' + (isError ? 'seat-toast-error' : 'seat-toast-info');
        toast.style.display = 'block';
        clearTimeout(showToast._timer);
        showToast._timer = setTimeout(() => {
            toast.style.display = 'none';
        }, 3500);
    }

    function updateAuthPanels() {
        const token = localStorage.getItem('ft_token');
        const loggedOutPanel = document.getElementById('loggedOutPanel');
        const loggedInPanel = document.getElementById('loggedInPanel');
        if (!loggedOutPanel || !loggedInPanel) return;
        if (token) {
            loggedOutPanel.style.display = 'none';
            loggedInPanel.style.display = 'block';
        } else {
            loggedOutPanel.style.display = 'block';
            loggedInPanel.style.display = 'none';
        }
    }

    function updateSummary() {
        const pillsEl = document.getElementById('selectedSeatsPills');
        const countEl = document.getElementById('selectedCountDisplay');
        const totalEl = document.getElementById('breakdownTotal');
        const buyBtn = document.getElementById('buyNowBtn');

        const codes = Array.from(selectedSeats).sort();
        if (countEl) countEl.textContent = String(codes.length);

        const total = codes.reduce((sum, code) => {
            const seat = seatMap.get(code);
            return sum + (seat && Number.isFinite(Number(seat.price)) ? Number(seat.price) : currentPrice);
        }, 0);
        if (totalEl) totalEl.textContent = '$' + total.toFixed(2);

        if (pillsEl) {
            if (codes.length === 0) {
                pillsEl.innerHTML = '<span class="no-seats-hint">Click seats in the matrix to select</span>';
            } else {
                pillsEl.innerHTML = codes
                    .map(code => '<span class="seat-badge-pill">' + escapeSeat(code) + '</span>')
                    .join('');
            }
        }

        if (buyBtn) {
            buyBtn.disabled = codes.length === 0;
            buyBtn.textContent = codes.length === 0
                ? 'Select Seats to Continue'
                : 'Reserve ' + codes.length + ' Seat' + (codes.length === 1 ? '' : 's') + ' ($' + total.toFixed(2) + ')';
        }
    }

    function escapeSeat(value) {
        return String(value || '')
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#039;');
    }

    function toggleSeat(code) {
        const seat = seatMap.get(code);
        if (!seat || seat.status === 'BOOKED') return;

        if (selectedSeats.has(code)) {
            selectedSeats.delete(code);
        } else {
            selectedSeats.add(code);
        }

        const btn = document.querySelector('[data-seat-code="' + code + '"]');
        if (btn) {
            btn.classList.toggle('seat-selected', selectedSeats.has(code));
            btn.setAttribute('aria-pressed', String(selectedSeats.has(code)));
        }
        updateSummary();
    }

    function renderSeatMatrix(matrix) {
        const grid = document.getElementById('seatMatrixGrid');
        if (!grid) return;

        currentPrice = Number.isFinite(Number(matrix.price)) ? Number(matrix.price) : currentPrice;
        seatMap = new Map();
        const seatsByRow = new Map();

        (matrix.seats || []).forEach(seat => {
            seatMap.set(seat.code, seat);
            if (!seatsByRow.has(seat.row)) {
                seatsByRow.set(seat.row, []);
            }
            seatsByRow.get(seat.row).push(seat);
            if (seat.status === 'BOOKED' && selectedSeats.has(seat.code)) {
                selectedSeats.delete(seat.code);
            }
        });

        grid.innerHTML = '';
        (matrix.rows || []).forEach(rowLabel => {
            const rowSeats = seatsByRow.get(rowLabel) || [];
            if (rowSeats.length === 0) return;

            const rowEl = document.createElement('div');
            rowEl.className = 'seat-row';

            const labelEl = document.createElement('span');
            labelEl.className = 'seat-row-label';
            labelEl.textContent = rowLabel;
            rowEl.appendChild(labelEl);

            const seatsWrap = document.createElement('div');
            seatsWrap.className = 'seat-row-seats';

            rowSeats.forEach(seat => {
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.className = 'seat-btn ' + (seat.status === 'BOOKED' ? 'seat-booked' : 'seat-available');
                if (selectedSeats.has(seat.code)) {
                    btn.classList.add('seat-selected');
                }
                btn.dataset.seatCode = seat.code;
                btn.textContent = String(seat.number);
                btn.title = seat.code + ' - ' + seat.status;
                btn.disabled = seat.status === 'BOOKED';
                btn.setAttribute('aria-pressed', String(selectedSeats.has(seat.code)));
                if (seat.status !== 'BOOKED') {
                    btn.addEventListener('click', () => toggleSeat(seat.code));
                }
                seatsWrap.appendChild(btn);
            });

            rowEl.appendChild(seatsWrap);
            grid.appendChild(rowEl);
        });

        updateSummary();
    }

    async function loadSeatMatrix() {
        const grid = document.getElementById('seatMatrixGrid');
        if (!grid) return;

        try {
            const res = await fetch(contextPath + '/api/shows/' + encodeURIComponent(showId) + '/seats');
            const data = await res.json().catch(() => ({}));
            if (!res.ok) {
                grid.innerHTML = '<div class="matrix-empty">' +
                    escapeSeat(data.message || 'Seat availability is currently unavailable.') +
                    '</div>';
                return;
            }
            renderSeatMatrix(data);
        } catch (err) {
            grid.innerHTML = '<div class="matrix-empty">Failed to load seat availability: ' +
                escapeSeat(err.message) + '</div>';
        }
    }

    window.clearSeatSelection = function () {
        selectedSeats.clear();
        document.querySelectorAll('.seat-btn.seat-selected').forEach(btn => {
            btn.classList.remove('seat-selected');
            btn.setAttribute('aria-pressed', 'false');
        });
        updateSummary();
    };

    window.quickSelect = function (count) {
        window.clearSeatSelection();
        const available = Array.from(seatMap.values()).filter(s => s.status === 'AVAILABLE');
        if (available.length < count) {
            showToast('Only ' + available.length + ' seat(s) currently available.', true);
            return;
        }
        for (let i = 0; i < count; i++) {
            toggleSeat(available[i].code);
        }
        showToast('Selected ' + count + ' available seat' + (count === 1 ? '' : 's') + '.');
    };

    async function handleBuyNow() {
        const token = localStorage.getItem('ft_token');
        const msgEl = document.getElementById('purchaseMessage');
        const buyBtn = document.getElementById('buyNowBtn');

        if (!token) {
            window.location.href = contextPath + '/login?redirect=' + encodeURIComponent(window.location.pathname);
            return;
        }

        const seatCodes = Array.from(selectedSeats).sort();
        if (seatCodes.length === 0) {
            showToast('Please select at least one seat.', true);
            return;
        }

        if (msgEl) {
            msgEl.textContent = '';
            msgEl.className = 'message';
        }
        if (buyBtn) {
            buyBtn.disabled = true;
            buyBtn.textContent = 'Reserving seats...';
        }

        try {
            const res = await fetch(contextPath + '/api/orders', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Authorization': 'Bearer ' + token
                },
                body: JSON.stringify({
                    showId: showId,
                    seatQuantity: seatCodes.length,
                    seatCodes: seatCodes
                })
            });

            const data = await res.json().catch(() => ({}));
            if (res.status === 201 && data.id) {
                window.location.href = contextPath + '/orders/' + encodeURIComponent(data.id) + '/payment';
                return;
            }

            if (res.status === 401) {
                window.location.href = contextPath + '/login?redirect=' + encodeURIComponent(window.location.pathname);
                return;
            }

            const errorMsg = data.message || ('Reservation failed (HTTP ' + res.status + ').');
            if (msgEl) {
                msgEl.textContent = errorMsg;
                msgEl.className = 'message error';
            }
            showToast(errorMsg, true);
            await loadSeatMatrix();
        } catch (err) {
            const errorMsg = 'Network error: ' + err.message;
            if (msgEl) {
                msgEl.textContent = errorMsg;
                msgEl.className = 'message error';
            }
            showToast(errorMsg, true);
        } finally {
            updateSummary();
        }
    }

    document.addEventListener('DOMContentLoaded', () => {
        updateAuthPanels();
        updateSummary();
        loadSeatMatrix();
        const buyBtn = document.getElementById('buyNowBtn');
        if (buyBtn) {
            buyBtn.addEventListener('click', handleBuyNow);
        }
    });
})();
