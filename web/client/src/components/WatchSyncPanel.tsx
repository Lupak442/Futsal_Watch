import React, { useState } from 'react';
import { MatchRoom } from '../types';
import { Check, Copy, Upload, Watch, Smartphone, Activity } from 'lucide-react';

interface WatchSyncPanelProps {
  room: MatchRoom;
  myPlayerId?: string | null;
  stravaConfigured: boolean;
  onRefresh: () => void;
}

export const WatchSyncPanel: React.FC<WatchSyncPanelProps> = ({
  room,
  myPlayerId,
  stravaConfigured,
  onRefresh,
}) => {
  const [selectedPlayerId, setSelectedPlayerId] = useState<string>(
    myPlayerId || room.players[0]?.id || ''
  );
  const [uploading, setUploading] = useState(false);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const selectedPlayer = room.players.find((p) => p.id === selectedPlayerId) || room.players[0];
  const baseUrl = window.location.origin;
  const shortcutEndpoint = `${baseUrl}/api/rooms/${room.code}/apple-shortcut`;

  const shortcutPayloadExample = JSON.stringify(
    {
      playerName: selectedPlayer?.name || '내이름',
      distanceKm: 3.45,
      avgHeartRate: 156,
      maxHeartRate: 184,
    },
    null,
    2
  );

  const copyText = async (text: string, key: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedKey(key);
      setTimeout(() => setCopiedKey(null), 1800);
    } catch {
      // ignore
    }
  };

  const handleGpxUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file || !selectedPlayer) return;
    setUploading(true);
    setStatusMsg(null);
    try {
      const form = new FormData();
      form.append('file', file);
      form.append('playerId', selectedPlayer.id);
      const res = await fetch(`/api/rooms/${room.code}/upload-gpx`, {
        method: 'POST',
        body: form,
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || '업로드 실패');
      setStatusMsg(
        `✅ ${selectedPlayer.name}님 기록 반영 완료! (${(data.parsed.totalDistanceMeters / 1000).toFixed(2)}km, 평균 ${data.parsed.avgHeartRate || '-'}bpm, 좌표 ${data.parsed.points.length}개)`
      );
      onRefresh();
    } catch (err: any) {
      setStatusMsg(`❌ ${err.message}`);
    } finally {
      setUploading(false);
      e.target.value = '';
    }
  };

  const handleStravaImport = async () => {
    if (!selectedPlayer) return;
    setStatusMsg(null);
    try {
      const res = await fetch(
        `/api/rooms/${room.code}/strava/auth?playerId=${encodeURIComponent(selectedPlayer.id)}`
      );
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || 'Strava 연동 불가');
      window.location.href = data.authUrl;
    } catch (err: any) {
      setStatusMsg(`⚠️ ${err.message}`);
    }
  };

  return (
    <div className="space-y-4">
      {/* Player Selector for Watch Import */}
      <div className="rounded-2xl bg-slate-900 border border-slate-800 p-4 space-y-2.5">
        <label className="text-xs font-bold text-sky-400 block">
          1. 내 이름 선택 (기록이 합산될 선수)
        </label>
        <select
          value={selectedPlayer?.id || ''}
          onChange={(e) => setSelectedPlayerId(e.target.value)}
          className="w-full rounded-xl bg-slate-950 border border-slate-700 px-3 py-2.5 text-sm text-white font-semibold focus:outline-none focus:border-emerald-500"
        >
          {room.players.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name} {p.isAutoFilled ? '(자동생성)' : ''}
            </option>
          ))}
        </select>
      </div>

      {statusMsg && (
        <div className="rounded-xl bg-slate-900 border border-emerald-500/40 px-3.5 py-2.5 text-xs font-semibold text-emerald-300">
          {statusMsg}
        </div>
      )}

      {/* Galaxy Watch (Wear OS) Card */}
      <div className="rounded-2xl bg-slate-900 border border-emerald-500/30 p-4 space-y-2.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Watch className="w-4 h-4 text-emerald-400" />
            <h3 className="text-sm font-bold text-white">갤럭시워치 (Wear OS) 실시간 연동</h3>
          </div>
          <span className="text-[11px] font-bold px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-400">
            실시간 GPS·심박·골/어시
          </span>
        </div>
        <p className="text-xs text-slate-400 leading-relaxed">
          <b className="text-emerald-400">핸드폰 앱 설치 불필요!</b> 갤럭시 워치에서 Futsal Watch 앱을
          켜면 <b className="text-white">최근 방 목록(#{room.code})</b>이 바로 뜨며, 1탭 선택으로
          워치가 웹 서버와 직접 통신합니다.
        </p>
        <div className="flex items-center justify-between rounded-xl bg-slate-950 border border-slate-800 px-3.5 py-2.5">
          <div>
            <div className="text-[10px] text-slate-500">연동 방 코드</div>
            <div className="text-lg font-black tracking-widest text-emerald-400 font-mono">
              {room.code}
            </div>
          </div>
          <button
            onClick={() => copyText(room.code, 'code')}
            className="flex items-center gap-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 px-3 py-1.5 text-xs font-bold text-white"
          >
            {copiedKey === 'code' ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
            {copiedKey === 'code' ? '복사됨' : '코드 복사'}
          </button>
        </div>
        {room.connectedWatchDevices.length > 0 && (
          <div className="flex flex-wrap gap-1.5 pt-1">
            {room.connectedWatchDevices.map((dev) => (
              <span
                key={dev}
                className="text-[11px] bg-emerald-500/15 text-emerald-300 border border-emerald-500/30 rounded-lg px-2 py-0.5 font-semibold"
              >
                ⌚ {dev} 연결됨 🟢
              </span>
            ))}
          </div>
        )}
      </div>

      {/* Apple Watch 3-Way Minimum-Touch Import */}
      <div className="rounded-2xl bg-slate-900 border border-sky-500/30 p-4 space-y-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Smartphone className="w-4 h-4 text-sky-400" />
            <h3 className="text-sm font-bold text-white">애플워치 (아이폰) 3종 최소 터치 연동</h3>
          </div>
        </div>

        {/* Method 1: Strava 1-Tap */}
        <div className="rounded-xl bg-slate-950 border border-slate-800 p-3.5 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-orange-400 flex items-center gap-1.5">
              <Activity className="w-3.5 h-3.5" /> ① Strava 1탭 가져오기 (추천 · GPS+심박+거리)
            </span>
            <span className="text-[10px] text-slate-400">
              {stravaConfigured ? '사용 가능 🟢' : 'API 키 설정 필요'}
            </span>
          </div>
          <p className="text-[11px] text-slate-400">
            아이폰 건강앱과 Strava(무료)를 연결해 두면 파일 추출 없이 버튼 1번으로 최근 풋살 기록이
            히트맵·심박수·거리까지 한 번에 들어옵니다.
          </p>
          <button
            onClick={handleStravaImport}
            className="w-full rounded-xl bg-orange-500 hover:bg-orange-400 text-slate-950 font-bold text-xs py-2.5 transition"
          >
            Strava에서 최근 운동 기록 가져오기 (1탭)
          </button>
        </div>

        {/* Method 2: GPX / TCX File Upload */}
        <div className="rounded-xl bg-slate-950 border border-slate-800 p-3.5 space-y-2">
          <span className="text-xs font-bold text-emerald-400 flex items-center gap-1.5">
            <Upload className="w-3.5 h-3.5" /> ② GPX / TCX 파일 업로드 (GPS+심박+거리)
          </span>
          <p className="text-[11px] text-slate-400">
            HealthFit, WorkOutDoors, Strava 등에서 내보낸 <code className="text-slate-200">.gpx</code> /{' '}
            <code className="text-slate-200">.tcx</code> 파일을 선택하면 자동으로 파싱되어 합산됩니다.
          </p>
          <label className="block w-full text-center cursor-pointer rounded-xl bg-emerald-500/20 hover:bg-emerald-500/30 border border-emerald-500/40 text-emerald-300 font-bold text-xs py-2.5 transition">
            {uploading ? '파일 분석 중...' : '📂 GPX / TCX 파일 선택하여 업로드'}
            <input
              type="file"
              accept=".gpx,.tcx,.xml"
              onChange={handleGpxUpload}
              disabled={uploading}
              className="hidden"
            />
          </label>
        </div>

        {/* Method 3: iPhone Shortcuts 1-Tap Webhook */}
        <div className="rounded-xl bg-slate-950 border border-slate-800 p-3.5 space-y-2">
          <span className="text-xs font-bold text-sky-400 block">
            ③ 아이폰 '단축어' 1탭 전송 (앱 설치 0개 · 거리+심박)
          </span>
          <p className="text-[11px] text-slate-400">
            아이폰 기본 [단축어] 앱에서 건강 샘플(걷기+달리기 거리, 심박수)을 읽어 아래 주소로 POST
            전송하면 경기 후 단축어 1탭으로 기록이 등록됩니다.
          </p>
          <div className="flex items-center justify-between gap-2 rounded-lg bg-slate-900 px-2.5 py-2 border border-slate-800">
            <code className="text-[10px] text-sky-300 truncate">{shortcutEndpoint}</code>
            <button
              onClick={() => copyText(shortcutEndpoint, 'shortcut')}
              className="shrink-0 rounded bg-slate-800 px-2 py-1 text-[10px] font-bold text-white"
            >
              {copiedKey === 'shortcut' ? '복사됨' : 'URL 복사'}
            </button>
          </div>
          <pre className="text-[10px] text-slate-400 bg-slate-900 rounded-lg p-2 overflow-x-auto border border-slate-800">
            {shortcutPayloadExample}
          </pre>
        </div>
      </div>
    </div>
  );
};
