import express from 'express';
import http from 'http';
import path from 'path';
import { fileURLToPath } from 'url';
import cors from 'cors';
import multer from 'multer';
import { Server as SocketIOServer } from 'socket.io';
import {
  assignTeams,
  createInitialRoom,
  generateRoomCode,
  joinPlayerToRoom,
  recalculatePlayerStats,
} from './roomModel.js';
import { roomStore } from './store.js';
import { parseWorkoutXml } from './gpxParser.js';
import {
  buildStravaAuthUrl,
  exchangeStravaTokenAndFetchLatest,
  isStravaConfigured,
} from './strava.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
const server = http.createServer(app);
const io = new SocketIOServer(server, {
  cors: { origin: '*', methods: ['GET', 'POST'] },
});

app.use(cors());
app.use(express.json({ limit: '5mb' }));

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 15 * 1024 * 1024 },
});

// Helper: get public base URL for Strava callback & Shortcuts instructions
function getBaseUrl(req) {
  if (process.env.PUBLIC_BASE_URL) return process.env.PUBLIC_BASE_URL;
  const proto = req.headers['x-forwarded-proto'] || req.protocol || 'http';
  return `${proto}://${req.get('host')}`;
}

// Compute live elapsed seconds without mutating stored snapshot unnecessarily
function syncRoomTimer(room) {
  if (!room.isTimerRunning || !room.timerStartedAt) return false;
  const now = Date.now();
  const deltaSec = Math.floor((now - room.timerStartedAt) / 1000);
  if (deltaSec <= 0) return false;

  room.elapsedTimeSeconds += deltaSec;
  room.timerStartedAt = now;
  const targetSec = (room.settings.gameDurationMinutes || 15) * 60;
  // Golden-ball / extra-time mode: notify when target time is reached, but keep timer running!
  if (room.elapsedTimeSeconds >= targetSec && !room.matchEndedAlerted) {
    room.matchEndedAlerted = true;
    io.to(room.code).emit('match:ended', {
      code: room.code,
      elapsedTimeSeconds: room.elapsedTimeSeconds,
    });
  }
  return true;
}

async function broadcastRoom(room) {
  room.updatedAt = Date.now();
  await roomStore.saveRoom(room);
  io.to(room.code).emit('room:state', room);
}

// Background 1-second timer tick for active rooms
setInterval(async () => {
  for (const room of roomStore.memory.values()) {
    if (room.isTimerRunning) {
      const changed = syncRoomTimer(room);
      if (changed) {
        io.to(room.code).emit('room:state', room);
        if (room.elapsedTimeSeconds % 5 === 0 || room.matchEndedAlerted) {
          await roomStore.saveRoom(room);
        }
      }
    }
  }
}, 1000);

// --- Health & Meta ---
app.get('/api/health', (_req, res) => {
  res.json({
    ok: true,
    firestore: roomStore.isFirestoreEnabled(),
    stravaConfigured: isStravaConfigured(),
    timestamp: Date.now(),
  });
});

app.get('/api/rooms', async (_req, res) => {
  const recent = await roomStore.listRecentRooms(10);
  res.json({ rooms: recent });
});

// --- Room Lifecycle ---
app.post('/api/rooms', async (req, res) => {
  try {
    let code = generateRoomCode();
    let tries = 0;
    while ((await roomStore.getRoom(code)) && tries < 10) {
      code = generateRoomCode();
      tries++;
    }
    const room = createInitialRoom({
      code,
      hostName: req.body?.hostName,
      totalPlayers: req.body?.totalPlayers,
      teamCount: req.body?.teamCount,
      gameDurationMinutes: req.body?.gameDurationMinutes,
      isRandomAssignment: req.body?.isRandomAssignment ?? true,
    });
    await roomStore.saveRoom(room);
    res.status(201).json(room);
  } catch (err) {
    res.status(400).json({ error: err.message });
  }
});

app.get('/api/rooms/:code', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  syncRoomTimer(room);
  res.json(room);
});

// Participant link join (name only -> auto replaces Korean placeholder or appends)
app.post('/api/rooms/:code/join', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  try {
    const player = joinPlayerToRoom(room, req.body?.name);
    await broadcastRoom(room);
    res.json({ player, room });
  } catch (err) {
    res.status(400).json({ error: err.message });
  }
});

