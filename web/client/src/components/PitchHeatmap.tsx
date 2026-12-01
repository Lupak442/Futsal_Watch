import React, { useEffect, useRef, useState } from 'react';
import { PlayerRoute } from '../types';

interface PitchHeatmapProps {
  routes: Record<string, PlayerRoute>;
}

const ROUTE_COLORS = ['#38BDF8', '#FACC15', '#F43F5E', '#A855F7', '#34D399', '#FB923C'];

export const PitchHeatmap: React.FC<PitchHeatmapProps> = ({ routes }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [selectedPlayerId, setSelectedPlayerId] = useState<string>('ALL');

  const routeList = Object.values(routes);
  const visibleRoutes =
    selectedPlayerId === 'ALL'
      ? routeList
      : routeList.filter((r) => r.playerId === selectedPlayerId);
  const allPoints = visibleRoutes.flatMap((r) => r.points);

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

    // Outer boundary
    ctx.strokeRect(margin, margin, pitchW, pitchH);

    // Halfway line
    const midX = width / 2;
    const midY = height / 2;
    ctx.beginPath();
    ctx.moveTo(midX, margin);
    ctx.lineTo(midX, height - margin);
    ctx.stroke();

    // Center circle & spot
    ctx.beginPath();
    ctx.arc(midX, midY, pitchH * 0.18, 0, Math.PI * 2);
    ctx.stroke();
    ctx.fillStyle = '#ffffff';
    ctx.beginPath();
    ctx.arc(midX, midY, 3, 0, Math.PI * 2);
    ctx.fill();

    // Penalty boxes
    const penH = pitchH * 0.42;
    const penW = pitchW * 0.16;
    ctx.strokeRect(margin, midY - penH / 2, penW, penH);
    ctx.strokeRect(width - margin - penW, midY - penH / 2, penW, penH);

    if (allPoints.length === 0) return;

    const minLat = Math.min(...allPoints.map((p) => p.latitude));
    const maxLat = Math.max(...allPoints.map((p) => p.latitude));
    const minLng = Math.min(...allPoints.map((p) => p.longitude));
    const maxLng = Math.max(...allPoints.map((p) => p.longitude));

    const latRange = Math.max(maxLat - minLat, 0.00008);
    const lngRange = Math.max(maxLng - minLng, 0.00008);

    const toCanvas = (lat: number, lng: number) => {
      const normX = (lng - minLng) / lngRange;
      const normY = (lat - minLat) / latRange;
      return {
        x: margin + 12 + normX * (pitchW - 24),
        y: margin + 12 + (1 - normY) * (pitchH - 24),
      };
    };

    // 1. Heat blobs
    visibleRoutes.forEach((route, idx) => {
      const color = ROUTE_COLORS[idx % ROUTE_COLORS.length];
      route.points.forEach((pt) => {
        const { x, y } = toCanvas(pt.latitude, pt.longitude);
        const grad = ctx.createRadialGradient(x, y, 2, x, y, 20);
        grad.addColorStop(0, `${color}66`);
        grad.addColorStop(1, `${color}00`);
        ctx.fillStyle = grad;
        ctx.beginPath();
        ctx.arc(x, y, 20, 0, Math.PI * 2);
        ctx.fill();
      });
    });

    // 2. Trajectory polylines
    visibleRoutes.forEach((route, idx) => {
      if (route.points.length < 2) return;
      const color = ROUTE_COLORS[idx % ROUTE_COLORS.length];
      ctx.strokeStyle = color;
      ctx.lineWidth = 2.5;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.beginPath();
      route.points.forEach((pt, i) => {
        const { x, y } = toCanvas(pt.latitude, pt.longitude);
        if (i === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      });
      ctx.stroke();
    });
  }, [routes, selectedPlayerId, allPoints.length]);

  return (
    <div className="rounded-2xl border border-emerald-500/30 bg-[#0d2219] p-4 space-y-3">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-bold text-white">🗺️ GPS 활동 히트맵 & 이동 동선</h3>
        <span className="text-xs font-semibold text-emerald-400">
          좌표 {allPoints.length}개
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
        {allPoints.length === 0 && (
          <div className="absolute inset-0 flex flex-col items-center justify-center bg-slate-950/55 text-center px-4">
            <p className="text-xs text-slate-200 font-medium">
              아직 수집된 GPS 경로가 없습니다.
            </p>
            <p className="text-[11px] text-slate-400 mt-1">
              갤럭시워치 실시간 연동 또는 애플워치(Strava / GPX) 업로드 시 자동으로 코트에 맞춰 그려집니다.
            </p>
          </div>
        )}
      </div>
    </div>
  );
};
