import React, { useEffect, useState } from 'react';
import { Play, Users, Clock, ArrowRight, Sparkles } from 'lucide-react';

interface HomePageProps {
  onEnterRoom: (code: string) => void;
}

interface RecentRoomSummary {
  code: string;
  updatedAt: number;
  playerCount: number;
  teamCount: number;
  elapsedTimeSeconds: number;
}

export const HomePage: React.FC<HomePageProps> = ({ onEnterRoom }) => {
  const [hostName, setHostName] = useState('');
  const [totalPlayers, setTotalPlayers] = useState(10);
  const [teamCount, setTeamCount] = useState(2);
  const [durationMin, setDurationMin] = useState(15);
  const [joinCode, setJoinCode] = useState('');
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [recentRooms, setRecentRooms] = useState<RecentRoomSummary[]>([]);

  useEffect(() => {
    fetch('/api/rooms')
      .then((r) => r.json())
      .then((d) => setRecentRooms(d.rooms || []))
      .catch(() => {});
  }, []);

  const handleCreateRoom = async (e: React.FormEvent) => {
    e.preventDefault();
    setCreating(true);
    setError(null);
    try {
      const res = await fetch('/api/rooms', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          hostName: hostName.trim() || '방장',
          totalPlayers,
          teamCount,
          gameDurationMinutes: durationMin,
          isRandomAssignment: true,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || '방 생성 실패');
      onEnterRoom(data.code);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setCreating(false);
    }
  };

  const handleJoinByCode = (e: React.FormEvent) => {
    e.preventDefault();
    const clean = joinCode.trim().toUpperCase();
    if (clean.length < 4) {
      setError('4자리 방 코드를 입력해 주세요.');
      return;
    }
    onEnterRoom(clean);
  };

  return (
    <div className="min-h-screen bg-[#090d16] text-slate-100 px-4 py-8">
      <div className="max-w-md mx-auto space-y-6">
        {/* Hero Header */}
        <div className="text-center space-y-2">
          <div className="inline-flex items-center gap-1.5 rounded-full bg-emerald-500/15 border border-emerald-500/30 px-3 py-1 text-xs font-bold text-emerald-400">
            <Sparkles className="w-3.5 h-3.5" /> FUTSAL WATCH v2.0
          </div>
          <h1 className="text-3xl font-black tracking-tight text-white">
            ⚽ 풋살 워치 라이브
          </h1>
          <p className="text-xs text-slate-400 leading-relaxed">
            링크 하나로 참가자 자동 등록 · 갤럭시/애플워치 거리·심박·히트맵 집계 · 방장 워치 원터치 골/어시 기록
          </p>
        </div>

        {error && (
          <div className="rounded-xl bg-red-500/15 border border-red-500/40 px-3.5 py-2.5 text-xs font-semibold text-red-300">
            {error}
          </div>
        )}

        {/* Create New Match Room */}
        <form
          onSubmit={handleCreateRoom}
          className="rounded-2xl bg-slate-900/90 border border-slate-800 p-5 space-y-4 shadow-xl"
        >
          <h2 className="text-base font-bold text-white flex items-center gap-2">
            <Play className="w-4 h-4 text-emerald-400" /> 새 풋살 경기 방 만들기 (방장)
          </h2>

          <div>
            <label className="text-xs font-semibold text-slate-400 block mb-1.5">
              방장 이름 (본인)
            </label>
            <input
              type="text"
              value={hostName}
              onChange={(e) => setHostName(e.target.value)}
              placeholder="예: 홍길동 (미입력 시 '방장')"
              className="w-full rounded-xl bg-slate-950 border border-slate-700 px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-emerald-500"
            />
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <div className="rounded-xl bg-slate-950 border border-slate-800 p-3">
              <div className="text-[11px] text-slate-400 flex items-center gap-1 mb-1">
                <Users className="w-3 h-3" /> 총 인원
              </div>
              <input
                type="number"
                min={4}
                max={24}
                value={totalPlayers}
                onChange={(e) => setTotalPlayers(Number(e.target.value))}
                className="w-full bg-transparent text-lg font-black text-emerald-400 focus:outline-none"
              />
            </div>

            <div className="rounded-xl bg-slate-950 border border-slate-800 p-3">
              <div className="text-[11px] text-slate-400 mb-1">팀 수</div>
              <select
                value={teamCount}
                onChange={(e) => setTeamCount(Number(e.target.value))}
                className="w-full bg-transparent text-lg font-black text-sky-400 focus:outline-none"
              >
                <option value={2} className="bg-slate-900">2팀</option>
                <option value={3} className="bg-slate-900">3팀</option>
                <option value={4} className="bg-slate-900">4팀</option>
              </select>
            </div>

            <div className="rounded-xl bg-slate-950 border border-slate-800 p-3">
              <div className="text-[11px] text-slate-400 flex items-center gap-1 mb-1">
                <Clock className="w-3 h-3" /> 경기(분)
              </div>
              <input
                type="number"
                min={5}
                max={90}
                step={5}
                value={durationMin}
                onChange={(e) => setDurationMin(Number(e.target.value))}
                className="w-full bg-transparent text-lg font-black text-amber-400 focus:outline-none"
              />
            </div>
          </div>

          <p className="text-[11px] text-slate-400">
            💡 빈 자리는 손흥민·이강인 등 한국 축구선수 이름으로 자동 채워지며, 초대 링크로 친구가 들어오면 자동으로 이름이 교체됩니다.
          </p>

          <button
            type="submit"
            disabled={creating}
            className="w-full rounded-xl bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-black text-sm py-3.5 transition shadow-lg shadow-emerald-500/20"
          >
            {creating ? '방 생성 중...' : '초대 링크 방 만들기 🚀'}
          </button>
        </form>

        {/* Join Existing Room by Code */}
        <form
          onSubmit={handleJoinByCode}
          className="rounded-2xl bg-slate-900/70 border border-slate-800 p-4 space-y-3"
        >
          <h2 className="text-sm font-bold text-slate-200">방 코드로 바로 입장</h2>
          <div className="flex gap-2">
            <input
              type="text"
              maxLength={6}
              value={joinCode}
              onChange={(e) => setJoinCode(e.target.value.toUpperCase())}
              placeholder="방 코드 4자리 (예: K7M2)"
              className="flex-1 rounded-xl bg-slate-950 border border-slate-700 px-3.5 py-2.5 text-sm font-mono font-bold tracking-widest uppercase text-white focus:outline-none focus:border-sky-500"
            />
            <button
              type="submit"
              className="rounded-xl bg-sky-500 hover:bg-sky-400 text-slate-950 font-bold text-sm px-4 flex items-center gap-1"
            >
              입장 <ArrowRight className="w-4 h-4" />
            </button>
          </div>
        </form>

        {/* Recent Rooms */}
        {recentRooms.length > 0 && (
          <div className="space-y-2">
            <h3 className="text-xs font-bold text-slate-500 px-1">최근 열린 경기 방</h3>
            <div className="space-y-2">
              {recentRooms.map((r) => (
                <button
                  key={r.code}
                  onClick={() => onEnterRoom(r.code)}
                  className="w-full flex items-center justify-between rounded-xl bg-slate-900/60 hover:bg-slate-800/80 border border-slate-800 px-4 py-3 text-left transition"
                >
                  <div>
                    <span className="font-mono font-black text-emerald-400 mr-2">{r.code}</span>
                    <span className="text-xs text-slate-300">
                      {r.teamCount}팀 · {r.playerCount}명
                    </span>
                  </div>
                  <span className="text-xs font-mono text-slate-400">
                    {String(Math.floor(r.elapsedTimeSeconds / 60)).padStart(2, '0')}:
                    {String(r.elapsedTimeSeconds % 60).padStart(2, '0')}
                  </span>
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
