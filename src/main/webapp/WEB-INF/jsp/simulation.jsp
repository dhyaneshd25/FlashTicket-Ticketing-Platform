<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="common/header.jsp" %>

<div class="simulation-dashboard">
    <!-- Hero Header -->
    <div class="dashboard-header">
        <div>
            <div class="flex-align-gap">
                <h1>System Traffic Simulation</h1>
                <span class="badge-role role-badge-admin" id="simRoleBadge">ADMIN CONSOLE</span>
            </div>
            <p class="subtitle">
                Interactive administrator console to test high-demand ticket drops, inspect active seat holds,
                review order events, and verify <strong>zero overselling</strong>.
            </p>
        </div>
        <div class="header-actions" style="display: flex; gap: 10px; align-items: center; flex-wrap: wrap;">
            <a href="${pageContext.request.contextPath}/admin" class="btn btn-outline btn-sm" id="adminBackBtn">⚙️ Admin Control Panel</a>
            <button class="btn btn-outline btn-sm" onclick="fetchTelemetry(); loadLiveRedisKeys(); loadLiveOutbox();">🔄 Refresh System State</button>
        </div>
    </div>

    <!-- Live Telemetry Status Bar -->
    <div class="stats-grid simulation-stats" id="telemetryGrid">
        <div class="stat-card">
            <span class="stat-label">1. Seat Reservation Guard</span>
            <span class="stat-value text-green" id="telemetryRedis">ONLINE</span>
            <small class="meta-sub" id="telemetryPing">Live availability check</small>
        </div>
        <div class="stat-card">
            <span class="stat-label">2. Order Events</span>
            <span class="stat-value" id="telemetryOutbox">...</span>
            <small class="meta-sub" id="telemetryOutboxPending">0 pending / all dispatched</small>
        </div>
        <div class="stat-card">
            <span class="stat-label">3. Fulfillment Queue</span>
            <span class="stat-value text-orange" id="telemetryKafka">ACTIVE</span>
            <small class="meta-sub">Background order processing</small>
        </div>
        <div class="stat-card">
            <span class="stat-label">4. Total Orders</span>
            <span class="stat-value stat-revenue" id="telemetryOrders">...</span>
            <small class="meta-sub">Recorded in system</small>
        </div>
    </div>

    <!-- Interactive Architecture Flowchart -->
    <div class="pipeline-card">
        <div class="pipeline-header-flex">
            <div>
                <h2>Booking Pipeline Trace</h2>
                <p class="subtitle">Run a simulated purchase to watch each booking stage execute in real time.</p>
            </div>
            <div style="display: flex; gap: 10px; flex-wrap: wrap;">
                <button id="runLiveTraceBtn" class="btn btn-primary btn-lg" onclick="triggerAnimatedTrace()">
                    Run Full Trace
                </button>
                <button class="btn btn-outline btn-lg" onclick="runRedisDemo()" style="border-color: var(--color-orange-primary); color: var(--text-orange);">
                    Test Seat Hold Burst
                </button>
                <button class="btn btn-outline btn-lg" onclick="runKafkaDemo()" style="border-color: var(--color-green-primary); color: var(--color-green-light);">
                    Test Order Queue
                </button>
            </div>
        </div>

        <!-- 5-Node Interactive Visual Pipeline -->
        <div class="pipeline-diagram" id="pipelineDiagram">
            <!-- Node 1: Client Ingress -->
            <div class="pipe-node" id="node-1">
                <div class="pipe-step-num">Step 1</div>
                <div class="pipe-icon">🌐</div>
                <div class="pipe-title">Buyer Request</div>
                <div class="pipe-tech">Checkout Submission</div>
                <div class="pipe-detail">Request Rate Guard</div>
                <div class="pipe-metric" id="metric-1">-</div>
            </div>

            <div class="pipe-arrow" id="arrow-1">&rarr;</div>

            <!-- Node 2: Seat Hold -->
            <div class="pipe-node" id="node-2">
                <div class="pipe-step-num">Step 2</div>
                <div class="pipe-icon">🎟️</div>
                <div class="pipe-title">Seat Hold Gate</div>
                <div class="pipe-tech">Live Inventory Guard</div>
                <div class="pipe-detail">Prevents Double Booking</div>
                <div class="pipe-metric" id="metric-2">-</div>
            </div>

            <div class="pipe-arrow" id="arrow-2">&rarr;</div>

            <!-- Node 3: Order Recording -->
            <div class="pipe-node" id="node-3">
                <div class="pipe-step-num">Step 3</div>
                <div class="pipe-icon">🗄️</div>
                <div class="pipe-title">Order Record</div>
                <div class="pipe-tech">Atomic Save</div>
                <div class="pipe-detail">Order + Pending Event</div>
                <div class="pipe-metric" id="metric-3">-</div>
            </div>

            <div class="pipe-arrow" id="arrow-3">&rarr;</div>

            <!-- Node 4: Event Queue -->
            <div class="pipe-node" id="node-4">
                <div class="pipe-step-num">Step 4</div>
                <div class="pipe-icon">📨</div>
                <div class="pipe-title">Order Queue</div>
                <div class="pipe-tech">Async Event Dispatch</div>
                <div class="pipe-detail">Ordered by Show</div>
                <div class="pipe-metric" id="metric-4">-</div>
            </div>

            <div class="pipe-arrow" id="arrow-4">&rarr;</div>

            <!-- Node 5: Fulfillment -->
            <div class="pipe-node" id="node-5">
                <div class="pipe-step-num">Step 5</div>
                <div class="pipe-icon">👥</div>
                <div class="pipe-title">Fulfillment</div>
                <div class="pipe-tech">Background Workers</div>
                <div class="pipe-detail">Seats &middot; Payment &middot; Notices</div>
                <div class="pipe-metric" id="metric-5">-</div>
            </div>
        </div>

        <!-- Live Step Details Box (Appears after simulation run) -->
        <div id="liveStepDetailsBox" class="live-step-details" style="display: none;">
            <div class="details-top-bar">
                <span class="active-step-badge" id="activeStepBadge">Step 1: Client Ingress</span>
                <span class="step-timing" id="activeStepTiming">Latency: 0 µs</span>
            </div>
            <p id="activeStepDescription" class="step-desc-text"></p>
            <div class="resource-code-box">
                <span class="resource-label">Component Resource:</span>
                <code id="activeStepResource">filter:rate-limit</code>
            </div>
        </div>

        <!-- Live Kafka Message JSON Payload Box -->
        <div id="kafkaPayloadCard" class="kafka-payload-card" style="display: none;">
            <div class="payload-header">
                <span>Sample Event Payload (<code id="kafkaTopicName">orders</code>):</span>
                <span class="badge-role role-badge-admin">JSON</span>
            </div>
            <pre class="json-code-block" id="kafkaPayloadJson"></pre>
        </div>
    </div>

    <!-- Simulator Navigation Tabs -->
    <div class="admin-tabs simulation-tabs">
        <button class="tab-btn active" onclick="switchSimTab('burstTab', this)">Burst Stress Test</button>
        <button class="tab-btn" onclick="switchSimTab('outboxTab', this)">Order Events Log</button>
        <button class="tab-btn" onclick="switchSimTab('redisTab', this)">Active Seat Holds</button>
        <button class="tab-btn" onclick="switchSimTab('kafkaTab', this)">Queue Channels</button>
    </div>

    <!-- TAB 1: Concurrency Burst Test (Why Redis?) -->
    <div id="burstTab" class="tab-content active">
        <div class="sim-grid-layout">
            <!-- Controls -->
            <div class="sim-control-card">
                <h3>High-Throughput Burst Stress Test</h3>
                <p class="text-muted">Simulate 50 to 200 concurrent buyers hitting "Buy Now" at the exact same millisecond against a limited pool of tickets.</p>

                <div class="form-group">
                    <label for="burstUsers">Simultaneous Buyer Threads:</label>
                    <select id="burstUsers" class="form-control">
                        <option value="25">25 Concurrent Buyers</option>
                        <option value="50" selected>50 Concurrent Buyers</option>
                        <option value="100">100 Concurrent Buyers</option>
                        <option value="200">200 Concurrent Buyers</option>
                    </select>
                </div>

                <div class="form-group">
                    <label for="burstSeats">Available Flash Tickets:</label>
                    <select id="burstSeats" class="form-control">
                        <option value="5">5 Tickets Available</option>
                        <option value="10" selected>10 Tickets Available</option>
                        <option value="20">20 Tickets Available</option>
                    </select>
                </div>

                <button id="runBurstBtn" class="btn btn-primary btn-block btn-lg" onclick="triggerBurstSimulation()">
                    🚀 Launch Flash Sale Burst Simulation
                </button>

                <div class="sim-explainer-box">
                    <h4>What This Test Verifies:</h4>
                    <ul>
                        <li><strong>Exact Quota Enforcement:</strong> Simultaneous buyers compete for a fixed seat pool with zero overselling.</li>
                        <li><strong>Fast Rejection:</strong> Requests beyond capacity are declined immediately without overloading storage.</li>
                        <li><strong>Seat Exclusivity:</strong> Locking ensures two buyers never claim the same seat number.</li>
                    </ul>
                </div>
            </div>

            <!-- Results & Real-time Logs -->
            <div class="sim-results-card">
                <h3>Live Concurrency Telemetry</h3>

                <div id="burstResultsEmpty" class="empty-state-box">
                    <div class="empty-icon">📊</div>
                    <p>Click "Launch Flash Sale Burst Simulation" to simulate simultaneous buyers.</p>
                </div>

                <div id="burstResultsActive" style="display: none;">
                    <div class="burst-metrics-row">
                        <div class="metric-pill">
                            <span class="m-label">Concurrent Buyers</span>
                            <span class="m-val" id="bmRequests">50</span>
                        </div>
                        <div class="metric-pill">
                            <span class="m-label">Execution Time</span>
                            <span class="m-val text-blue" id="bmDuration">32 ms</span>
                        </div>
                        <div class="metric-pill">
                            <span class="m-label">Throughput</span>
                            <span class="m-val text-green" id="bmRps">1,560 RPS</span>
                        </div>
                        <div class="metric-pill">
                            <span class="m-label">Seats Granted</span>
                            <span class="m-val text-green" id="bmWon">10</span>
                        </div>
                        <div class="metric-pill">
                            <span class="m-label">Oversold Rejections</span>
                            <span class="m-val text-red" id="bmRejected">40</span>
                        </div>
                    </div>

                    <div id="oversellBadge" class="oversell-verification-banner banner-success">
                        🛡️ Zero Overselling Guarantee: VERIFIED! (Exact ticket quota allocated, 0 oversold)
                    </div>

                    <h4>Real-Time Concurrency Telemetry Stream:</h4>
                    <div class="terminal-log-window" id="burstLogWindow"></div>
                </div>
            </div>
        </div>
    </div>

    <!-- TAB 2: Order Events Log -->
    <div id="outboxTab" class="tab-content">
        <div class="sim-control-card mb-4">
            <div class="flex-between">
                <div>
                    <h3>Order Events Log</h3>
                    <p class="subtitle">
                        Tracks each order event recorded alongside checkout and its background dispatch status.
                    </p>
                </div>
                <button class="btn btn-outline btn-sm" onclick="loadLiveOutbox()">Refresh Events</button>
            </div>

            <div class="table-responsive mt-3">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Event ID</th>
                            <th>Record</th>
                            <th>Event Type</th>
                            <th>Status</th>
                            <th>Created Timestamp</th>
                            <th>Payload Preview</th>
                        </tr>
                    </thead>
                    <tbody id="outboxTableBody">
                        <tr><td colspan="6">Loading events...</td></tr>
                    </tbody>
                </table>
            </div>
        </div>
    </div>

    <!-- TAB 3: Active Seat Holds -->
    <div id="redisTab" class="tab-content">
        <div class="sim-control-card mb-4">
            <div class="flex-between">
                <div>
                    <h3>Active Seat Holds</h3>
                    <p class="subtitle">Live inspection of active inventory counters, seat locks, and temporary reservation holds.</p>
                </div>
                <button class="btn btn-outline btn-sm" onclick="loadLiveRedisKeys()">Refresh Holds</button>
            </div>

            <div class="table-responsive mt-3">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Hold Key</th>
                            <th>Type</th>
                            <th>TTL Remaining</th>
                            <th>Current Value</th>
                            <th>Purpose</th>
                        </tr>
                    </thead>
                    <tbody id="redisTableBody">
                        <tr><td colspan="5">Loading active holds...</td></tr>
                    </tbody>
                </table>
            </div>
        </div>
    </div>

    <!-- TAB 4: Queue Channels -->
    <div id="kafkaTab" class="tab-content">
        <div class="sim-control-card mb-4">
            <h3>Fulfillment Queue Channels</h3>
            <p class="subtitle">Background channels decoupling checkout from seat finalization, payment, and ticket notices.</p>

            <div class="table-responsive mt-3">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Channel</th>
                            <th>Lanes</th>
                            <th>Replicas</th>
                            <th>Active Workers</th>
                            <th>Role</th>
                        </tr>
                    </thead>
                    <tbody id="kafkaTableBody">
                        <tr><td colspan="5">Loading queue metadata...</td></tr>
                    </tbody>
                </table>
            </div>

            <div class="sim-explainer-box mt-4">
                <h4>Why Ordering Matters:</h4>
                <p>Order events are grouped by show so purchases for the same event are processed strictly in order while different shows proceed in parallel.</p>
            </div>
        </div>
    </div>
