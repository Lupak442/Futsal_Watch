import React from 'react';
import { MatchRoom, Player } from '../types';
import { Trophy, RotateCcw } from 'lucide-react';

interface MatchAwardsCardProps {
  room: MatchRoom;
  onReopenMatch: () => void;
}

function getTopWinners(players: Player[], getScore: (p: Player) => number): { names: string; value: number } | null {
  const maxVal = Math.max(0, ...players.map(getScore));
  if (maxVal <= 0) return null;
  const winners = players.filter((p) => getScore(p) === maxVal).map((p) => p.name);
  return { names: winners.join(', '), value: maxVal };
}

export const MatchAwardsCard: React.FC<MatchAwardsCardProps> = ({ room, onReopenMatch }) => {
  const topScorer = getTopWinners(room.players, (p) => p.goals);
  const topAssister = getTopWinners(room.players, (p) => p.assists);
  const topPost = getTopWinners(room.players, (p) => p.posts || 0);
  const topMistake = getTopWinners(room.players, (p) => p.mistakes);
  const topDistance = getTopWinners(room.players, (p) => Math.round(p.distanceMeters));

  // Best Duo: most frequent (assistPlayerName -> playerName) linked goal pair
  const duoMap = new Map<string, number>();
  room.eventLogs.forEach((ev) => {
    if (ev.type === 'GOAL' && ev.assistPlayerName) {
      const key = `${ev.assistPlayerName} ➔ ${ev.playerName}`;
      duoMap.set(key, (duoMap.get(key) || 0) + 1);
    }
  });
  let bestDuo: { pair: string; count: number } | null = null;
  duoMap.forEach((count, pair) => {
    if (!bestDuo || count > bestDuo.count) {
      bestDuo = { pair, count };
    }
  });

  const awards = [
    {
      emoji: '⚽',
      title: '득점왕',
      winner: topScorer ? topScorer.names : '기록 없음',
      stat: topScorer ? `${topScorer.value}골` : '-',
      accent: 'border-emerald-500/50 bg-emerald-500/10 text-emerald-300',
    },
    {
      emoji: '🅰️',
      title: '어시왕',
      winner: topAssister ? topAssister.names : '기록 없음',
      stat: topAssister ? `${topAssister.value}어시` : '-',
      accent: 'border-sky-500/50 bg-sky-500/10 text-sky-300',
    },
    {
      emoji: '🤝',
      title: '최고의 듀오',
      winner: bestDuo ? (bestDuo as { pair: string; count: number }).pair : '합작골 없음',
      stat: bestDuo ? `${(bestDuo as { pair: string; count: number }).count}합작` : '-',
      accent: 'border-violet-500/50 bg-violet-500/10 text-violet-300',
    },
    {
      emoji: '🥅',
      title: '골대왕',
      winner: topPost ? topPost.names : '기록 없음',
      stat: topPost ? `${topPost.value}회` : '-',
      accent: 'border-amber-500/50 bg-amber-500/10 text-amber-300',
    },
    {
      emoji: '⚠️',
      title: '실수왕',
      winner: topMistake ? topMistake.names : '기록 없음',
      stat: topMistake ? `${topMistake.value}회` : '-',
      accent: 'border-rose-500/50 bg-rose-500/10 text-rose-300',
    },
    {
      emoji: '🏃',
      title: '철강왕 (뛴 거리)',
      winner: topDistance ? topDistance.names : '워치 대기',
      stat: topDistance ? `${(topDistance.value / 1000).toFixed(2)} km` : '-',
      accent: 'border-cyan-500/50 bg-cyan-500/10 text-cyan-300',
    },
  ];

  return (
    <section className="rounded-2xl bg-gradient-to-br from-amber-500/15 via-slate-900 to-emerald-500/10 border border-amber-400/40 p-4 space-y-4 shadow-2xl">
      <div className="flex items-center justify-between">
        <div className="flex items-center gap-2">
          <Trophy className="w-5 h-5 text-amber-400" />
          <div>
            <h2 className="text-base font-black text-white">🏆 오늘의 풋살 어워즈</h2>
            <p className="text-[11px] text-amber-300/90">
              총 {room.settings.currentQuarter}쿼터 경기 종료! 오늘의 주인공들입니다.
            </p>
          </div>
        </div>
        <button
          onClick={onReopenMatch}
          className="flex items-center gap-1 rounded-lg bg-slate-800 hover:bg-slate-700 px-2.5 py-1.5 text-[11px] font-bold text-slate-200"
        >
          <RotateCcw className="w-3 h-3" /> 경기 재개
        </button>
      </div>

      <div className="grid grid-cols-2 gap-2.5">
        {awards.map((a) => (
          <div
            key={a.title}
            className={`rounded-xl border p-3 space-y-1 ${a.accent}`}
          >
            <div className="flex items-center justify-between text-[11px] font-bold">
              <span>{a.emoji} {a.title}</span>
              <span className="font-mono">{a.stat}</span>
            </div>
            <div className="text-sm font-black text-white truncate">{a.winner}</div>
          </div>
        ))}
      </div>

      {room.quarterHistory && room.quarterHistory.length > 0 && (
        <div className="pt-2 border-t border-slate-800 space-y-1.5">
          <div className="text-[11px] font-bold text-slate-400">쿼터별 스코어 요약</div>
          <div className="flex flex-wrap gap-1.5">
            {room.quarterHistory.map((q) => (
              <div
                key={q.quarter}
                className="rounded-lg bg-slate-950 border border-slate-800 px-2.5 py-1 text-[11px] text-slate-200 font-mono"
              >
                <span className="text-emerald-400 font-bold mr-1.5">{q.quarter}Q</span>
                {q.scores.map((s) => `${s.teamName.slice(0, 2)} ${s.goals}`).join(' : ')}
              </div>
            ))}
          </div>
        </div>
      )}
    </section>
  );
};
