import React, { useMemo, useState } from 'react';
import { EventType, MatchEvent } from '../types';

interface MatchTimelineChartProps {
  events: MatchEvent[];
  durationMinutes: number;
}

const SERIES: { type: EventType; code: string; label: string; color: string }[] = [
  { type: 'POST', code: 'P', label: '🥅 골대 (P)', color: '#F59E0B' },
  { type: 'GOAL', code: 'G', label: '⚽ 골 (G)', color: '#10B981' },
  { type: 'ASSIST', code: 'A', label: '🅰️ 어시 (A)', color: '#38BDF8' },
  { type: 'MISTAKE', code: 'T', label: '⚠️ 실수 (T)', color: '#F43F5E' },
];

export const MatchTimelineChart: React.FC<MatchTimelineChartProps> = ({
  events,
  durationMinutes,
}) => {
  const [mode, setMode] = useState<'interval' | 'cumulative'>('interval');
  const [activeTypes, setActiveTypes] = useState<Record<EventType, boolean>>({
    POST: true,
    GOAL: true,
    ASSIST: false,
    MISTAKE: false,
  });

  const toggleType = (t: EventType) => {
    setActiveTypes((prev) => ({ ...prev, [t]: !prev[t] }));
  };

  const { buckets, maxVal } = useMemo(() => {
    const totalMin = Math.max(5, durationMinutes || 15);
    const bucketSizeMin = totalMin <= 10 ? 2 : totalMin <= 20 ? 3 : 5;
    const count = Math.ceil(totalMin / bucketSizeMin);

    const list = Array.from({ length: count }, (_, i) => {
      const startMin = i * bucketSizeMin;
      const endMin = Math.min(totalMin, (i + 1) * bucketSizeMin);
      return {
        label: `${startMin}-${endMin}분`,
        counts: { GOAL: 0, ASSIST: 0, MISTAKE: 0, POST: 0 } as Record<EventType, number>,
      };
    });

    events.forEach((ev) => {
      const min = Math.floor((ev.timestampSec || 0) / 60);
      const idx = Math.min(list.length - 1, Math.max(0, Math.floor(min / bucketSizeMin)));
      list[idx].counts[ev.type] = (list[idx].counts[ev.type] || 0) + 1;
    });

    if (mode === 'cumulative') {
      const running: Record<EventType, number> = { GOAL: 0, ASSIST: 0, MISTAKE: 0, POST: 0 };
      list.forEach((b) => {
        (Object.keys(running) as EventType[]).forEach((k) => {
          running[k] += b.counts[k];
          b.counts[k] = running[k];
        });
      });
    }

    let highest = 1;
    list.forEach((b) => {
      SERIES.forEach((s) => {
        if (activeTypes[s.type] && b.counts[s.type] > highest) {
          highest = b.counts[s.type];
        }
      });
    });

    return { buckets: list, maxVal: Math.max(2, highest) };
  }, [events, durationMinutes, mode, activeTypes]);

  const postTotal = events.filter((e) => e.type === 'POST').length;

  // SVG dimensions
  const W = 340;
  const H = 170;
  const padL = 28;
  const padR = 14;
  const padT = 16;
  const padB = 28;
  const plotW = W - padL - padR;
  const plotH = H - padT - padB;

  const getX = (i: number) =>
    buckets.length <= 1 ? padL + plotW / 2 : padL + (i / (buckets.length - 1)) * plotW;
  const getY = (val: number) => padT + plotH - (val / maxVal) * plotH;

  return (
    <div className="rounded-2xl bg-slate-900 border border-slate-800 p-4 space-y-3">
      <div className="flex items-center justify-between gap-2">
        <div>
          <h3 className="text-sm font-bold text-white">📈 시간대별 경기 흐름 (골대·득점 그래프)</h3>
          <p className="text-[11px] text-amber-400 font-semibold mt-0.5">
            🥅 총 골대 강타: {postTotal}회
          </p>
        </div>

        <div className="flex rounded-lg bg-slate-950 p-0.5 border border-slate-800 text-[10px] font-bold">
          <button
            onClick={() => setMode('interval')}
            className={`px-2 py-1 rounded-md ${
              mode === 'interval' ? 'bg-amber-500 text-slate-950' : 'text-slate-400'
            }`}
          >
            구간별
          </button>
          <button
            onClick={() => setMode('cumulative')}
            className={`px-2 py-1 rounded-md ${
              mode === 'cumulative' ? 'bg-amber-500 text-slate-950' : 'text-slate-400'
            }`}
          >
            누적
          </button>
        </div>
      </div>

      {/* Series Filter Pills */}
      <div className="flex flex-wrap gap-1.5">
        {SERIES.map((s) => {
          const on = activeTypes[s.type];
          return (
            <button
              key={s.type}
              onClick={() => toggleType(s.type)}
              className={`px-2.5 py-1 rounded-full text-[11px] font-bold border transition ${
                on ? 'text-slate-950' : 'bg-slate-950 text-slate-400 border-slate-800'
              }`}
              style={
                on
                  ? { backgroundColor: s.color, borderColor: s.color }
                  : undefined
              }
            >
              {s.label}
            </button>
          );
        })}
      </div>

      {/* Responsive SVG Line Chart */}
      <div className="w-full rounded-xl bg-slate-950 border border-slate-800/80 p-2">
        <svg viewBox={`0 0 ${W} ${H}`} className="w-full h-44 overflow-visible">
          {/* Horizontal grid lines */}
          {[0, 0.5, 1].map((ratio, idx) => {
            const val = Math.round(maxVal * ratio);
            const y = getY(maxVal * ratio);
            return (
              <g key={idx}>
                <line
                  x1={padL}
                  y1={y}
                  x2={W - padR}
                  y2={y}
                  stroke="#1e293b"
                  strokeDasharray="3 3"
                  strokeWidth="1"
                />
                <text
                  x={padL - 6}
                  y={y + 3}
                  textAnchor="end"
                  fill="#64748b"
                  fontSize="9"
                  fontFamily="monospace"
                >
                  {val}
                </text>
              </g>
            );
          })}

          {/* X-axis labels */}
          {buckets.map((b, i) => (
            <text
              key={b.label}
              x={getX(i)}
              y={H - 8}
              textAnchor="middle"
              fill="#94a3b8"
              fontSize="9"
            >
              {b.label}
            </text>
          ))}

          {/* Lines & Data Points */}
          {SERIES.filter((s) => activeTypes[s.type]).map((s) => {
            const pts = buckets.map((b, i) => `${getX(i)},${getY(b.counts[s.type])}`).join(' ');
            return (
              <g key={s.type}>
                <polyline
                  fill="none"
                  stroke={s.color}
                  strokeWidth="2.5"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  points={pts}
                />
                {buckets.map((b, i) => {
                  const v = b.counts[s.type];
                  return (
                    <g key={i}>
                      <circle
                        cx={getX(i)}
                        cy={getY(v)}
                        r={v > 0 ? 4 : 2.5}
                        fill={s.color}
                        stroke="#020617"
                        strokeWidth="1.5"
                      />
                      {v > 0 && (
                        <text
                          x={getX(i)}
                          y={getY(v) - 7}
                          textAnchor="middle"
                          fill={s.color}
                          fontSize="9"
                          fontWeight="bold"
                        >
                          {v}
                        </text>
                      )}
                    </g>
                  );
                })}
              </g>
            );
          })}
        </svg>
      </div>
    </div>
  );
};