</div>

<script>
const contextPath = document.querySelector('meta[name="context-path"]')?.getAttribute('content') || '';
let token = localStorage.getItem('ft_token');

function verifyAdminSession() {
    const storedUser = localStorage.getItem('ft_user');
    token = localStorage.getItem('ft_token');
    if (!token || !storedUser) {
        window.location.href = contextPath + '/login?redirect=' + encodeURIComponent(window.location.pathname);
        return false;
    }
    try {
        const user = JSON.parse(storedUser);
        if (user.role !== 'ROLE_ADMIN') {
            window.location.href = contextPath + '/?error=forbidden';
            return false;
        }
        return true;
    } catch (e) {
        window.location.href = contextPath + '/login?redirect=' + encodeURIComponent(window.location.pathname);
        return false;
    }
}

async function authedFetch(url, options = {}) {
    if (!verifyAdminSession()) {
        throw new Error('Admin authorization required');
    }
    if (!options.headers) options.headers = {};
    if (token && !options.headers['Authorization']) {
        options.headers['Authorization'] = 'Bearer ' + token;
    }
    if (!options.headers['Content-Type'] && options.method && options.method !== 'GET') {
        options.headers['Content-Type'] = 'application/json';
    }

    let res = await fetch(url, options);
    if (res.status === 401 || res.status === 403) {
        alert('Admin authorization required. Please log in as Administrator.');
        window.location.href = contextPath + '/login?redirect=' + encodeURIComponent(window.location.pathname);
    }
    return res;
}