// Rename any player (including default Korean placeholders)
app.patch('/api/rooms/:code/players/:playerId', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  const player = room.players.find((p) => p.id === req.params.playerId);
  const newName = String(req.body?.name || '').trim();
  if (!player || !newName) {
    return res.status(400).json({ error: '유효한 선수 이름를 입력해 주세요.' });
  }
  player.name = newName;
  player.isAutoFilled = false;
  // Keep event log display names in sync
  room.eventLogs.forEach((ev) => {
    if (ev.playerId === player.id) ev.playerName = newName;
    if (ev.assistPlayerId === player.id) ev.assistPlayerName = newName;
  });
  if (room.gpsRoutes?.[player.id]) {
    room.gpsRoutes[player.id].playerName = newName;
  }
  await broadcastRoom(room);
  res.json({ player, room });
});

// Update room settings (duration, teamCount)
app.post('/api/rooms/:code/settings', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });

  const { teamCount, gameDurationMinutes, isRandomAssignment } = req.body || {};
  if (teamCount) room.settings.teamCount = Math.max(2, Math.min(4, Number(teamCount)));
  if (gameDurationMinutes) {
    room.settings.gameDurationMinutes = Math.max(5, Math.min(90, Number(gameDurationMinutes)));
    room.matchEndedAlerted = false;
  }
  if (typeof isRandomAssignment === 'boolean') {
    room.settings.isRandomAssignment = isRandomAssignment;
  }
  if (teamCount) {
    assignTeams(room, room.settings.isRandomAssignment);
  }
  await broadcastRoom(room);
  res.json(room);
});

// Shuffle teams
app.post('/api/rooms/:code/teams/shuffle', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  assignTeams(room, true);
  await broadcastRoom(room);
  res.json(room);
});

// Manual team reassignment
app.post('/api/rooms/:code/teams/assign', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  const { playerId, targetTeamId } = req.body || {};
  const player = room.players.find((p) => p.id === playerId);
  const team = room.teams.find((t) => t.id === targetTeamId);
  if (!player || !team) return res.status(400).json({ error: '잘못된 선수 또는 팀입니다.' });

  player.teamId = team.id;
  room.teams.forEach((t) => {
    t.playerIds = room.players.filter((p) => p.teamId === t.id).map((p) => p.id);
  });
  await broadcastRoom(room);
  res.json(room);
});

// Timer controls (called by web host OR Galaxy Watch via Android bridge)
app.post('/api/rooms/:code/timer', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  const { action } = req.body || {}; // 'START' | 'PAUSE' | 'TOGGLE' | 'RESET'

  syncRoomTimer(room);

  if (action === 'START' || (action === 'TOGGLE' && !room.isTimerRunning)) {
    room.isTimerRunning = true;
    room.timerStartedAt = Date.now();
    if (!room.matchStartedAt) room.matchStartedAt = Date.now();
    room.matchEndedAlerted = false;
  } else if (action === 'PAUSE' || (action === 'TOGGLE' && room.isTimerRunning)) {
    room.isTimerRunning = false;
    room.timerStartedAt = null;
  } else if (action === 'RESET') {
    room.isTimerRunning = false;
    room.timerStartedAt = null;
    room.matchStartedAt = null;
    room.matchEndedAt = null;
    room.elapsedTimeSeconds = 0;
    room.matchEndedAlerted = false;
    room.eventLogs = [];
    room.gpsRoutes = {};
    room.players.forEach((p) => {
      p.goals = 0;
      p.assists = 0;
      p.mistakes = 0;
      p.posts = 0;
      p.distanceMeters = 0;
      p.currentHeartRate = 0;
      p.avgHeartRate = 0;
      p.maxHeartRate = 0;
      p.maxSpeedMps = 0;
    });
  }

  await broadcastRoom(room);
  res.json(room);
});

// Host requests on-demand telemetry + GPS sync from connected watches
app.post('/api/rooms/:code/request-sync', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  room.syncRequestId = (room.syncRequestId || 0) + 1;
  await broadcastRoom(room);
  res.json({ ok: true, syncRequestId: room.syncRequestId });
});

// End current quarter (unlimited quarters, keeps cumulative stats/GPS, resets quarter timer)
app.post('/api/rooms/:code/quarter/next', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  syncRoomTimer(room);

  const qNum = room.settings.currentQuarter || 1;
  const quarterScores = room.teams.map((t) => ({
    teamId: t.id,
    teamName: t.name,
    goals: room.eventLogs.filter((e) => e.type === 'GOAL' && e.teamId === t.id && (e.quarter || 1) === qNum).length,
  }));

  room.quarterHistory = room.quarterHistory || [];
  room.quarterHistory.push({
    quarter: qNum,
    durationSec: room.elapsedTimeSeconds,
    scores: quarterScores,
    endedAt: Date.now(),
  });

  room.settings.currentQuarter = qNum + 1;
  room.isTimerRunning = false;
  room.timerStartedAt = null;
  room.elapsedTimeSeconds = 0;
  room.matchEndedAlerted = false;
  room.syncRequestId = (room.syncRequestId || 0) + 1;

  await broadcastRoom(room);
  res.json(room);
});

