import React, { useEffect, useRef, useState } from 'react';
import { GpsPoint, PlayerRoute } from '../types';

interface PitchHeatmapProps {
  routes: Record<string, PlayerRoute>;
}

const ROUTE_COLORS = ['#38BDF8', '#FACC15', '#F43F5E', '#A855F7', '#34D399', '#FB923C'];

function percentile(sorted: number[], p: number): number {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.floor(sorted.length * p)));
  return sorted[idx];
}

/**
 * Per-player GPS auto-alignment:
 * 1. Projects lat/lng to local meters around each player's median center (eliminates per-watch GPS zero-point drift).
 * 2. Computes 2D PCA principal axis and rotates so the pitch's long axis aligns horizontally.
 * 3. Uses 5%-95% percentile bounds to reject GPS noise spikes (outliers).
 */
function normalizeRouteToPitch(points: GpsPoint[]): { nx: number; ny: number }[] {
  if (points.length === 0) return [];
  if (points.length === 1) return [{ nx: 0.5, ny: 0.5 }];

  const lats = [...points.map((p) => p.latitude)].sort((a, b) => a - b);
  const lngs = [...points.map((p) => p.longitude)].sort((a, b) => a - b);
  const medLat = percentile(lats, 0.5);
  const medLng = percentile(lngs, 0.5);
  const cosLat = Math.cos((medLat * Math.PI) / 180);

  // Convert to local meters centered on player median (fixes per-watch zero-point offset!)
  const local = points.map((p) => ({
    x: (p.longitude - medLng) * 111320 * cosLat,
    y: (p.latitude - medLat) * 111320,
  }));

  // 2D covariance for PCA principal axis rotation
  let sxx = 0;
  let syy = 0;
  let sxy = 0;
  for (const pt of local) {
    sxx += pt.x * pt.x;
    syy += pt.y * pt.y;
    sxy += pt.x * pt.y;
  }
  const angle = 0.5 * Math.atan2(2 * sxy, sxx - syy);
  const cosA = Math.cos(-angle);
  const sinA = Math.sin(-angle);

  const rotated = local.map((pt) => ({
    rx: pt.x * cosA - pt.y * sinA,
    ry: pt.x * sinA + pt.y * cosA,
  }));

  // 5% - 95% robust percentile bounds (ignores sudden GPS spikes outside the court)
  const xs = [...rotated.map((p) => p.rx)].sort((a, b) => a - b);
  const ys = [...rotated.map((p) => p.ry)].sort((a, b) => a - b);
  const minX = percentile(xs, 0.05);
  const maxX = percentile(xs, 0.95);
  const minY = percentile(ys, 0.05);
  const maxY = percentile(ys, 0.95);

  const spanX = Math.max(maxX - minX, 8);
  const spanY = Math.max(maxY - minY, 6);

  return rotated.map((p) => ({
    nx: Math.min(1, Math.max(0, (p.rx - minX) / spanX)),
    ny: Math.min(1, Math.max(0, (p.ry - minY) / spanY)),
  }));
}