function switchSimTab(tabId, btn) {
    document.querySelectorAll('.tab-content').forEach(el => el.classList.remove('active'));
    document.querySelectorAll('.tab-btn').forEach(el => el.classList.remove('active'));
    const target = document.getElementById(tabId);
    if (target) target.classList.add('active');
    if (btn) btn.classList.add('active');
    else {
        const matchingBtn = Array.from(document.querySelectorAll('.tab-btn')).find(b => b.getAttribute('onclick')?.includes(tabId));
        if (matchingBtn) matchingBtn.classList.add('active');
    }
}

async function runRedisDemo() {
    switchSimTab('burstTab');
    const burstCard = document.getElementById('burstTab');
    if (burstCard) burstCard.scrollIntoView({ behavior: 'smooth', block: 'start' });
    triggerBurstSimulation();
}

async function runKafkaDemo() {
    switchSimTab('kafkaTab');
    const kafkaCard = document.getElementById('kafkaTab');
    if (kafkaCard) kafkaCard.scrollIntoView({ behavior: 'smooth', block: 'start' });
    triggerAnimatedTrace();
}

async function fetchTelemetry() {
    try {
        const res = await authedFetch(contextPath + '/api/simulation/telemetry');
        if (res.ok) {
            const data = await res.json();
            const redisEl = document.getElementById('telemetryRedis');
            const pingEl = document.getElementById('telemetryPing');
            const outboxEl = document.getElementById('telemetryOutbox');
            const outboxPendingEl = document.getElementById('telemetryOutboxPending');
            const ordersEl = document.getElementById('telemetryOrders');

            if (data.redisConnected) {
                redisEl.textContent = 'ONLINE';
                redisEl.className = 'stat-value text-green';
                pingEl.textContent = 'Ping: ' + data.redisPingMicros + ' µs in-memory';
            } else {
                redisEl.textContent = 'OFFLINE';
                redisEl.className = 'stat-value text-red';
            }

            outboxEl.textContent = data.totalOutboxEvents;
            outboxPendingEl.textContent = data.pendingOutboxEvents + ' pending / ' + data.publishedOutboxEvents + ' dispatched';
            ordersEl.textContent = data.totalDbOrders;
        }
    } catch (e) {
        console.error('Failed to load telemetry', e);
    }
}

