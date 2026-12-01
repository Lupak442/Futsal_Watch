import React, { useEffect, useState } from 'react';
import { io, Socket } from 'socket.io-client';
import { EventType, MatchEvent, MatchRoom, Player } from '../types';
import { PitchHeatmap } from '../components/PitchHeatmap';
import { WatchSyncPanel } from '../components/WatchSyncPanel';
import { MatchTimelineChart } from '../components/MatchTimelineChart';
import { MatchAwardsCard } from '../components/MatchAwardsCard';
import {
  Check,
  Flag,
  Heart,
  Home,
  Pause,
  Pencil,
  Play,
  Radio,
  RotateCcw,
  Share2,
  Shuffle,
  Trash2,
  Trophy,
  Undo2,
  UserPlus,
  X,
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
  const [banner, setBanner] = useState<string | null>(null);
  const [copiedInvite, setCopiedInvite] = useState(false);
  const [stravaConfigured, setStravaConfigured] = useState(false);

  // Remember which player card belongs to this browser in this room
  const storageKey = `futsal_my_player_${roomCode.toUpperCase()}`;
  const [myPlayerId, setMyPlayerId] = useState<string | null>(() => {
    try {
      return localStorage.getItem(storageKey);
    } catch {
      return null;
    }
  });

  const saveMyPlayerId = (id: string | null) => {
    setMyPlayerId(id);
    try {
      if (id) localStorage.setItem(storageKey, id);
      else localStorage.removeItem(storageKey);
    } catch {
      // ignore storage errors
    }
  };

  // Inline player rename state
  const [renamingPlayerId, setRenamingPlayerId] = useState<string | null>(null);
  const [renameDraft, setRenameDraft] = useState('');

  // Linked assist modal state (triggered when tapping G)
  const [goalScorer, setGoalScorer] = useState<Player | null>(null);

  // Timeline event edit modal state
  const [editingEvent, setEditingEvent] = useState<MatchEvent | null>(null);
  const [editPlayerId, setEditPlayerId] = useState('');
  const [editType, setEditType] = useState<EventType>('GOAL');
  const [editAssistId, setEditAssistId] = useState('');

  const flashBanner = (msg: string) => {
    setBanner(msg);
    setTimeout(() => setBanner(null), 3200);
  };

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
      flashBanner('🔔 정규 시간 종료! 골든볼 추가시간으로 계속 진행됩니다.');
      if (navigator.vibrate) navigator.vibrate([300, 150, 300, 150, 500]);
    });

    return () => {
      socket.disconnect();
    };
  }, [roomCode]);

  const apiRequest = async (path: string, method = 'POST', body?: object) => {
    await fetch(`/api/rooms/${roomCode}${path}`, {
      method,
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
      saveMyPlayerId(data.player.id);
      flashBanner(`✅ '${data.player.name}'님이 내 카드로 등록되었습니다!`);
      setJoinName('');
    }
  };

  const handleRenameSubmit = async (playerId: string) => {
    const clean = renameDraft.trim();
    if (!clean) {
      setRenamingPlayerId(null);
      return;
    }
    await apiRequest(`/players/${playerId}`, 'PATCH', { name: clean });
    setRenamingPlayerId(null);
    flashBanner(`✏️ 이름이 '${clean}'(으)로 변경되었습니다.`);
  };

  const handleConfirmGoal = async (assistPlayerId: string | null) => {
    if (!goalScorer) return;
    await apiRequest('/events', 'POST', {
      playerId: goalScorer.id,
      type: 'GOAL',
      assistPlayerId,
    });
    setGoalScorer(null);
  };

  const openEditEvent = (ev: MatchEvent) => {
    setEditingEvent(ev);
    setEditPlayerId(ev.playerId);
    setEditType(ev.type);
    setEditAssistId(ev.assistPlayerId || '');
  };

  const handleSaveEditEvent = async () => {
    if (!editingEvent) return;
    await apiRequest(`/events/${editingEvent.id}`, 'PATCH', {
      playerId: editPlayerId,
      type: editType,
      assistPlayerId: editType === 'GOAL' ? editAssistId || null : null,
    });
    setEditingEvent(null);
    flashBanner('✅ 기록이 수정되었습니다.');
  };

  const handleDeleteEvent = async (eventId: string) => {
    await apiRequest(`/events/${eventId}`, 'DELETE');
    flashBanner('🗑️ 기록이 삭제되었습니다.');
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
  const isExtraTime = elapsed >= targetSec;
  const extraSec = Math.max(0, elapsed - targetSec);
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
    <div className="min-h-screen bg-[#090d16] text-slate-100 pb-24">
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
              <div className="text-[10px] text-slate-400 font-semibold">
                방 코드 · {room.settings.currentQuarter || 1}쿼터
              </div>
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
        {banner && (
          <div className="rounded-xl bg-emerald-500/20 border border-emerald-500/40 px-3.5 py-2.5 text-xs font-bold text-emerald-300 text-center">
            {banner}
          </div>
        )}

        {/* Today's Match Finished -> Awards Ceremony! */}
        {room.isMatchFinished && (
          <MatchAwardsCard
            room={room}
            onReopenMatch={() => apiRequest('/reopen', 'POST')}
          />
        )}

        {/* Quick Name Join Bar OR Current Participant Identity Card */}
        {(() => {
          const myPlayer = room.players.find((p) => p.id === myPlayerId);
          if (myPlayer) {
            return (
              <div className="rounded-2xl bg-emerald-500/10 border border-emerald-500/40 px-3.5 py-2.5 flex items-center justify-between gap-2">
                <div className="text-xs text-emerald-200 font-bold truncate">
                  🙋 내 카드: <span className="text-white font-black">{myPlayer.name}</span>
                </div>
                <div className="flex items-center gap-1.5 shrink-0">
                  <button
                    onClick={() => {
                      setRenamingPlayerId(myPlayer.id);
                      setRenameDraft(myPlayer.name);
                      setActiveTab('match');
                    }}
                    className="rounded-lg bg-slate-800 hover:bg-slate-700 px-2.5 py-1 text-[11px] font-bold text-slate-200"
                  >
                    이름 수정
                  </button>
                  <button
                    onClick={() => saveMyPlayerId(null)}
                    className="rounded-lg bg-slate-900 hover:bg-slate-800 border border-slate-700 px-2 py-1 text-[11px] text-slate-400"
                    title="다른 사람으로 전환"
                  >
                    전환
                  </button>
                </div>
              </div>
            );
          }
          return (
            <form
              onSubmit={handleJoin}
              className="rounded-2xl bg-slate-900/90 border border-slate-800 p-3 flex items-center gap-2"
            >
              <UserPlus className="w-4 h-4 text-sky-400 shrink-0 ml-1" />
              <input
                type="text"
                value={joinName}
                onChange={(e) => setJoinName(e.target.value)}
                placeholder="내 이름 입력 (1번만 등록하면 내 카드로 고정!)"
                className="flex-1 bg-transparent text-xs text-white placeholder-slate-500 focus:outline-none"
              />
              <button
                type="submit"
                className="rounded-lg bg-sky-500 hover:bg-sky-400 text-slate-950 font-bold text-xs px-3 py-1.5 shrink-0"
              >
                참가
              </button>
            </form>
          );
        })()}

        {/* Live Match Timer + Quarter / Match End + Scoreboard */}
        <section className="rounded-2xl bg-gradient-to-b from-slate-900 to-slate-950 border border-slate-800 p-4 space-y-3.5 shadow-xl">
          <div className="flex items-center justify-between">
            <div>
              <div className="flex items-center gap-1.5">
                <span className="text-[11px] font-black px-2 py-0.5 rounded bg-emerald-500/20 text-emerald-300">
                  {room.settings.currentQuarter || 1}쿼터
                </span>
                {isExtraTime ? (
                  <span className="text-[11px] font-black text-amber-400 animate-pulse">
                    🔥 골든볼 +{fmt(extraSec)}
                  </span>
                ) : (
                  <span className="text-[11px] font-bold text-slate-400">
                    {room.settings.gameDurationMinutes}분 · 남은 {fmt(remaining)}
                  </span>
                )}
              </div>
              <div
                className={`text-4xl font-black font-mono tracking-tight mt-0.5 ${
                  isExtraTime
                    ? 'text-amber-400'
                    : room.isTimerRunning
                      ? 'text-emerald-400'
                      : 'text-white'
                }`}
              >
                {fmt(elapsed)}
              </div>
            </div>

            <div className="flex items-center gap-2">
              <button
                onClick={() => apiRequest('/timer', 'POST', { action: 'TOGGLE' })}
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
                    <Play className="w-4 h-4" /> 시작
                  </>
                )}
              </button>
              <button
                onClick={() => apiRequest('/timer', 'POST', { action: 'RESET' })}
                className="rounded-xl bg-slate-800 hover:bg-slate-700 p-2.5 text-slate-300"
                title="전체 리셋"
              >
                <RotateCcw className="w-4 h-4" />
              </button>
            </div>
          </div>

          {/* Quarter End + Match Finish Controls */}
          <div className="grid grid-cols-3 gap-1.5">
            <button
              onClick={async () => {
                await apiRequest('/quarter/next', 'POST');
                flashBanner(`🏁 ${room.settings.currentQuarter || 1}쿼터 종료! 다음 쿼터 준비 완료`);
              }}
              className="flex items-center justify-center gap-1 rounded-xl bg-slate-800 hover:bg-slate-700 border border-slate-700 py-2 text-[11px] font-bold text-white"
            >
              <Flag className="w-3.5 h-3.5 text-emerald-400" /> 쿼터 종료
            </button>

            <button
              onClick={async () => {
                await apiRequest('/request-sync', 'POST');
                flashBanner('📡 워치에서 거리·심박·히트맵 가져오는 중!');
              }}
              className="flex items-center justify-center gap-1 rounded-xl bg-sky-500/15 hover:bg-sky-500/25 border border-sky-500/40 py-2 text-[11px] font-bold text-sky-300"
            >
              <Radio className="w-3.5 h-3.5" /> 워치 가져오기
            </button>

            <button
              onClick={async () => {
                await apiRequest('/finish', 'POST');
                flashBanner('🏆 오늘 경기 종료! 어워즈 결과를 확인하세요!');
              }}
              className="flex items-center justify-center gap-1 rounded-xl bg-amber-500/20 hover:bg-amber-500/30 border border-amber-400/50 py-2 text-[11px] font-bold text-amber-300"
            >
              <Trophy className="w-3.5 h-3.5" /> 경기 종료
            </button>
          </div>

          {/* Scoreboard */}
          <div className="grid grid-cols-2 gap-2.5 pt-2 border-t border-slate-800/80">
            {room.teams.map((team) => {
              const members = room.players.filter((p) => p.teamId === team.id);
              const goals = members.reduce((s, p) => s + p.goals, 0);
              const assists = members.reduce((s, p) => s + p.assists, 0);
              const posts = members.reduce((s, p) => s + (p.posts || 0), 0);
              return (
                <div
                  key={team.id}
                  className="rounded-xl bg-slate-900/90 border p-3 text-center"
                  style={{ borderColor: `${team.colorHex}55` }}
                >
                  <div className="text-xs font-bold mb-1" style={{ color: team.colorHex }}>
                    {team.name}
                  </div>
                  <div className="text-3xl font-black text-white">{goals}</div>
                  <div className="text-[11px] text-slate-400 mt-0.5">
                    어시 {assists} · 골대 {posts}
                  </div>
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

        {/* TAB 1: Teams, Inline Rename, Linked G/A/T/P & Editable Timeline */}
        {activeTab === 'match' && (
          <div className="space-y-4">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold text-slate-400">
                팀 구성 · ✏️ 이름 수정 · G 누르면 어시 연결!
              </span>
              <button
                onClick={() => apiRequest('/teams/shuffle', 'POST')}
                className="flex items-center gap-1 rounded-lg bg-violet-500/20 hover:bg-violet-500/30 border border-violet-500/40 px-2.5 py-1 text-xs font-bold text-violet-300"
              >
                <Shuffle className="w-3.5 h-3.5" /> 랜덤 섞기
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
                    {members.map((player) => {
                      const isMe = player.id === myPlayerId;
                      return (
                      <div
                        key={player.id}
                        className={`flex items-center justify-between rounded-xl px-3 py-2 gap-2 border ${
                          isMe
                            ? 'bg-emerald-950/50 border-emerald-500/60'
                            : 'bg-slate-950/90 border-slate-800/80'
                        }`}
                      >
                        <div className="min-w-0 flex-1">
                          {renamingPlayerId === player.id ? (
                            <div className="flex items-center gap-1.5">
                              <input
                                type="text"
                                value={renameDraft}
                                onChange={(e) => setRenameDraft(e.target.value)}
                                onKeyDown={(e) => {
                                  if (e.key === 'Enter') handleRenameSubmit(player.id);
                                }}
                                autoFocus
                                className="w-28 rounded bg-slate-800 border border-emerald-500 px-2 py-0.5 text-xs text-white focus:outline-none"
                              />
                              <button
                                onClick={() => handleRenameSubmit(player.id)}
                                className="rounded bg-emerald-500 px-2 py-0.5 text-[10px] font-bold text-slate-950"
                              >
                                저장
                              </button>
                              <button
                                onClick={() => setRenamingPlayerId(null)}
                                className="rounded bg-slate-700 px-1.5 py-0.5 text-[10px] text-slate-300"
                              >
                                취소
                              </button>
                            </div>
                          ) : (
                            <div className="flex items-center gap-1.5">
                              {isMe && (
                                <span className="text-[10px] px-1.5 py-0.5 rounded bg-emerald-500 text-slate-950 font-black shrink-0">
                                  🙋 나
                                </span>
                              )}
                              <span className="text-sm font-bold text-white truncate">
                                {player.name}
                              </span>
                              <button
                                onClick={() => {
                                  setRenamingPlayerId(player.id);
                                  setRenameDraft(player.name);
                                }}
                                className="text-slate-500 hover:text-emerald-400 p-0.5"
                                title="이름 수정"
                              >
                                <Pencil className="w-3 h-3" />
                              </button>
                              {watchBadgeLabel(player.watchSource) && (
                                <span className="text-[10px] px-1.5 py-0.5 rounded bg-emerald-500/15 text-emerald-300 font-semibold">
                                  {watchBadgeLabel(player.watchSource)}
                                </span>
                              )}
                            </div>
                          )}

                          <div className="text-[11px] text-slate-400 flex items-center gap-2 mt-0.5 flex-wrap">
                            <span className="text-emerald-400 font-semibold">G {player.goals}</span>
                            <span className="text-sky-400 font-semibold">A {player.assists}</span>
                            <span className="text-rose-400 font-semibold">T {player.mistakes}</span>
                            <span className="text-amber-400 font-semibold">P {player.posts || 0}</span>
                            <span className="text-slate-300">
                              🏃{(player.distanceMeters / 1000).toFixed(2)}km
                            </span>
                            {room.teams.length > 1 && (
                              <span className="inline-flex items-center gap-1 ml-1">
                                {room.teams
                                  .filter((t) => t.id !== player.teamId)
                                  .map((targetTeam) => (
                                    <button
                                      key={targetTeam.id}
                                      onClick={() =>
                                        apiRequest('/teams/assign', 'POST', {
                                          playerId: player.id,
                                          targetTeamId: targetTeam.id,
                                        })
                                      }
                                      className="px-1.5 py-0.5 rounded text-[10px] font-bold border border-slate-700 bg-slate-900 hover:bg-slate-800 text-slate-300"
                                      style={{ borderColor: `${targetTeam.colorHex}88`, color: targetTeam.colorHex }}
                                      title={`${targetTeam.name}(으)로 이동`}
                                    >
                                      →{targetTeam.name.slice(0, 2)}
                                    </button>
                                  ))}
                              </span>
                            )}
                          </div>
                        </div>

                        <div className="flex items-center gap-1 shrink-0">
                          <button
                            onClick={() => setGoalScorer(player)}
                            className="w-7 h-7 rounded-full bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-black text-xs"
                            title="골 (G) - 어시스트 연결"
                          >
                            G
                          </button>
                          <button
                            onClick={() =>
                              apiRequest('/events', 'POST', { playerId: player.id, type: 'ASSIST' })
                            }
                            className="w-7 h-7 rounded-full bg-sky-500 hover:bg-sky-400 text-slate-950 font-black text-xs"
                            title="단독 어시스트 (A)"
                          >
                            A
                          </button>
                          <button
                            onClick={() =>
                              apiRequest('/events', 'POST', { playerId: player.id, type: 'MISTAKE' })
                            }
                            className="w-7 h-7 rounded-full bg-rose-500 hover:bg-rose-400 text-white font-black text-xs"
                            title="실수 (T)"
                          >
                            T
                          </button>
                          <button
                            onClick={() =>
                              apiRequest('/events', 'POST', { playerId: player.id, type: 'POST' })
                            }
                            className="w-7 h-7 rounded-full bg-amber-500 hover:bg-amber-400 text-slate-950 font-black text-xs"
                            title="골대 (P)"
                          >
                            P
                          </button>
                        </div>
                      </div>
                      );
                    })}
                  </div>
                </div>
              );
            })}

            {/* Editable Timeline Feed */}
            <div className="rounded-2xl bg-slate-900 border border-slate-800 p-4 space-y-2.5">
              <div className="flex items-center justify-between">
                <h3 className="text-xs font-bold text-slate-400">
                  📜 실시간 타임라인 (✏️ 수정 / 🗑️ 삭제 가능)
                </h3>
                {room.eventLogs.length > 0 && (
                  <button
                    onClick={() => apiRequest('/events/undo', 'POST')}
                    className="flex items-center gap-1 text-[11px] font-bold text-rose-400 hover:text-rose-300"
                  >
                    <Undo2 className="w-3.5 h-3.5" /> 방금 취소
                  </button>
                )}
              </div>

              {room.eventLogs.length === 0 ? (
                <p className="text-xs text-slate-500">
                  아직 기록이 없습니다. 워치나 위 G/A/T/P 버튼으로 기록해 보세요!
                </p>
              ) : (
                <div className="space-y-1.5">
                  {room.eventLogs.slice(0, 20).map((ev) => (
                    <div
                      key={ev.id}
                      className="flex items-center justify-between text-xs py-1.5 border-b border-slate-800/60 last:border-0 gap-2"
                    >
                      <div className="flex items-center gap-2 min-w-0">
                        <span className="text-[10px] font-bold px-1.5 py-0.5 rounded bg-slate-800 text-slate-300 shrink-0">
                          {ev.quarter || 1}Q
                        </span>
                        <span className="font-mono text-slate-400 shrink-0">
                          {fmt(ev.timestampSec)}
                        </span>
                        <span className="font-bold text-white truncate">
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
                              ? ev.assistPlayerName
                                ? `⚽ 골 (🅰️ ${ev.assistPlayerName})`
                                : '⚽ 단독골'
                              : ev.type === 'ASSIST'
                                ? '🅰️ 어시'
                                : ev.type === 'POST'
                                  ? '🥅 골대'
                                  : '⚠️ 실수'}
                          </span>
                        </span>
                      </div>

                      <div className="flex items-center gap-1 shrink-0">
                        <button
                          onClick={() => openEditEvent(ev)}
                          className="p-1 text-slate-500 hover:text-sky-400"
                          title="기록 수정"
                        >
                          <Pencil className="w-3.5 h-3.5" />
                        </button>
                        <button
                          onClick={() => handleDeleteEvent(ev.id)}
                          className="p-1 text-slate-500 hover:text-rose-400"
                          title="기록 삭제"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Time-bucketed Line Chart */}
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
                      G{p.goals} · A{p.assists} · P{p.posts || 0}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {/* TAB 3: Auto-aligned GPS Heatmap */}
        {activeTab === 'heatmap' && <PitchHeatmap routes={room.gpsRoutes || {}} />}

        {/* TAB 4: Galaxy & Apple Watch Sync */}
        {activeTab === 'watch' && (
          <WatchSyncPanel
            room={room}
            myPlayerId={myPlayerId}
            stravaConfigured={stravaConfigured}
            onRefresh={fetchRoom}
          />
        )}
      </main>

      {/* Modal 1: Linked Assist Picker on Goal (G) */}
      {goalScorer && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 px-4">
          <div className="w-full max-w-sm rounded-2xl bg-slate-900 border border-emerald-500/50 p-5 space-y-4 shadow-2xl">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-black text-white">
                ⚽ {goalScorer.name} 골! 어시스트 누구?
              </h3>
              <button onClick={() => setGoalScorer(null)} className="text-slate-400 hover:text-white">
                <X className="w-5 h-5" />
              </button>
            </div>

            <button
              onClick={() => handleConfirmGoal(null)}
              className="w-full rounded-xl bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-black text-sm py-3"
            >
              어시스트 없음 (단독골 확정!)
            </button>

            <div className="space-y-1.5">
              <div className="text-[11px] font-bold text-slate-400">같은 팀 어시스트 선택:</div>
              <div className="grid grid-cols-2 gap-2">
                {room.players
                  .filter((p) => p.teamId === goalScorer.teamId && p.id !== goalScorer.id)
                  .map((mate) => (
                    <button
                      key={mate.id}
                      onClick={() => handleConfirmGoal(mate.id)}
                      className="rounded-xl bg-slate-800 hover:bg-sky-500 hover:text-slate-950 text-white font-bold text-xs py-2.5 transition"
                    >
                      🅰️ {mate.name}
                    </button>
                  ))}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Modal 2: Edit Existing Timeline Event */}
      {editingEvent && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 px-4">
          <div className="w-full max-w-sm rounded-2xl bg-slate-900 border border-sky-500/50 p-5 space-y-4 shadow-2xl">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-black text-white">✏️ 기록 수정</h3>
              <button onClick={() => setEditingEvent(null)} className="text-slate-400 hover:text-white">
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3">
              <div>
                <label className="text-xs text-slate-400 block mb-1">기록 종류</label>
                <select
                  value={editType}
                  onChange={(e) => setEditType(e.target.value as EventType)}
                  className="w-full rounded-xl bg-slate-950 border border-slate-700 px-3 py-2 text-sm text-white"
                >
                  <option value="GOAL">⚽ 골 (G)</option>
                  <option value="ASSIST">🅰️ 어시스트 (A)</option>
                  <option value="MISTAKE">⚠️ 실수 (T)</option>
                  <option value="POST">🥅 골대 (P)</option>
                </select>
              </div>

              <div>
                <label className="text-xs text-slate-400 block mb-1">선수</label>
                <select
                  value={editPlayerId}
                  onChange={(e) => setEditPlayerId(e.target.value)}
                  className="w-full rounded-xl bg-slate-950 border border-slate-700 px-3 py-2 text-sm text-white"
                >
                  {room.players.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name}
                    </option>
                  ))}
                </select>
              </div>

              {editType === 'GOAL' && (
                <div>
                  <label className="text-xs text-slate-400 block mb-1">어시스트 선수 (선택)</label>
                  <select
                    value={editAssistId}
                    onChange={(e) => setEditAssistId(e.target.value)}
                    className="w-full rounded-xl bg-slate-950 border border-slate-700 px-3 py-2 text-sm text-white"
                  >
                    <option value="">어시스트 없음 (단독골)</option>
                    {room.players
                      .filter((p) => p.id !== editPlayerId)
                      .map((p) => (
                        <option key={p.id} value={p.id}>
                          🅰️ {p.name}
                        </option>
                      ))}
                  </select>
                </div>
              )}
            </div>

            <div className="flex gap-2">
              <button
                onClick={handleSaveEditEvent}
                className="flex-1 rounded-xl bg-sky-500 hover:bg-sky-400 text-slate-950 font-black text-sm py-2.5"
              >
                수정 저장
              </button>
              <button
                onClick={() => setEditingEvent(null)}
                className="rounded-xl bg-slate-800 px-4 text-xs font-bold text-slate-300"
              >
                취소
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
