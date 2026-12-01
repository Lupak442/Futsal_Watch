import React, { useMemo, useState } from 'react';
import { EventType, MatchEvent } from '../types';

interface MatchTimelineChartProps {
  events: MatchEvent[];
  durationMinutes: number;
}

const STAT_TABS: { type: EventType; label: string; unit: string }[] = [
  { type: 'POST', label: '🥅 골대 (P)', unit: '회' },
  { type: 'GOAL', label: '⚽ 골 (G)', unit: '골' },
  { type: 'ASSIST', label: '🅰️ 어시 (A)', unit: '어시' },
  { type: 'MISTAKE', label: '⚠️ 실수 (T)', unit: '회' },
];

const PLAYER_COLORS = [
  '#F59E0B', // Amber
  '#10B981', // Emerald
  '#38BDF8', // Sky
  '#F43F5E', // Rose
  '#A855F7', // Purple
  '#FB923C', // Orange
  '#2DD4BF', // Teal
  '#E879F9', // Fuchsia
];

export const MatchTimelineChart: React.FC<MatchTimelineChartProps> = ({
  events,
  durationMinutes,
}) => {
  const [selectedStat, setSelectedStat] = useState<EventType>('POST');
  const [mode, setMode] = useState<'interval' | 'cumulative'>('cumulative');

  const { buckets, playerSeries, maxVal, totalCount } = useMemo(() => {
    const totalMin = Math.max(5, durationMinutes || 15);
    const bucketSizeMin = totalMin <= 10 ? 2 : totalMin <= 20 ? 3 : 5;
    const bucketCount = Math.ceil(totalMin / bucketSizeMin);

    const labels = Array.from({ length: bucketCount }, (_, i) => {
      const startMin = i * bucketSizeMin;
      const endMin = Math.min(totalMin, (i + 1) * bucketSizeMin);
      return `${startMin}-${endMin}분`;
    });

    // Collect events for the selected stat (including linked assists when viewing ASSIST)
    const perPlayer = new Map<string, { id: string; name: string; counts: number[]; total: number }>();

    const addHit = (playerId: string, playerName: string, timestampSec: number) => {
      const min = Math.floor((timestampSec || 0) / 60);
      const idx = Math.min(bucketCount - 1, Math.max(0, Math.floor(min / bucketSizeMin)));
      if (!perPlayer.has(playerId)) {
        perPlayer.set(playerId, {
          id: playerId,
          name: playerName,
          counts: Array(bucketCount).fill(0),
          total: 0,
        });
      }
      const entry = perPlayer.get(playerId)!;
      entry.counts[idx] += 1;
      entry.total += 1;
    };

    events.forEach((ev) => {
      if (selectedStat === 'ASSIST') {
        if (ev.type === 'ASSIST') {
          addHit(ev.playerId, ev.playerName, ev.timestampSec);
        } else if (ev.type === 'GOAL' && ev.assistPlayerId && ev.assistPlayerName) {
          addHit(ev.assistPlayerId, ev.assistPlayerName, ev.timestampSec);
        }
      } else if (ev.type === selectedStat) {
        addHit(ev.playerId, ev.playerName, ev.timestampSec);
      }
    });

    const series = [...perPlayer.values()]
      .sort((a, b) => b.total - a.total)
      .map((entry, idx) => {
        const values =
          mode === 'cumulative'
            ? entry.counts.reduce<number[]>((acc, v, i) => {
                acc.push((i > 0 ? acc[i - 1] : 0) + v);
                return acc;
              }, [])
            : entry.counts;
        return {
          ...entry,
          values,
          color: PLAYER_COLORS[idx % PLAYER_COLORS.length],
        };
      });

    let highest = 2;
    series.forEach((s) => {
      s.values.forEach((v) => {
        if (v > highest) highest = v;
      });
    });

    const sum = series.reduce((acc, s) => acc + s.total, 0);
    return { buckets: labels, playerSeries: series, maxVal: highest, totalCount: sum };
  }, [events, durationMinutes, selectedStat, mode]);

  const activeTab = STAT_TABS.find((t) => t.type === selectedStat) || STAT_TABS[0];

  const W = 340;
  const H = 175;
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
          <h3 className="text-sm font-bold text-white">📈 선수별 시간대 꺾은선 그래프</h3>
          <p className="text-[11px] text-amber-400 font-semibold mt-0.5">
            {activeTab.label} 총 {totalCount}
            {activeTab.unit} · 선수별 고유 색상 비교
          </p>
        </div>

        <div className="flex rounded-lg bg-slate-950 p-0.5 border border-slate-800 text-[10px] font-bold">
          <button
            onClick={() => setMode('cumulative')}
            className={`px-2 py-1 rounded-md ${
              mode === 'cumulative' ? 'bg-amber-500 text-slate-950' : 'text-slate-400'
            }`}
          >
            누적
          </button>
          <button
            onClick={() => setMode('interval')}
            className={`px-2 py-1 rounded-md ${
              mode === 'interval' ? 'bg-amber-500 text-slate-950' : 'text-slate-400'
            }`}
          >
            구간별
          </button>
        </div>
      </div>

      {/* Stat Selector Tabs */}
      <div className="grid grid-cols-4 gap-1.5">
        {STAT_TABS.map((t) => (
          <button
            key={t.type}
            onClick={() => setSelectedStat(t.type)}
            className={`py-1.5 rounded-xl text-[11px] font-bold border transition ${
              selectedStat === t.type
                ? 'bg-emerald-500 text-slate-950 border-emerald-400'
                : 'bg-slate-950 text-slate-400 border-slate-800 hover:text-white'
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {/* Player Color Legend */}
      {playerSeries.length > 0 && (
        <div className="flex flex-wrap gap-1.5">
          {playerSeries.map((s) => (
            <span
              key={s.id}
              className="inline-flex items-center gap-1.5 rounded-full bg-slate-950 border border-slate-800 px-2.5 py-0.5 text-[11px] font-bold text-slate-200"
            >
              <span
                className="w-2.5 h-2.5 rounded-full inline-block"
                style={{ backgroundColor: s.color }}
              />
              {s.name} ({s.total})
            </span>
          ))}
        </div>
      )}

      {/* Responsive SVG Multi-Player Line Chart */}
      <div className="w-full rounded-xl bg-slate-950 border border-slate-800/80 p-2 relative">
        <svg viewBox={`0 0 ${W} ${H}`} className="w-full h-44 overflow-visible">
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

          {buckets.map((label, i) => (
            <text
              key={label}
              x={getX(i)}
              y={H - 8}
              textAnchor="middle"
              fill="#94a3b8"
              fontSize="9"
            >
              {label}
            </text>
          ))}

          {playerSeries.map((s, sIdx) => {
            // Slight vertical jitter (0~2px) when multiple players share exact value so lines stay visible
            const offset = (sIdx % 3 - 1) * 1.5;
            const pts = s.values.map((v, i) => `${getX(i)},${getY(v) + offset}`).join(' ');
            return (
              <g key={s.id}>
                <polyline
                  fill="none"
                  stroke={s.color}
                  strokeWidth="2.5"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  points={pts}
                />
                {s.values.map((v, i) => (
                  <g key={i}>
                    <circle
                      cx={getX(i)}
                      cy={getY(v) + offset}
                      r={v > 0 ? 4 : 2.2}
                      fill={s.color}
                      stroke="#020617"
                      strokeWidth="1.5"
                    />
                    {v > 0 && (
                      <text
                        x={getX(i)}
                        y={getY(v) + offset - 7}
                        textAnchor="middle"
                        fill={s.color}
                        fontSize="9"
                        fontWeight="bold"
                      >
                        {v}
                      </text>
                    )}
                  </g>
                ))}
              </g>
            );
          })}
        </svg>

        {playerSeries.length === 0 && (
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <span className="text-xs text-slate-500">
              아직 {activeTab.label} 기록이 없습니다.
            </span>
          </div>
        )}
      </div>
    </div>
  );
};