async function loadLiveRedisKeys() {
    const tbody = document.getElementById('redisTableBody');
    try {
        const res = await authedFetch(contextPath + '/api/simulation/redis-keys');
        if (res.ok) {
            const keys = await res.json();
            if (keys.length === 0) {
                tbody.innerHTML = '<tr><td colspan="5">No active holds found. Create a show or reservation to populate holds.</td></tr>';
                return;
            }
            tbody.innerHTML = keys.map(k => `
                <tr>
                    <td><code>\${escapeHtml(k.key)}</code></td>
                    <td><span class="badge-role role-badge-organizer">\${k.type}</span></td>
                    <td>\${k.ttlSeconds >= 0 ? k.ttlSeconds + 's' : 'Permanent'}</td>
                    <td><code>\${escapeHtml(k.valuePreview)}</code></td>
                    <td><small class="text-muted">\${escapeHtml(k.purpose)}</small></td>
                </tr>
            `).join('');
        }
    } catch (e) {
        tbody.innerHTML = '<tr><td colspan="5" class="error">Failed to load active holds.</td></tr>';
    }
}

async function loadLiveOutbox() {
    const tbody = document.getElementById('outboxTableBody');
    try {
        const res = await authedFetch(contextPath + '/api/simulation/outbox-events');
        if (res.ok) {
            const rows = await res.json();
            if (rows.length === 0) {
                tbody.innerHTML = '<tr><td colspan="6">No order events recorded yet. Place a booking to generate events.</td></tr>';
                return;
            }
            tbody.innerHTML = rows.map(r => `
                <tr>
                    <td><code>\${(r.id || '').substring(0, 8)}...</code></td>
                    <td>\${escapeHtml(r.aggregateType)} (<code>\${escapeHtml((r.aggregateId || '').substring(0, 8))}...</code>)</td>
                    <td><strong>\${escapeHtml(r.eventType)}</strong></td>
                    <td><span class="status-badge \${r.status === 'DISPATCHED' ? 'status-confirmed' : 'status-pending'}">\${r.status}</span></td>
                    <td>\${new Date(r.createdAt).toLocaleString()}</td>
                    <td><code>\${escapeHtml(r.payloadPreview)}</code></td>
                </tr>
            `).join('');
        }
    } catch (e) {
        tbody.innerHTML = '<tr><td colspan="6" class="error">Failed to load order events.</td></tr>';
    }
}

