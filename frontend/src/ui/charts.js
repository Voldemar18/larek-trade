import {
  Chart,
  LineController,
  LineElement,
  PointElement,
  LinearScale,
  CategoryScale,
  BarController,
  BarElement,
  DoughnutController,
  ArcElement,
  Tooltip,
  Legend,
  Filler,
} from 'chart.js';

Chart.register(
  LineController,
  LineElement,
  PointElement,
  LinearScale,
  CategoryScale,
  BarController,
  BarElement,
  DoughnutController,
  ArcElement,
  Tooltip,
  Legend,
  Filler,
);

Chart.defaults.color = '#8b9bb4';
Chart.defaults.borderColor = 'rgba(120,150,200,0.16)';
Chart.defaults.font.family = "'Segoe UI', Inter, system-ui, sans-serif";
Chart.defaults.font.size = 11;

const instances = new Map();

export function destroyChart(id) {
  const chart = instances.get(id);
  if (chart) {
    chart.destroy();
    instances.delete(id);
  }
}

export function destroyAllCharts() {
  for (const chart of instances.values()) chart.destroy();
  instances.clear();
}

function baseOptions(extra = {}) {
  return {
    responsive: true,
    maintainAspectRatio: false,
    interaction: { mode: 'index', intersect: false },
    plugins: {
      legend: {
        display: true,
        position: 'top',
        align: 'end',
        labels: { boxWidth: 9, boxHeight: 9, usePointStyle: true, padding: 12 },
      },
      tooltip: {
        backgroundColor: 'rgba(10,15,22,0.96)',
        borderColor: 'rgba(120,150,200,0.3)',
        borderWidth: 1,
        padding: 10,
        callbacks: {
          label: (context) => {
            const value = context.parsed.y ?? context.parsed;
            return `${context.dataset.label}: ${Number(value).toLocaleString('ru-RU')} ₽`;
          },
        },
      },
    },
    scales: {
      x: { grid: { display: false }, ticks: { maxRotation: 0, autoSkipPadding: 14 } },
      y: {
        grid: { color: 'rgba(120,150,200,0.10)' },
        ticks: {
          callback: (value) => Number(value).toLocaleString('ru-RU'),
        },
      },
    },
    ...extra,
  };
}

export function lineChart(canvasId, labels, datasets, extraOptions = {}) {
  const canvas = document.getElementById(canvasId);
  if (!canvas) return null;
  destroyChart(canvasId);
  const chart = new Chart(canvas, {
    type: 'line',
    data: {
      labels,
      datasets: datasets.map((dataset) => ({
        tension: 0.32,
        borderWidth: 2,
        pointRadius: 0,
        pointHoverRadius: 4,
        fill: dataset.fill ?? false,
        ...dataset,
      })),
    },
    options: baseOptions(extraOptions),
  });
  instances.set(canvasId, chart);
  return chart;
}

export function barChart(canvasId, labels, datasets, extraOptions = {}) {
  const canvas = document.getElementById(canvasId);
  if (!canvas) return null;
  destroyChart(canvasId);
  const chart = new Chart(canvas, {
    type: 'bar',
    data: {
      labels,
      datasets: datasets.map((dataset) => ({
        borderRadius: 4,
        borderWidth: 0,
        ...dataset,
      })),
    },
    options: baseOptions(extraOptions),
  });
  instances.set(canvasId, chart);
  return chart;
}

export function doughnutChart(canvasId, labels, values, colors) {
  const canvas = document.getElementById(canvasId);
  if (!canvas) return null;
  destroyChart(canvasId);
  const chart = new Chart(canvas, {
    type: 'doughnut',
    data: {
      labels,
      datasets: [
        {
          data: values,
          backgroundColor: colors,
          borderWidth: 0,
          hoverOffset: 6,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      cutout: '62%',
      plugins: {
        legend: {
          position: 'right',
          labels: { boxWidth: 9, boxHeight: 9, usePointStyle: true, padding: 11 },
        },
        tooltip: {
          backgroundColor: 'rgba(10,15,22,0.96)',
          borderColor: 'rgba(120,150,200,0.3)',
          borderWidth: 1,
          padding: 10,
          callbacks: {
            label: (context) => {
              const value = context.parsed ?? 0;
              return `${context.label}: ${Number(value).toLocaleString('ru-RU')} ₽`;
            },
          },
        },
      },
    },
  });
  instances.set(canvasId, chart);
  return chart;
}