export const PitchHeatmap: React.FC<PitchHeatmapProps> = ({ routes }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [selectedPlayerId, setSelectedPlayerId] = useState<string>('ALL');

  const routeList = Object.values(routes);
  const visibleRoutes =
    selectedPlayerId === 'ALL'
      ? routeList
      : routeList.filter((r) => r.playerId === selectedPlayerId);
  const allPointsCount = visibleRoutes.reduce((acc, r) => acc + r.points.length, 0);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const dpr = window.devicePixelRatio || 1;
    const width = canvas.clientWidth;
    const height = canvas.clientHeight;
    canvas.width = width * dpr;
    canvas.height = height * dpr;
    ctx.scale(dpr, dpr);

    // Turf background with subtle stripes
    ctx.fillStyle = '#153a28';
    ctx.fillRect(0, 0, width, height);
    const stripeCount = 8;
    const stripeW = width / stripeCount;
    for (let i = 0; i < stripeCount; i += 2) {
      ctx.fillStyle = 'rgba(255,255,255,0.03)';
      ctx.fillRect(i * stripeW, 0, stripeW, height);
    }

    // Pitch lines
    const margin = 16;
    const pitchW = width - margin * 2;
    const pitchH = height - margin * 2;
    ctx.strokeStyle = 'rgba(255,255,255,0.75)';
    ctx.lineWidth = 2;

    ctx.strokeRect(margin, margin, pitchW, pitchH);

    const midX = width / 2;
    const midY = height / 2;
    ctx.beginPath();
    ctx.moveTo(midX, margin);
    ctx.lineTo(midX, height - margin);
    ctx.stroke();

    ctx.beginPath();
    ctx.arc(midX, midY, pitchH * 0.18, 0, Math.PI * 2);
    ctx.stroke();
    ctx.fillStyle = '#ffffff';
    ctx.beginPath();
    ctx.arc(midX, midY, 3, 0, Math.PI * 2);
    ctx.fill();

    const penH = pitchH * 0.42;
    const penW = pitchW * 0.16;
    ctx.strokeRect(margin, midY - penH / 2, penW, penH);
    ctx.strokeRect(width - margin - penW, midY - penH / 2, penW, penH);

    if (allPointsCount === 0) return;

    const toCanvas = (nx: number, ny: number) => ({
      x: margin + 10 + nx * (pitchW - 20),
      y: margin + 10 + (1 - ny) * (pitchH - 20),
    });

    visibleRoutes.forEach((route, idx) => {
      const color = ROUTE_COLORS[idx % ROUTE_COLORS.length];
      const normPts = normalizeRouteToPitch(route.points);

      // 1. Heat blobs
      normPts.forEach(({ nx, ny }) => {
        const { x, y } = toCanvas(nx, ny);
        const grad = ctx.createRadialGradient(x, y, 2, x, y, 20);
        grad.addColorStop(0, `${color}66`);
        grad.addColorStop(1, `${color}00`);
        ctx.fillStyle = grad;
        ctx.beginPath();
        ctx.arc(x, y, 20, 0, Math.PI * 2);
        ctx.fill();
      });

      // 2. Trajectory polyline
      if (normPts.length >= 2) {
        ctx.strokeStyle = color;
        ctx.lineWidth = 2.2;
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';
        ctx.beginPath();
        normPts.forEach(({ nx, ny }, i) => {
          const { x, y } = toCanvas(nx, ny);
          if (i === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        });
        ctx.stroke();
      }
    });
  }, [routes, selectedPlayerId, allPointsCount]);

  return (
    <div className="rounded-2xl border border-emerald-500/30 bg-[#0d2219] p-4 space-y-3">
      <div className="flex items-center justify-between">
        <div>
          <h3 className="text-sm font-bold text-white">🗺️ GPS 활동 히트맵 (자동 영점·회전 보정)</h3>
          <p className="text-[10px] text-emerald-300/80">
            코너 설정 불필요 · 워치별 GPS 오차 & 노이즈 자동 보정 적용됨
          </p>
        </div>
        <span className="text-xs font-semibold text-emerald-400">
          좌표 {allPointsCount}개
        </span>
      </div>

      {routeList.length > 0 && (
        <div className="flex flex-wrap gap-1.5">
          <button
            onClick={() => setSelectedPlayerId('ALL')}
            className={`px-2.5 py-1 rounded-full text-xs font-semibold transition ${
              selectedPlayerId === 'ALL'
                ? 'bg-emerald-500 text-slate-950'
                : 'bg-slate-800 text-slate-300 hover:bg-slate-700'
            }`}
          >
            전체 ({routeList.length}명)
          </button>
          {routeList.map((r, idx) => (
            <button
              key={r.playerId}
              onClick={() => setSelectedPlayerId(r.playerId)}
              className={`px-2.5 py-1 rounded-full text-xs font-semibold flex items-center gap-1.5 transition ${
                selectedPlayerId === r.playerId
                  ? 'bg-white text-slate-950'
                  : 'bg-slate-800 text-slate-200 hover:bg-slate-700'
              }`}
            >
              <span
                className="w-2 h-2 rounded-full inline-block"
                style={{ backgroundColor: ROUTE_COLORS[idx % ROUTE_COLORS.length] }}
              />
              {r.playerName}
            </button>
          ))}
        </div>
      )}

      <div className="relative w-full h-64 rounded-xl overflow-hidden border border-white/20">
        <canvas ref={canvasRef} className="w-full h-full block" />
        {allPointsCount === 0 && (
          <div className="absolute inset-0 flex flex-col items-center justify-center bg-slate-950/55 text-center px-4">
            <p className="text-xs text-slate-200 font-medium">
              아직 수집된 GPS 경로가 없습니다.
            </p>
            <p className="text-[11px] text-slate-400 mt-1">
              경기 종료 또는 [워치 기록 가져오기] / 애플워치(Strava·GPX) 업로드 시 자동으로 코트에 맞춰 그려집니다.
            </p>
          </div>
        )}
      </div>
    </div>
  );
};