async function loadKafkaMetadata() {
    const tbody = document.getElementById('kafkaTableBody');
    try {
        const res = await authedFetch(contextPath + '/api/simulation/kafka-topics');
        if (res.ok) {
            const topics = await res.json();
            tbody.innerHTML = topics.map(t => `
                <tr>
                    <td><strong class="text-orange">\${escapeHtml(t.name)}</strong></td>
                    <td><span class="badge-role role-badge-admin">\${t.partitions} Lanes</span></td>
                    <td>\${t.replicas}</td>
                    <td><code>\${escapeHtml(t.consumerGroups)}</code></td>
                    <td><small class="text-muted">\${escapeHtml(t.purpose)}</small></td>
                </tr>
            `).join('');
        }
    } catch (e) {
        tbody.innerHTML = '<tr><td colspan="5" class="error">Failed to load queue channels.</td></tr>';
    }
}

// ----------------------------------------------------------------------
// Animated Step-by-Step Architecture Trace
// ----------------------------------------------------------------------
async function triggerAnimatedTrace() {
    const btn = document.getElementById('runLiveTraceBtn');
    btn.disabled = true;
    btn.textContent = '⚡ Running Architecture Trace...';

    const detailsBox = document.getElementById('liveStepDetailsBox');
    const badgeEl = document.getElementById('activeStepBadge');
    const timingEl = document.getElementById('activeStepTiming');
    const descEl = document.getElementById('activeStepDescription');
    const resEl = document.getElementById('activeStepResource');
    const payloadCard = document.getElementById('kafkaPayloadCard');
    const payloadJson = document.getElementById('kafkaPayloadJson');

    detailsBox.style.display = 'block';
    payloadCard.style.display = 'none';

    // Reset nodes
    for (let i = 1; i <= 5; i++) {
        const node = document.getElementById('node-' + i);
        const metric = document.getElementById('metric-' + i);
        if (node) {
            node.classList.remove('node-active-glow', 'node-pulse');
            node.style.borderColor = 'var(--border-subtle)';
        }
        if (metric) metric.textContent = '-';
    }

    try {
        const res = await authedFetch(contextPath + '/api/simulation/trace', {
            method: 'POST',
            body: JSON.stringify({ seatCode: 'A1' })
        });

        if (res.ok) {
            const result = await res.json();
            const steps = result.steps || [];

            // Step-by-step animation sequence
            for (let i = 0; i < steps.length; i++) {
                const step = steps[i];
                const nodeIndex = Math.min(5, step.stepNumber);
                const nodeEl = document.getElementById('node-' + nodeIndex);
                const metricEl = document.getElementById('metric-' + nodeIndex);

                // Highlight active node
                if (nodeEl) {
                    nodeEl.classList.add('node-active-glow', 'node-pulse');
                    nodeEl.style.borderColor = 'var(--color-orange-primary)';
                }
                if (metricEl) {
                    metricEl.textContent = step.durationMicros + ' µs';
                    metricEl.className = 'pipe-metric metric-done';
                }

                // Update text details
                badgeEl.textContent = 'Step ' + step.stepNumber + ': ' + step.action + ' (' + step.component + ')';
                timingEl.textContent = 'Latency: ' + step.durationMicros + ' µs';
                descEl.textContent = step.details;
                resEl.textContent = step.keyOrTopic;

                // If step 4 or 5, show the Kafka JSON payload
                if (step.component === 'KAFKA' || step.component === 'MONGODB_OUTBOX') {
                    payloadCard.style.display = 'block';
                    payloadJson.textContent = JSON.stringify({
                        eventId: "evt-" + result.simulationId,
                        orderId: "ord-" + result.simulationId,
                        showTitle: result.showTitle,
                        seatCode: result.seatCode,
                        seatQuantity: 1,
                        amount: 50.00,
                        eventChannel: "orders.v1",
                        lane: 2,
                        status: "DISPATCHED",
                        timestamp: new Date().toISOString()
                    }, null, 2);
                }

                // Wait 600ms before advancing to next node so user can visually follow along!
                await new Promise(r => setTimeout(r, 650));

                if (nodeEl) nodeEl.classList.remove('node-pulse');
            }

            fetchTelemetry();
            loadLiveOutbox();
            loadLiveRedisKeys();
        } else {
            alert('Trace failed: ' + res.status);
        }
    } catch (e) {
        alert('Trace error: ' + e.message);
    } finally {
        btn.disabled = false;
        btn.textContent = 'Run Full Trace';
    }
}