// Finish today's entire match -> open Awards ceremony + request final watch sync
app.post('/api/rooms/:code/finish', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  syncRoomTimer(room);
  room.isTimerRunning = false;
  room.timerStartedAt = null;
  room.isMatchFinished = true;
  room.matchEndedAt = Date.now();
  room.syncRequestId = (room.syncRequestId || 0) + 1;
  await broadcastRoom(room);
  res.json(room);
});

// Reopen match if host wants to play one more quarter
app.post('/api/rooms/:code/reopen', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  room.isMatchFinished = false;
  await broadcastRoom(room);
  res.json(room);
});

// Record Goal (with optional linked assistPlayerId) / Assist / Mistake / Post
app.post('/api/rooms/:code/events', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });

  const { playerId, type, assistPlayerId } = req.body || {};
  const player = room.players.find((p) => p.id === playerId);
  if (!player || !['GOAL', 'ASSIST', 'MISTAKE', 'POST'].includes(type)) {
    return res.status(400).json({ error: '유효하지 않은 선수 또는 이벤트입니다.' });
  }

  syncRoomTimer(room);

  const assistPlayer =
    type === 'GOAL' && assistPlayerId && assistPlayerId !== player.id
      ? room.players.find((p) => p.id === assistPlayerId)
      : null;

  const eventObj = {
    id: `ev_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    timestampSec: room.elapsedTimeSeconds,
    quarter: room.settings.currentQuarter || 1,
    playerId: player.id,
    playerName: player.name,
    teamId: player.teamId || 'team_0',
    type,
    assistPlayerId: assistPlayer?.id || null,
    assistPlayerName: assistPlayer?.name || null,
  };
  room.eventLogs.unshift(eventObj);
  recalculatePlayerStats(room);

  await broadcastRoom(room);
  res.json({ event: eventObj, room });
});

// Edit an existing event (fix wrong scorer / wrong assist / wrong event type)
app.patch('/api/rooms/:code/events/:eventId', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });

  const ev = room.eventLogs.find((e) => e.id === req.params.eventId);
  if (!ev) return res.status(404).json({ error: '기록을 찾을 수 없습니다.' });

  const { playerId, type, assistPlayerId } = req.body || {};
  if (playerId) {
    const newPlayer = room.players.find((p) => p.id === playerId);
    if (newPlayer) {
      ev.playerId = newPlayer.id;
      ev.playerName = newPlayer.name;
      ev.teamId = newPlayer.teamId || 'team_0';
    }
  }
  if (type && ['GOAL', 'ASSIST', 'MISTAKE', 'POST'].includes(type)) {
    ev.type = type;
  }
  if (ev.type === 'GOAL') {
    if (assistPlayerId === '' || assistPlayerId === null) {
      ev.assistPlayerId = null;
      ev.assistPlayerName = null;
    } else if (assistPlayerId && assistPlayerId !== ev.playerId) {
      const a = room.players.find((p) => p.id === assistPlayerId);
      ev.assistPlayerId = a?.id || null;
      ev.assistPlayerName = a?.name || null;
    }
  } else {
    ev.assistPlayerId = null;
    ev.assistPlayerName = null;
  }

  recalculatePlayerStats(room);
  await broadcastRoom(room);
  res.json({ event: ev, room });
});

// Delete a specific event from timeline
app.delete('/api/rooms/:code/events/:eventId', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  room.eventLogs = room.eventLogs.filter((e) => e.id !== req.params.eventId);
  recalculatePlayerStats(room);
  await broadcastRoom(room);
  res.json(room);
});

// Undo latest event
app.post('/api/rooms/:code/events/undo', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });
  room.eventLogs.shift();
  recalculatePlayerStats(room);
  await broadcastRoom(room);
  res.json(room);
});

// --- Watch Telemetry Ingestion (Galaxy Watch via Android Bridge) ---
app.post('/api/rooms/:code/telemetry', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });

  const {
    playerId,
    playerName,
    distanceMeters,
    currentHeartRate,
    avgHeartRate,
    maxHeartRate,
    maxSpeedMps,
    points,
    deviceName,
    watchSource = 'WEAR_OS',
  } = req.body || {};

  let player =
    room.players.find((p) => p.id === playerId) ||
    (playerName ? room.players.find((p) => p.name === playerName) : null) ||
    room.players[0];

  if (!player) return res.status(400).json({ error: '선수를 찾을 수 없습니다.' });

  if (typeof distanceMeters === 'number' && distanceMeters >= 0) {
    player.distanceMeters = Number(distanceMeters.toFixed(1));
  }
  if (typeof currentHeartRate === 'number' && currentHeartRate > 0) {
    player.currentHeartRate = Math.round(currentHeartRate);
  }
  if (typeof avgHeartRate === 'number' && avgHeartRate > 0) {
    player.avgHeartRate = Math.round(avgHeartRate);
  }
  if (typeof maxHeartRate === 'number' && maxHeartRate > 0) {
    player.maxHeartRate = Math.max(player.maxHeartRate || 0, Math.round(maxHeartRate));
  }
  if (typeof maxSpeedMps === 'number' && maxSpeedMps > 0) {
    player.maxSpeedMps = Math.max(player.maxSpeedMps || 0, Number(maxSpeedMps.toFixed(2)));
  }
  player.watchSource = watchSource;
  player.isConnectedWatch = true;

  if (deviceName && !room.connectedWatchDevices.includes(deviceName)) {
    room.connectedWatchDevices.push(deviceName);
  }

  if (Array.isArray(points) && points.length > 0) {
    const step = Math.max(1, Math.ceil(points.length / 600));
    const sampled = points.filter((_, idx) => idx % step === 0);
    room.gpsRoutes[player.id] = {
      playerId: player.id,
      playerName: player.name,
      points: sampled,
      totalDistanceMeters: player.distanceMeters,
    };
  }

  await broadcastRoom(room);
  res.json({ ok: true, player });
});

// --- Apple Watch Method 1: iPhone Shortcuts 1-Tap Webhook ---
// Accepts JSON from Apple Shortcuts (distanceKm or distanceMeters, avgHeartRate, maxHeartRate, playerName or playerId)
app.post('/api/rooms/:code/apple-shortcut', async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });

  const { playerId, playerName, distanceKm, distanceMeters, avgHeartRate, maxHeartRate } =
    req.body || {};

  let player =
    room.players.find((p) => p.id === playerId) ||
    (playerName ? room.players.find((p) => p.name === String(playerName).trim()) : null);

  if (!player && playerName) {
    player = joinPlayerToRoom(room, String(playerName).trim());
  }
  if (!player) {
    return res.status(400).json({ error: 'playerName 또는 playerId를 전달해 주세요.' });
  }

  const meters =
    typeof distanceMeters === 'number'
      ? distanceMeters
      : typeof distanceKm === 'number'
        ? distanceKm * 1000
        : parseFloat(String(distanceKm || 0)) * 1000;

  if (!Number.isNaN(meters) && meters > 0) {
    player.distanceMeters = Number(meters.toFixed(1));
  }
  const avgHr = Math.round(Number(avgHeartRate || 0));
  const maxHr = Math.round(Number(maxHeartRate || 0));
  if (avgHr > 0) player.avgHeartRate = avgHr;
  if (maxHr > 0) player.maxHeartRate = Math.max(player.maxHeartRate || 0, maxHr);
  player.watchSource = 'APPLE_SHORTCUT';
  player.isConnectedWatch = true;

  await broadcastRoom(room);
  res.json({
    ok: true,
    message: `${player.name}님 애플워치 기록 등록 완료 (${(player.distanceMeters / 1000).toFixed(2)}km)`,
    player,
  });
});

// --- Apple Watch Method 2: GPX / TCX File Upload ---
app.post('/api/rooms/:code/upload-gpx', upload.single('file'), async (req, res) => {
  const room = await roomStore.getRoom(req.params.code);
  if (!room) return res.status(404).json({ error: '존재하지 않는 경기 방입니다.' });

  if (!req.file) return res.status(400).json({ error: 'GPX 또는 TCX 파일을 첨부해 주세요.' });

  const playerId = req.body?.playerId;
  const player = room.players.find((p) => p.id === playerId);
  if (!player) return res.status(400).json({ error: '선수를 먼저 선택해 주세요.' });

  try {
    const xmlText = req.file.buffer.toString('utf-8');
    const timeWindow = room.matchStartedAt
      ? { startMs: room.matchStartedAt, endMs: room.matchEndedAt || Date.now() }
      : null;
    const parsed = parseWorkoutXml(xmlText, timeWindow);

    player.distanceMeters = parsed.totalDistanceMeters;
    if (parsed.avgHeartRate > 0) player.avgHeartRate = parsed.avgHeartRate;
    if (parsed.maxHeartRate > 0) player.maxHeartRate = parsed.maxHeartRate;
    if (parsed.maxSpeedMps > 0) player.maxSpeedMps = parsed.maxSpeedMps;
    player.watchSource = 'APPLE_GPX';
    player.isConnectedWatch = true;

    if (parsed.points.length > 0) {
      room.gpsRoutes[player.id] = {
        playerId: player.id,
        playerName: player.name,
        points: parsed.points,
        totalDistanceMeters: parsed.totalDistanceMeters,
      };
    }

    await broadcastRoom(room);
    res.json({ ok: true, parsed, player });
  } catch (err) {
    res.status(400).json({ error: `파일 파싱 실패: ${err.message}` });
  }
});

// --- Apple Watch Method 3: Strava 1-Tap OAuth Import ---
app.get('/api/rooms/:code/strava/auth', async (req, res) => {
  if (!isStravaConfigured()) {
    return res.status(503).json({
      error: 'Strava API 키(STRAVA_CLIENT_ID, STRAVA_CLIENT_SECRET)가 서버 환경변수에 설정되지 않았습니다.',
    });
  }
  const { playerId } = req.query;
  if (!playerId) return res.status(400).json({ error: 'playerId가 필요합니다.' });
  const url = buildStravaAuthUrl({
    roomCode: req.params.code.toUpperCase(),
    playerId: String(playerId),
    baseUrl: getBaseUrl(req),
  });
  res.json({ authUrl: url });
});

app.get('/api/strava/callback', async (req, res) => {
  try {
    const { code, state } = req.query;
    if (!code || !state) return res.status(400).send('잘못된 Strava 응답입니다.');
    const decoded = JSON.parse(Buffer.from(String(state), 'base64url').toString('utf-8'));
    const room = await roomStore.getRoom(decoded.roomCode);
    if (!room) return res.status(404).send('경기 방을 찾을 수 없습니다.');
    const player = room.players.find((p) => p.id === decoded.playerId);
    if (!player) return res.status(404).send('선수를 찾을 수 없습니다.');

    const imported = await exchangeStravaTokenAndFetchLatest(String(code));
    player.distanceMeters = imported.distanceMeters;
    if (imported.avgHeartRate > 0) player.avgHeartRate = imported.avgHeartRate;
    if (imported.maxHeartRate > 0) player.maxHeartRate = imported.maxHeartRate;
    if (imported.maxSpeedMps > 0) player.maxSpeedMps = imported.maxSpeedMps;
    player.watchSource = 'APPLE_STRAVA';
    player.isConnectedWatch = true;

    if (imported.points.length > 0) {
      room.gpsRoutes[player.id] = {
        playerId: player.id,
        playerName: player.name,
        points: imported.points,
        totalDistanceMeters: imported.distanceMeters,
      };
    }

    await broadcastRoom(room);
    res.redirect(`/room/${room.code}?strava=success`);
  } catch (err) {
    res.status(500).send(`Strava 연동 오류: ${err.message}`);
  }
});

// --- Socket.IO Real-Time Room Channels ---
io.on('connection', (socket) => {
  socket.on('room:subscribe', async (roomCode) => {
    const code = String(roomCode || '').toUpperCase();
    if (!code) return;
    socket.join(code);
    const room = await roomStore.getRoom(code);
    if (room) {
      syncRoomTimer(room);
      socket.emit('room:state', room);
    }
  });
});

// --- Serve Built React SPA in Production ---
const clientDist = path.join(__dirname, '..', 'client', 'dist');
app.use(express.static(clientDist));
app.get('*', (req, res, next) => {
  if (req.path.startsWith('/api/')) return next();
  res.sendFile(path.join(clientDist, 'index.html'), (err) => {
    if (err) {
      res.status(200).send('Futsal Watch API Server is running. Run `npm run build` to build the web UI.');
    }
  });
});

const PORT = process.env.PORT || 4000;
server.listen(PORT, () => {
  console.log(`⚽ Futsal Watch Server listening on http://localhost:${PORT}`);
});
