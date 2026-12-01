// Default Korean football player names for auto-filling empty slots
export const KOREAN_DEFAULT_PLAYERS = [
  '손흥민', '이강인', '김민재', '황희찬', '박지성',
  '조규성', '황인범', '설영우', '이재성', '김영권',
  '조현우', '배준호', '오현규', '양민혁', '엄지성',
  '백승호', '정우영', '김진수', '홍명보', '차범근',
];

export const TEAM_PALETTE = [
  { name: 'A팀 (그린)', colorHex: '#10B981' },
  { name: 'B팀 (블루)', colorHex: '#3B82F6' },
  { name: 'C팀 (옐로우)', colorHex: '#F59E0B' },
  { name: 'D팀 (핑크)', colorHex: '#EC4899' },
];

export function generateRoomCode() {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let code = '';
  for (let i = 0; i < 4; i++) {
    code += chars[Math.floor(Math.random() * chars.length)];
  }
  return code;
}

export function createInitialRoom({
  code,
  hostName = '방장',
  totalPlayers = 10,
  teamCount = 2,
  gameDurationMinutes = 15,
  isRandomAssignment = true,
}) {
  const safeTotal = Math.max(4, Math.min(24, Number(totalPlayers) || 10));
  const safeTeams = Math.max(2, Math.min(4, Number(teamCount) || 2));
  const safeDuration = Math.max(5, Math.min(90, Number(gameDurationMinutes) || 15));

  const players = [];
  const cleanHost = (hostName || '').trim();
  if (cleanHost) {
    players.push(createPlayerObject('p_0', cleanHost, false, true));
  }

  let fallbackIdx = 0;
  while (players.length < safeTotal) {
    const candidate = KOREAN_DEFAULT_PLAYERS[fallbackIdx % KOREAN_DEFAULT_PLAYERS.length];
    fallbackIdx++;
    if (players.some((p) => p.name === candidate)) continue;
    players.push(createPlayerObject(`p_${players.length}`, candidate, true, false));
  }

  const room = {
    code,
    createdAt: Date.now(),
    updatedAt: Date.now(),
    settings: {
      totalPlayers: safeTotal,
      teamCount: safeTeams,
      gameDurationMinutes: safeDuration,
      isRandomAssignment: Boolean(isRandomAssignment),
      currentQuarter: 1,
    },
    players,
    teams: [],
    elapsedTimeSeconds: 0,
    isTimerRunning: false,
    timerStartedAt: null,
    matchStartedAt: null,
    matchEndedAt: null,
    matchEndedAlerted: false,
    isMatchFinished: false,
    quarterHistory: [],
    syncRequestId: 0,
    eventLogs: [],
    gpsRoutes: {},
    connectedWatchDevices: [],
    watchWearerPlayerId: players[0]?.id || 'p_0',
  };

  assignTeams(room, isRandomAssignment);
  return room;
}

export function createPlayerObject(id, name, isAutoFilled = false, isHost = false) {
  return {
    id,
    name,
    teamId: null,
    isAutoFilled,
    isHost,
    goals: 0,
    assists: 0,
    mistakes: 0,
    posts: 0,
    distanceMeters: 0,
    currentHeartRate: 0,
    avgHeartRate: 0,
    maxHeartRate: 0,
    maxSpeedMps: 0,
    watchSource: null, // 'WEAR_OS' | 'APPLE_STRAVA' | 'APPLE_SHORTCUT' | 'APPLE_GPX' | null
    isConnectedWatch: false,
  };
}

export function assignTeams(room, shuffle = true) {
  const teamCount = Math.max(2, Math.min(4, room.settings.teamCount || 2));
  const list = shuffle
    ? [...room.players].sort(() => Math.random() - 0.5)
    : [...room.players];

  const teams = Array.from({ length: teamCount }, (_, i) => ({
    id: `team_${i}`,
    name: TEAM_PALETTE[i]?.name || `${i + 1}팀`,
    colorHex: TEAM_PALETTE[i]?.colorHex || '#9CA3AF',
    playerIds: [],
  }));

  list.forEach((player, idx) => {
    const targetTeam = teams[idx % teamCount];
    player.teamId = targetTeam.id;
    targetTeam.playerIds.push(player.id);
  });

  room.teams = teams;
  room.updatedAt = Date.now();
}

export function joinPlayerToRoom(room, playerName) {
  const trimmed = (playerName || '').trim();
  if (!trimmed) throw new Error('이름을 입력해 주세요.');

  // Existing real player? Return as-is
  const existing = room.players.find((p) => p.name === trimmed);
  if (existing) {
    existing.isAutoFilled = false;
    room.updatedAt = Date.now();
    return existing;
  }

  // Replace the first auto-filled placeholder slot so total count stays neat
  const placeholder = room.players.find((p) => p.isAutoFilled);
  if (placeholder) {
    placeholder.name = trimmed;
    placeholder.isAutoFilled = false;
    room.updatedAt = Date.now();
    return placeholder;
  }

  // Otherwise append a new player and assign to the smallest team
  const newId = `p_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 5)}`;
  const newPlayer = createPlayerObject(newId, trimmed, false, false);
  const smallestTeam = [...room.teams].sort((a, b) => a.playerIds.length - b.playerIds.length)[0];
  if (smallestTeam) {
    newPlayer.teamId = smallestTeam.id;
    smallestTeam.playerIds.push(newPlayer.id);
  }
  room.players.push(newPlayer);
  room.settings.totalPlayers = room.players.length;
  room.updatedAt = Date.now();
  return newPlayer;
}

// Recompute every player's G/A/T/P totals cleanly from eventLogs (ensures 100% accuracy after edits/deletes)
export function recalculatePlayerStats(room) {
  const byId = new Map(room.players.map((p) => [p.id, p]));
  room.players.forEach((p) => {
    p.goals = 0;
    p.assists = 0;
    p.mistakes = 0;
    p.posts = 0;
  });

  for (const ev of room.eventLogs || []) {
    const p = byId.get(ev.playerId);
    if (p) {
      if (ev.type === 'GOAL') p.goals += 1;
      if (ev.type === 'ASSIST') p.assists += 1;
      if (ev.type === 'MISTAKE') p.mistakes += 1;
      if (ev.type === 'POST') p.posts += 1;
    }
    if (ev.type === 'GOAL' && ev.assistPlayerId) {
      const a = byId.get(ev.assistPlayerId);
      if (a) a.assists += 1;
    }
  }
}
