// Strava OAuth + latest activity (distance, heart rate, GPS route stream) importer
// Works with free Strava API app credentials configured via STRAVA_CLIENT_ID & STRAVA_CLIENT_SECRET.

export function isStravaConfigured() {
  return Boolean(process.env.STRAVA_CLIENT_ID && process.env.STRAVA_CLIENT_SECRET);
}

export function buildStravaAuthUrl({ roomCode, playerId, baseUrl }) {
  const clientId = process.env.STRAVA_CLIENT_ID;
  const redirectUri = `${baseUrl.replace(/\/$/, '')}/api/strava/callback`;
  const state = Buffer.from(JSON.stringify({ roomCode, playerId })).toString('base64url');
  const params = new URLSearchParams({
    client_id: clientId,
    redirect_uri: redirectUri,
    response_type: 'code',
    approval_prompt: 'auto',
    scope: 'activity:read_all',
    state,
  });
  return `https://www.strava.com/oauth/authorize?${params.toString()}`;
}

export async function exchangeStravaTokenAndFetchLatest(code) {
  const tokenRes = await fetch('https://www.strava.com/oauth/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      client_id: process.env.STRAVA_CLIENT_ID,
      client_secret: process.env.STRAVA_CLIENT_SECRET,
      code,
      grant_type: 'authorization_code',
    }),
  });

  if (!tokenRes.ok) {
    const errText = await tokenRes.text();
    throw new Error(`Strava 토큰 발급 실패: ${errText}`);
  }

  const tokenData = await tokenRes.json();
  const accessToken = tokenData.access_token;

  // Fetch most recent activity
  const listRes = await fetch('https://www.strava.com/api/v3/athlete/activities?per_page=1', {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!listRes.ok) {
    throw new Error('Strava 최근 운동 목록을 가져오지 못했습니다.');
  }
  const activities = await listRes.json();
  if (!Array.isArray(activities) || activities.length === 0) {
    throw new Error('Strava에 최근 운동 기록이 없습니다.');
  }

  const latest = activities[0];
  let points = [];
  let avgHeartRate = Math.round(latest.average_heartrate || 0);
  let maxHeartRate = Math.round(latest.max_heartrate || 0);

  // Fetch latlng + heartrate + velocity streams
  const streamUrl = `https://www.strava.com/api/v3/activities/${latest.id}/streams?keys=latlng,time,heartrate,velocity_smooth&key_by_type=true`;
  const streamRes = await fetch(streamUrl, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });

  if (streamRes.ok) {
    const streams = await streamRes.json();
    const latlng = streams.latlng?.data || [];
    const timeArr = streams.time?.data || [];
    const velArr = streams.velocity_smooth?.data || [];
    const hrArr = streams.heartrate?.data || [];

    const startMs = Date.parse(latest.start_date) || Date.now();
    const step = Math.max(1, Math.ceil(latlng.length / 600));
    points = latlng
      .map((pair, idx) => ({
        latitude: pair[0],
        longitude: pair[1],
        timestamp: startMs + (timeArr[idx] || idx) * 1000,
        speed: Number((velArr[idx] || 0).toFixed(2)),
      }))
      .filter((_, idx) => idx % step === 0);

    if (hrArr.length > 0 && !avgHeartRate) {
      avgHeartRate = Math.round(hrArr.reduce((a, b) => a + b, 0) / hrArr.length);
      maxHeartRate = Math.max(...hrArr);
    }
  }

  return {
    activityName: latest.name || 'Strava 운동',
    distanceMeters: Number((latest.distance || 0).toFixed(1)),
    avgHeartRate,
    maxHeartRate,
    maxSpeedMps: Number((latest.max_speed || 0).toFixed(2)),
    points,
  };
}
