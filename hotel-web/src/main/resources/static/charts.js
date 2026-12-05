/* Draws the money charts on staff pages. Data comes from window.HMS_CHARTS, set by the page. */
(function () {
  'use strict';
  if (!window.Chart || !window.HMS_CHARTS) { return; }

  var d = window.HMS_CHARTS;
  var brand = '#1F4E79', accent = '#2E86AB', good = '#2E7D32', bad = '#C62828', amber = '#B26A00';
  var palette = [brand, accent, '#7A5BA6', amber];

  function money(v) {
    return Number(v).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }

  function canvas(id) {
    return document.getElementById(id);
  }

  function line(id, s) {
    var el = canvas(id); if (!el || !s) { return; }
    new Chart(el, {
      type: 'line',
      data: { labels: s.labels, datasets: [{ label: 'Collected', data: s.values, borderColor: brand,
        backgroundColor: 'rgba(31,78,121,.12)', fill: true, tension: .3, pointRadius: 2 }] },
      options: { responsive: true, maintainAspectRatio: false, plugins: { legend: { display: false },
        tooltip: { callbacks: { label: function (c) { return ' ' + money(c.parsed.y); } } } },
        scales: { y: { beginAtZero: true, ticks: { callback: function (v) { return money(v); } } } } }
    });
  }

  function bars(id, s, color, label, money2) {
    var el = canvas(id); if (!el || !s) { return; }
    new Chart(el, {
      type: 'bar',
      data: { labels: s.labels, datasets: [{ label: label, data: s.values, backgroundColor: color, borderRadius: 6 }] },
      options: { responsive: true, maintainAspectRatio: false, plugins: { legend: { display: false },
        tooltip: { callbacks: { label: function (c) { return ' ' + (money2 ? money(c.parsed.y) : c.parsed.y); } } } },
        scales: { y: { beginAtZero: true, ticks: { precision: money2 ? undefined : 0,
          callback: function (v) { return money2 ? money(v) : v; } } } } }
    });
  }

  function donut(id, s) {
    var el = canvas(id); if (!el || !s) { return; }
    new Chart(el, {
      type: 'doughnut',
      data: { labels: s.labels, datasets: [{ data: s.values, backgroundColor: palette, borderWidth: 0 }] },
      options: { responsive: true, maintainAspectRatio: false, cutout: '60%',
        plugins: { legend: { position: 'bottom' },
          tooltip: { callbacks: { label: function (c) { return ' ' + c.label + ': ' + money(c.parsed); } } } } }
    });
  }

  line('chart-daily', d.daily);
  bars('chart-monthly', d.monthly, brand, 'Collected', true);
  donut('chart-methods', d.methods);
  bars('chart-status', d.status, good, 'Payments', false);
  // colour the failed bar red when the status chart is drawn
  if (d.status && canvas('chart-status')) {
    var chart = Chart.getChart(canvas('chart-status'));
    if (chart) {
      chart.data.datasets[0].backgroundColor = d.status.labels.map(function (l) { return l === 'FAILED' ? bad : good; });
      chart.update();
    }
  }
})();