// ----------------------------------------------------------------------
// High-Concurrency Burst Simulation
// ----------------------------------------------------------------------
async function triggerBurstSimulation() {
    const btn = document.getElementById('runBurstBtn');
    const users = parseInt(document.getElementById('burstUsers').value, 10);
    const seats = parseInt(document.getElementById('burstSeats').value, 10);

    btn.disabled = true;
    btn.textContent = 'Running ' + users + ' Concurrent Requests...';

    const redisNode = document.getElementById('node-2');
    if (redisNode) redisNode.classList.add('node-pulse');

    try {
        const res = await authedFetch(contextPath + '/api/simulation/burst', {
            method: 'POST',
            body: JSON.stringify({ concurrentUsers: users, availableSeats: seats })
        });

        if (res.ok) {
            const result = await res.json();
            document.getElementById('burstResultsEmpty').style.display = 'none';
            document.getElementById('burstResultsActive').style.display = 'block';

            document.getElementById('bmRequests').textContent = result.requestedUsers;
            document.getElementById('bmDuration').textContent = result.totalDurationMillis + ' ms';
            document.getElementById('bmRps').textContent = result.simulatedRps.toLocaleString() + ' RPS';
            document.getElementById('bmWon').textContent = result.successfulReservations;
            document.getElementById('bmRejected').textContent = result.rejectedOversold;

            const badge = document.getElementById('oversellBadge');
            if (result.zeroOversellingVerified) {
                badge.className = 'oversell-verification-banner banner-success';
                badge.textContent = 'Zero Overselling Verified (' + result.successfulReservations + ' granted, ' + result.rejectedOversold + ' declined)';
            } else {
                badge.className = 'oversell-verification-banner banner-fail';
                badge.textContent = '⚠️ Overselling Detected in test!';
            }

            const logWin = document.getElementById('burstLogWindow');
            logWin.innerHTML = (result.executionLogs || []).map(line => {
                let colorClass = '';
                if (line.includes('WON')) colorClass = 'log-win';
                else if (line.includes('REJECTED')) colorClass = 'log-reject';
                else if (line.includes('VERIFIED')) colorClass = 'log-verify';
                return '<div class="terminal-line ' + colorClass + '">' + escapeHtml(line) + '</div>';
            }).join('');

            logWin.scrollTop = logWin.scrollHeight;
            fetchTelemetry();
        } else {
            alert('Burst failed. Status: ' + res.status);
        }
    } catch (e) {
        alert('Burst error: ' + e.message);
    } finally {
        btn.disabled = false;
        btn.textContent = '🚀 Launch Flash Sale Burst Simulation';
        if (redisNode) redisNode.classList.remove('node-pulse');
    }
}

document.addEventListener('DOMContentLoaded', async function() {
    if (!verifyAdminSession()) return;

    fetchTelemetry();
    loadLiveRedisKeys();
    loadLiveOutbox();
    loadKafkaMetadata();
});
</script>

<%@ include file="common/footer.jsp" %>
