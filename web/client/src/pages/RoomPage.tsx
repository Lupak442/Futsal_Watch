import React, { useEffect, useState } from 'react';
import { io, Socket } from 'socket.io-client';
import { EventType, MatchRoom } from '../types';
import { PitchHeatmap } from '../components/PitchHeatmap';
import { WatchSyncPanel } from '../components/WatchSyncPanel';
import { MatchTimelineChart } from '../components/MatchTimelineChart';
import {
  Check,
  Heart,
  Pause,
  Play,
  Radio,
  RotateCcw,
  Share2,
  Shuffle,
  Undo2,
  UserPlus,
  Home,
} from 'lucide-react';

interface RoomPageProps {
  roomCode: string;
  onGoHome: () => void;
}

type TabKey = 'match' | 'ranking' | 'heatmap' | 'watch';

export const RoomPage: React.FC<RoomPageProps> = ({ roomCode, onGoHome }) => {
  const [room, setRoom] = useState<MatchRoom | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<TabKey>('match');
  const [joinName, setJoinName] = useState('');
  const [joinedBanner, setJoinedBanner] = useState<string | null>(null);
  const [copiedInvite, setCopiedInvite] = useState(false);
  const [stravaConfigured, setStravaConfigured] = useState(false);

  const fetchRoom = async () => {
    try {
      const res = await fetch(`/api/rooms/${roomCode}`);
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || '방을 불러올 수 없습니다.');
      setRoom(data);
      setError(null);
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchRoom();
    fetch('/api/health')
      .then((r) => r.json())
      .then((d) => setStravaConfigured(Boolean(d.stravaConfigured)))
      .catch(() => {});

    const socket: Socket = io(window.location.origin, {
      transports: ['websocket', 'polling'],
    });

    socket.on('connect', () => {
      socket.emit('room:subscribe', roomCode);
    });
    socket.on('room:state', (updated: MatchRoom) => {
      setRoom(updated);
      setLoading(false);
    });
    socket.on('match:ended', () => {
      setJoinedBanner('🔔 경기 시간이 종료되었습니다!');
      if (navigator.vibrate) navigator.vibrate([300, 150, 300, 150, 500]);
    });

    return () => {
      socket.disconnect();
    };
  }, [roomCode]);

  const postAction = async (path: string, body?: object) => {
    await fetch(`/api/rooms/${roomCode}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
    });
  };

  const handleJoin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!joinName.trim()) return;
    const res = await fetch(`/api/rooms/${roomCode}/join`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: joinName.trim() }),
    });
    const data = await res.json();
    if (res.ok) {
      setJoinedBanner(`✅ '${data.player.name}'님이 경기 명단에 자동 등록되었습니다!`);
      setJoinName('');
      setTimeout(() => setJoinedBanner(null), 3000);
    }
  };

  const handleCopyInvite = async () => {
    const inviteUrl = `${window.location.origin}/room/${roomCode}`;
    try {
      await navigator.clipboard.writeText(inviteUrl);
      setCopiedInvite(true);
      setTimeout(() => setCopiedInvite(false), 2000);
    } catch {
      window.prompt('초대 링크를 복사해 카톡에 공유하세요:', inviteUrl);
    }
  };

  if (loading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-[#090d16] text-slate-300 text-sm">
        경기 방 불러오는 중...
      </div>
    );
  }

  if (error || !room) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center bg-[#090d16] px-4 text-center space-y-4">
        <p className="text-red-400 font-bold">{error || '방을 찾을 수 없습니다.'}</p>
        <button
          onClick={onGoHome}
          className="rounded-xl bg-slate-800 px-4 py-2 text-sm font-bold text-white"
        >
          홈으로 돌아가기
        </button>
      </div>
    );
  }

  const targetSec = (room.settings.gameDurationMinutes || 15) * 60;
  const elapsed = room.elapsedTimeSeconds || 0;
  const remaining = Math.max(0, targetSec - elapsed);
  const fmt = (sec: number) =>
    `${String(Math.floor(sec / 60)).padStart(2, '0')}:${String(sec % 60).padStart(2, '0')}`;

  const sortedByDistance = [...room.players].sort(
    (a, b) => b.distanceMeters - a.distanceMeters || b.goals - a.goals
  );

  const watchBadgeLabel = (src: string | null) => {
    switch (src) {
      case 'WEAR_OS':
        return '⌚ 갤럭시';
      case 'APPLE_STRAVA':
        return '🍎 Strava';
      case 'APPLE_SHORTCUT':
        return '🍎 단축어';
      case 'APPLE_GPX':
        return '🍎 GPX';
      default:
        return null;
    }
  };

  return (
    <div className="min-h-screen bg-[#090d16] text-slate-100 pb-20">
      {/* Top App Bar */}
      <header className="sticky top-0 z-20 backdrop-blur-md bg-[#090d16]/90 border-b border-slate-800/80 px-4 py-3">
        <div className="max-w-lg mx-auto flex items-center justify-between">
          <div className="flex items-center gap-2">
            <button
              onClick={onGoHome}
              className="p-1.5 rounded-lg bg-slate-800/80 hover:bg-slate-700 text-slate-300"
              title="홈으로"
            >
              <Home className="w-4 h-4" />
            </button>
            <div>
              <div className="text-[10px] text-slate-400 font-semibold">방 코드</div>
              <div className="text-sm font-black font-mono tracking-wider text-emerald-400">
                {room.code}
              </div>
            </div>
          </div>

          <button
            onClick={handleCopyInvite}
            className="flex items-center gap-1.5 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-bold text-xs px-3.5 py-2 transition"
          >
            {copiedInvite ? <Check className="w-3.5 h-3.5" /> : <Share2 className="w-3.5 h-3.5" />}
            {copiedInvite ? '초대 링크 복사됨!' : '카톡 초대 링크 복사'}
          </button>
        </div>
      </header>

      <main className="max-w-lg mx-auto px-4 pt-4 space-y-4">
        {joinedBanner && (
          <div className="rounded-xl bg-emerald-500/20 border border-emerald-500/40 px-3.5 py-2.5 text-xs font-bold text-emerald-300 text-center">
            {joinedBanner}
          </div>
        )}

        {/* Quick Name Join Bar (for invited friends) */}
        <form
          onSubmit={handleJoin}
          className="rounded-2xl bg-slate-900/90 border border-slate-800 p-3 flex items-center gap-2"
        >
          <UserPlus className="w-4 h-4 text-sky-400 shrink-0 ml-1" />
          <input
            type="text"
            value={joinName}
            onChange={(e) => setJoinName(e.target.value)}
            placeholder="내 이름 입력하면 명단에 자동 등록!"
            className="flex-1 bg-transparent text-xs text-white placeholder-slate-500 focus:outline-none"
          />
          <button
            type="submit"
            className="rounded-lg bg-sky-500 hover:bg-sky-400 text-slate-950 font-bold text-xs px-3 py-1.5 shrink-0"
          >
            참가
          </button>
        </form>

        {/* Live Match Timer + Scoreboard Card */}
        <section className="rounded-2xl bg-gradient-to-b from-slate-900 to-slate-950 border border-slate-800 p-4 space-y-4 shadow-xl">
          <div className="flex items-center justify-between">
            <div>
              <span className="text-[11px] font-bold text-slate-400">
                경기 시간 ({room.settings.gameDurationMinutes}분 · 남은 {fmt(remaining)})
              </span>
              <div
                className={`text-4xl font-black font-mono tracking-tight ${
                  room.isTimerRunning ? 'text-emerald-400' : 'text-white'
                }`}
              >
                {fmt(elapsed)}
              </div>
            </div>

            <div className="flex items-center gap-2">
              <button
                onClick={() => postAction('/timer', { action: 'TOGGLE' })}
                className={`rounded-xl px-4 py-2.5 font-bold text-xs flex items-center gap-1.5 transition ${
                  room.isTimerRunning
                    ? 'bg-amber-500 text-slate-950'
                    : 'bg-emerald-500 text-slate-950'
                }`}
              >
                {room.isTimerRunning ? (
                  <>
                    <Pause className="w-4 h-4" /> 일시정지
                  </>
                ) : (
                  <>
                    <Play className="w-4 h-4" /> 경기 시작
                  </>
                )}
              </button>
              <button
                onClick={() => postAction('/timer', { action: 'RESET' })}
                className="rounded-xl bg-slate-800 hover:bg-slate-700 p-2.5 text-slate-300"
                title="리셋"
              >
                <RotateCcw className="w-4 h-4" />
              </button>
            </div>
          </div>

          {/* Host On-Demand Watch Sync Button */}
          <div className="flex items-center justify-between rounded-xl bg-slate-900/90 border border-slate-800 px-3 py-2">
            <span className="text-[11px] text-slate-400">
              경기 종료 시 자동 전송 · 필요 시 지금 바로 가져오기
            </span>
            <button
              onClick={async () => {
                await postAction('/request-sync');
                setJoinedBanner('📡 연결된 워치에 뛴 거리·심박·히트맵 전송을 요청했습니다!');
                setTimeout(() => setJoinedBanner(null), 3000);
              }}
              className="flex items-center gap-1 rounded-lg bg-sky-500/20 hover:bg-sky-500/30 border border-sky-500/40 px-2.5 py-1 text-[11px] font-bold text-sky-300 shrink-0"
            >
              <Radio className="w-3 h-3" /> 워치 기록 가져오기
            </button>
          </div>

          {/* Scoreboard */}
          <div className="grid grid-cols-2 gap-2.5 pt-2 border-t border-slate-800/80">
            {room.teams.map((team) => {
              const members = room.players.filter((p) => p.teamId === team.id);
              const goals = members.reduce((s, p) => s + p.goals, 0);
              const assists = members.reduce((s, p) => s + p.assists, 0);
              return (
                <div
                  key={team.id}
                  className="rounded-xl bg-slate-900/90 border p-3 text-center"
                  style={{ borderColor: `${team.colorHex}55` }}
                >
                  <div
                    className="text-xs font-bold mb-1"
                    style={{ color: team.colorHex }}
                  >
                    {team.name}
                  </div>
                  <div className="text-3xl font-black text-white">{goals}</div>
                  <div className="text-[11px] text-slate-400 mt-0.5">어시스트 {assists}</div>
                </div>
              );
            })}
          </div>
        </section>

        {/* Navigation Tabs */}
        <div className="grid grid-cols-4 gap-1.5 rounded-2xl bg-slate-900 p-1.5 border border-slate-800">
          {(
            [
              ['match', '⚽ 기록·팀'],
              ['ranking', '🏃 거리·심박'],
              ['heatmap', '🗺️ 히트맵'],
              ['watch', '⌚ 워치연동'],
            ] as [TabKey, string][]
          ).map(([key, label]) => (
            <button
              key={key}
              onClick={() => setActiveTab(key)}
              className={`rounded-xl py-2 text-[11px] font-bold transition ${
                activeTab === key
                  ? 'bg-emerald-500 text-slate-950 shadow'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        {/* TAB 1: Teams & Fast Goal/Assist Recording */}
        {activeTab === 'match' && (
          <div className="space-y-4">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-slate-400">
                팀 구성 & 간편 골/어시 기록
              </span>
              <button
                onClick={() => postAction('/teams/shuffle')}
                className="flex items-center gap-1 rounded-lg bg-violet-500/20 hover:bg-violet-500/30 border border-violet-500/40 px-2.5 py-1 text-xs font-bold text-violet-300"
              >
                <Shuffle className="w-3.5 h-3.5" /> 팀 랜덤 섞기
              </button>
            </div>

            {room.teams.map((team) => {
              const members = room.players.filter((p) => p.teamId === team.id);
              return (
                <div
                  key={team.id}
                  className="rounded-2xl bg-slate-900 border border-slate-800 p-3.5 space-y-2.5"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-black" style={{ color: team.colorHex }}>
                      ● {team.name} ({members.length}명)
                    </span>
                  </div>
                  <div className="space-y-2">
                    {members.map((player) => (
                      <div
                        key={player.id}
                        className="flex items-center justify-between rounded-xl bg-slate-950/90 border border-slate-800/80 px-3 py-2"
                      >
                        <div className="min-w-0">
                          <div className="flex items-center gap-1.5">
                            <span className="text-sm font-bold text-white truncate">
                              {player.name}
                            </span>
                            {player.isAutoFilled && (
                              <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-800 text-slate-400">
                                기본
                              </span>
                            )}
                            {watchBadgeLabel(player.watchSource) && (
                              <span className="text-[10px] px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-300 font-semibold">
                                {watchBadgeLabel(player.watchSource)}
                              </span>
                            )}
                          </div>
                          <div className="text-[11px] text-slate-400 flex items-center gap-2 mt-0.5">
                            <span className="text-emerald-400 font-semibold">G {player.goals}</span>
                            <span className="text-sky-400 font-semibold">A {player.assists}</span>
                            <span className="text-rose-400 font-semibold">T {player.mistakes}</span>
                            <span className="text-amber-400 font-semibold">P {player.posts || 0}</span>
                            <span className="text-slate-300">
                              🏃 {(player.distanceMeters / 1000).toFixed(2)}km
                            </span>
                          </div>
                        </div>

                        <div className="flex items-center gap-1 shrink-0">
                          <button
                            onClick={() =>
                              postAction('/events', { playerId: player.id, type: 'GOAL' as EventType })
                            }
                            className="w-7 h-7 rounded-full bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-black text-xs"
                            title="골 (G)"
                          >
                            G
                          </button>
                          <button
                            onClick={() =>
                              postAction('/events', { playerId: player.id, type: 'ASSIST' as EventType })
                            }
                            className="w-7 h-7 rounded-full bg-sky-500 hover:bg-sky-400 text-slate-950 font-black text-xs"
                            title="어시스트 (A)"
                          >
                            A
                          </button>
                          <button
                            onClick={() =>
                              postAction('/events', { playerId: player.id, type: 'MISTAKE' as EventType })
                            }
                            className="w-7 h-7 rounded-full bg-rose-500 hover:bg-rose-400 text-white font-black text-xs"
                            title="실수 (T)"
                          >
                            T
                          </button>
                          <button
                            onClick={() =>
                              postAction('/events', { playerId: player.id, type: 'POST' as EventType })
                            }
                            className="w-7 h-7 rounded-full bg-amber-500 hover:bg-amber-400 text-slate-950 font-black text-xs"
                            title="골대 (P)"
                          >
                            P
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              );
            })}

            {/* Timeline Feed with Undo */}
            <div className="rounded-2xl bg-slate-900 border border-slate-800 p-4 space-y-2.5">
              <div className="flex items-center justify-between">
                <h3 className="text-xs font-bold text-slate-400">📜 실시간 골/어시 타임라인</h3>
                {room.eventLogs.length > 0 && (
                  <button
                    onClick={() => postAction('/events/undo')}
                    className="flex items-center gap-1 text-[11px] font-bold text-rose-400 hover:text-rose-300"
                  >
                    <Undo2 className="w-3.5 h-3.5" /> 방금 기록 취소
                  </button>
                )}
              </div>

              {room.eventLogs.length === 0 ? (
                <p className="text-xs text-slate-500">
                  아직 기록이 없습니다. 방장 워치나 위 버튼으로 골/어시를 기록해 보세요!
                </p>
              ) : (
                <div className="space-y-1.5">
                  {room.eventLogs.slice(0, 10).map((ev) => (
                    <div
                      key={ev.id}
                      className="flex items-center justify-between text-xs py-1 border-b border-slate-800/60 last:border-0"
                    >
                      <span className="font-mono text-slate-400">{fmt(ev.timestampSec)}</span>
                      <span className="font-bold text-white">
                        {ev.playerName}{' '}
                        <span
                          className={
                            ev.type === 'GOAL'
                              ? 'text-emerald-400'
                              : ev.type === 'ASSIST'
                                ? 'text-sky-400'
                                : ev.type === 'POST'
                                  ? 'text-amber-400'
                                  : 'text-rose-400'
                          }
                        >
                          {ev.type === 'GOAL'
                            ? '⚽ 골 (G)'
                            : ev.type === 'ASSIST'
                              ? '🅰️ 어시 (A)'
                              : ev.type === 'POST'
                                ? '🥅 골대 (P)'
                                : '⚠️ 실수 (T)'}
                        </span>
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Time-bucketed Line Chart (Goals / Posts / Assists / Mistakes) */}
            <MatchTimelineChart
              events={room.eventLogs}
              durationMinutes={room.settings.gameDurationMinutes}
            />
          </div>
        )}

        {/* TAB 2: Distance & Heart Rate Leaderboard */}
        {activeTab === 'ranking' && (
          <div className="rounded-2xl bg-slate-900 border border-slate-800 p-4 space-y-3">
            <h3 className="text-sm font-bold text-white">🏃 뛴 거리 & 심박수(맥박) 리더보드</h3>
            <div className="space-y-2">
              {sortedByDistance.map((p, idx) => (
                <div
                  key={p.id}
                  className="flex items-center justify-between rounded-xl bg-slate-950 border border-slate-800 px-3.5 py-2.5"
                >
                  <div className="flex items-center gap-3">
                    <span
                      className={`w-6 h-6 rounded-full flex items-center justify-center text-xs font-black ${
                        idx === 0
                          ? 'bg-amber-400 text-slate-950'
                          : idx === 1
                            ? 'bg-slate-300 text-slate-950'
                            : idx === 2
                              ? 'bg-amber-700 text-white'
                              : 'bg-slate-800 text-slate-400'
                      }`}
                    >
                      {idx + 1}
                    </span>
                    <div>
                      <div className="text-sm font-bold text-white flex items-center gap-1.5">
                        {p.name}
                        {watchBadgeLabel(p.watchSource) && (
                          <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-800 text-emerald-300">
                            {watchBadgeLabel(p.watchSource)}
                          </span>
                        )}
                      </div>
                      <div className="text-[11px] text-slate-400 flex items-center gap-2.5 mt-0.5">
                        <span className="flex items-center gap-0.5 text-rose-400 font-semibold">
                          <Heart className="w-3 h-3" />
                          {p.avgHeartRate > 0
                            ? `평균 ${p.avgHeartRate} / 최대 ${p.maxHeartRate || p.avgHeartRate} bpm`
                            : '심박 대기'}
                        </span>
                      </div>
                    </div>
                  </div>

                  <div className="text-right">
                    <div className="text-base font-black font-mono text-amber-400">
                      {(p.distanceMeters / 1000).toFixed(2)} km
                    </div>
                    <div className="text-[10px] text-slate-400">
                      ⚽{p.goals} · 🅰️{p.assists}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* TAB 3: GPS Heatmap */}
        {activeTab === 'heatmap' && <PitchHeatmap routes={room.gpsRoutes || {}} />}

        {/* TAB 4: Galaxy & Apple Watch Sync */}
        {activeTab === 'watch' && (
          <WatchSyncPanel
            room={room}
            stravaConfigured={stravaConfigured}
            onRefresh={fetchRoom}
          />
        )}
      </main>
    </div>
  );
};
