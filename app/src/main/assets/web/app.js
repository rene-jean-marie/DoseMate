/* Read-only stats page. Everything here is derived server-side; this file only draws. */
(() => {
  'use strict';

  const REFRESH_MS = 15000;
  const W = 360;
  const H = 160;
  const M = { l: 42, r: 10, t: 12, b: 28 };
  const PLOT_W = W - M.l - M.r;
  const PLOT_H = H - M.t - M.b;
  const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

  const base = location.pathname.replace(/[^/]*$/, '');
  const statsUrl = base + 'api/stats';
  const root = document.getElementById('root');
  const status = document.getElementById('status');
  const stamp = document.getElementById('stamp');

  const esc = (value) => String(value).replace(/[&<>"']/g, (c) => (
    { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]
  ));

  const amount = (value, unit) => `${Number(value).toFixed(unit === 'g' ? 2 : 1)} ${unit}`;

  const clock = (at) => new Date(at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  const day = (at) => new Date(at).toLocaleDateString([], { day: 'numeric', month: 'short' });

  /** Plot frame: gridlines, tick labels, axis lines. */
  function axes(yMax, yLabel, yFormat, xTicks) {
    let out = '';
    for (let i = 0; i <= 4; i++) {
      const y = M.t + (PLOT_H * i) / 4;
      out += `<line class="gridline" x1="${M.l}" y1="${y}" x2="${W - M.r}" y2="${y}"/>`;
      out += `<text x="${M.l - 6}" y="${y + 3}" text-anchor="end">${esc(yFormat(yMax * (1 - i / 4)))}</text>`;
    }
    out += `<line class="axis" x1="${M.l}" y1="${M.t}" x2="${M.l}" y2="${H - M.b}"/>`;
    out += `<line class="axis" x1="${M.l}" y1="${H - M.b}" x2="${W - M.r}" y2="${H - M.b}"/>`;
    out += `<text x="5" y="${M.t + PLOT_H / 2}" text-anchor="middle" transform="rotate(-90 5 ${M.t + PLOT_H / 2})">${esc(yLabel)}</text>`;
    (xTicks || []).forEach(([x, text]) => {
      out += `<text x="${x}" y="${H - M.b + 12}" text-anchor="middle">${esc(text)}</text>`;
    });
    return out;
  }

  function figure(caption, label, inner, wide) {
    return `<figure${wide ? ' class="wide"' : ''}>
      <svg viewBox="0 0 ${W} ${H}" role="img" aria-label="${esc(label)}" preserveAspectRatio="xMidYMid meet">${inner}</svg>
      <figcaption>${caption}</figcaption>
    </figure>`;
  }

  function emptyFigure(caption, label) {
    return `<figure>
      <svg viewBox="0 0 ${W} ${H}" role="img" aria-label="${esc(label)}">
        <rect x="${M.l}" y="${M.t}" width="${PLOT_W}" height="${PLOT_H}" fill="none" class="axis"/>
        <text class="empty" x="${W / 2}" y="${H / 2}" text-anchor="middle">${esc(label)}</text>
      </svg>
      <figcaption>${caption}</figcaption>
    </figure>`;
  }

  const slotX = (index, count) => M.l + (PLOT_W * (index + 0.5)) / count;

  function depthChart(depth) {
    const peak = Math.max(1, ...depth.map((bucket) => bucket.count));
    const total = depth.reduce((sum, bucket) => sum + bucket.count, 0);
    const ticks = depth.map((bucket, index) => [slotX(index, depth.length), bucket.label]);
    let bars = '';
    depth.forEach((bucket, index) => {
      const h = (bucket.count / peak) * PLOT_H * 0.94;
      const width = (PLOT_W / depth.length) * 0.62;
      bars += `<rect class="${bucket.count ? 'violet' : 'dim'}" x="${slotX(index, depth.length) - width / 2}" y="${M.t + PLOT_H - h}" width="${width}" height="${Math.max(h, 1)}" opacity="${bucket.count ? 0.85 : 0.25}"><title>${bucket.count} sessions with ${bucket.label} doses</title></rect>`;
      bars += `<text x="${slotX(index, depth.length)}" y="${M.t + PLOT_H - h - 4}" text-anchor="middle">${bucket.count}</text>`;
    });
    return figure(
      'doses per session · how deep a night usually gets',
      `Histogram of doses per session over ${total} sessions: ${depth.map((b) => `${b.label} doses ${b.count}`).join(', ')}`,
      axes(peak, 'sessions', (v) => Math.round(v), ticks) + bars,
      true,
    );
  }

  function sessionChart(stats, unit) {
    const ordered = stats.slice().reverse();
    const peak = Math.max(0.001, ...ordered.map((s) => s.total));
    const width = (PLOT_W / ordered.length) * 0.7;
    const ticks = [
      [M.l + 18, `oldest`],
      [W - M.r - 18, `newest`],
    ];
    let bars = '';
    ordered.forEach((stat, index) => {
      const h = (stat.total / peak) * PLOT_H * 0.94;
      bars += `<rect class="${stat.crossedNight ? 'amber' : 'accent'}" x="${slotX(index, ordered.length) - width / 2}" y="${M.t + PLOT_H - h}" width="${width}" height="${Math.max(h, 1)}" opacity="${stat.crossedNight ? 0.9 : 0.75}"><title>${day(stat.startAt)} ${clock(stat.startAt)} · ${stat.doses} doses · ${amount(stat.total, unit)}${stat.crossedNight ? ' · ran past 02:00' : ''}</title></rect>`;
    });
    return figure(
      '<b>amber</b> bars ran past 02:00 · each bar is one session',
      `Total per session across ${ordered.length} sessions, ${unit} amounts, oldest to newest`,
      axes(peak, `total (${unit})`, (v) => v.toFixed(unit === 'g' ? 2 : 1), ticks) + bars,
      true,
    );
  }

  function weeklyChart(points) {
    const filled = points.filter((point) => point.medianGapMin !== null);
    if (filled.length < 2) {
      return emptyFigure('two weeks of gaps needed before this means anything', 'not enough weeks');
    }
    const peak = Math.max(...filled.map((point) => point.medianGapMin));
    const step = PLOT_W / filled.length;
    const marks = [0, Math.floor(filled.length / 2), filled.length - 1];
    const ticks = marks.map((index) => [M.l + step * (index + 0.5), day(filled[index].weekStart)]);
    let line = '';
    let dots = '';
    filled.forEach((point, index) => {
      const x = M.l + step * (index + 0.5);
      const y = M.t + PLOT_H - (point.medianGapMin / Math.max(peak, 1)) * PLOT_H * 0.94;
      line += `${index ? 'L' : 'M'}${x} ${y} `;
      dots += `<circle class="accent" cx="${x}" cy="${y}" r="3.5"><title>week of ${day(point.weekStart)} · median ${point.medianGapMin} min</title></circle>`;
    });
    return figure(
      'median gap per week · falling means redosing sooner',
      `Median gap per week: ${filled.map((p) => `${day(p.weekStart)} ${p.medianGapMin} min`).join(', ')}`,
      axes(peak, 'median gap (min)', (v) => Math.round(v), ticks) +
        `<path class="accent-stroke" d="${line}" stroke-width="2" opacity="0.65"/>` + dots,
    );
  }

  function heatmapChart(cells) {
    const tickCount = Math.max(1, ...cells.map((cell) => cell.count));
    const cellW = PLOT_W / 24;
    const cellH = PLOT_H / 7;
    let grid = '';
    cells.forEach((cell) => {
      const alpha = 0.06 + 0.8 * (cell.count / tickCount);
      grid += `<rect class="accent" x="${M.l + cell.hour * cellW}" y="${M.t + cell.weekday * cellH}" width="${cellW * 0.86}" height="${cellH * 0.8}" rx="1" opacity="${alpha}"><title>${WEEKDAYS[cell.weekday]} ${cell.hour}:00 · ${cell.count} doses</title></rect>`;
    });
    WEEKDAYS.forEach((name, index) => {
      grid += `<text x="${M.l - 6}" y="${M.t + cellH * (index + 0.65)}" text-anchor="end">${name}</text>`;
    });
    [0, 6, 12, 18].forEach((hour) => {
      grid += `<text x="${M.l + cellW * (hour + 0.5)}" y="${H - M.b + 12}" text-anchor="middle">${hour}</text>`;
    });
    return figure(
      'when you dose · rows are Mon–Sun, one column per hour',
      `Dose counts by weekday and hour, darkest is ${tickCount} doses`,
      grid,
      true,
    );
  }

  function driftChart(points) {
    if (points.length < 2) {
      return emptyFigure('needs a couple of sessions', 'not enough sessions');
    }
    let dots = '';
    points.forEach((point, index) => {
      const x = M.l + (PLOT_W * index) / (points.length - 1);
      const y = M.t + PLOT_H - (point.hour / 24) * PLOT_H;
      dots += `<circle class="accent" cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="3" opacity="0.8"><title>${day(point.at)} · ${clock(point.at)}</title></circle>`;
    });
    return figure(
      'hour each session started · points drifting up means later nights',
      `Start hour for each of ${points.length} sessions, oldest to newest`,
      axes(24, 'start hour', (v) => Math.round(v), [
        [M.l + 18, 'oldest'],
        [W - M.r - 18, 'newest'],
      ]) + dots,
    );
  }

  function amountChart(points, unit) {
    if (points.length < 3) {
      return emptyFigure('needs a few doses', 'not enough doses');
    }
    const maxAmount = Math.max(0.001, ...points.map((point) => point[1]));
    const maxIndex = Math.max(1, ...points.map((point) => point[0]));
    const slot = PLOT_W / (maxIndex + 1);
    let dots = '';
    points.forEach(([index, value]) => {
      const jitter = ((((index * 31 + Math.round(value * 1000)) % 7) - 3) * slot * 0.09);
      const x = M.l + slot * (index + 0.5) + jitter;
      const y = M.t + PLOT_H - (value / maxAmount) * PLOT_H * 0.94;
      dots += `<circle class="accent" cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="3.5" opacity="0.55"><title>dose ${index + 1} · ${amount(value, unit)}</title></circle>`;
    });
    const ticks = [];
    const tickStep = Math.ceil((maxIndex + 1) / 6);
    for (let index = 0; index <= maxIndex; index += tickStep) {
      ticks.push([M.l + slot * (index + 0.5), String(index + 1)]);
    }
    return figure(
      'each dot is a dose · amount against its position in the session',
      `Amount of each dose against its position, max ${amount(maxAmount, unit)}`,
      axes(maxAmount, `amount (${unit})`, (v) => v.toFixed(unit === 'g' ? 2 : 1), ticks) + dots,
    );
  }

  function recoveryChart(hours) {
    if (hours.length < 2) {
      return emptyFigure('needs two sessions', 'not enough sessions');
    }
    const peak = Math.max(0.001, ...hours);
    const width = (PLOT_W / hours.length) * 0.6;
    let bars = '';
    hours.forEach((value, index) => {
      const h = (value / peak) * PLOT_H * 0.94;
      bars += `<rect class="accent" x="${slotX(index, hours.length) - width / 2}" y="${M.t + PLOT_H - h}" width="${width}" height="${Math.max(h, 1)}" opacity="0.7"><title>${value.toFixed(1)} h</title></rect>`;
    });
    return figure(
      'hours between one session ending and the next starting',
      `Recovery hours between ${hours.length + 1} sessions`,
      axes(peak, 'hours', (v) => v.toFixed(0), []) + bars,
    );
  }

  function complianceLine(entry) {
    const total = entry.compliance.early + entry.compliance.inBand + entry.compliance.late;
    if (!total) {
      return `<p class="night">no gaps yet</p>`;
    }
    const share = (count) => Math.round((count * 100) / total);
    const night = entry.nightSessions
      ? `${entry.nightSessions} session${entry.nightSessions === 1 ? '' : 's'} ran past 02:00`
      : 'none past 02:00';
    return `<p class="compliance">
        <span class="good">${share(entry.compliance.inBand)}%</span> inside the
        ${entry.windowMin}–${entry.windowMax} min window ·
        <span class="early">${share(entry.compliance.early)}% early</span> ·
        <span class="late">${share(entry.compliance.late)}% late</span>
      </p><p class="night">${night}</p>`;
  }

  function section(entry) {
    const heading = `<div class="head">
        <h2>${esc(entry.label)}</h2>
        <span class="meta">${entry.sessions} session${entry.sessions === 1 ? '' : 's'} ·
          ${entry.windowMin}–${entry.windowMax} min window</span>
      </div>`;

    if (!entry.sessions) {
      return `<section class="substance">${heading}
        <div class="empty-state">no sessions yet — log a dose on the phone and refresh.</div>
      </section>`;
    }

    return `<section class="substance">${heading}
      ${complianceLine(entry)}
      <div class="grid">
        ${depthChart(entry.depth)}
        ${sessionChart(entry.sessionStats, entry.unit)}
        ${weeklyChart(entry.weekly)}
        ${heatmapChart(entry.heatmap)}
        ${driftChart(entry.startDrift)}
        ${amountChart(entry.amounts, entry.unit)}
        ${recoveryChart(entry.recovery)}
      </div>
    </section>`;
  }

  function render(payload) {
    status.textContent = '';
    root.innerHTML = payload.substances.map(section).join('');
    stamp.textContent = `generated ${clock(payload.generatedAt)}`;
    root.classList.remove('stale');
  }

  async function load() {
    if (document.visibilityState === 'hidden') return;
    try {
      const response = await fetch(statsUrl, { cache: 'no-store' });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      render(await response.json());
    } catch (error) {
      root.classList.add('stale');
      status.textContent = 'could not reach the server — is it still running?';
    }
  }

  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') load();
  });

  load();
  setInterval(load, REFRESH_MS);
})();
