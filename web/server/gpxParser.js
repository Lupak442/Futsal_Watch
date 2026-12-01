// Lightweight parser for Apple Watch / HealthFit / WorkOutDoors / Strava GPX & TCX files
// Extracts GPS points (lat, lng, timestamp, speed), total distance (meters), and heart rate stats (avg/max).

function haversineMeters(lat1, lon1, lat2, lon2) {
  const R = 6371000;
  const toRad = (deg) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
  return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

export function parseWorkoutXml(xmlText, timeWindow = null) {
  const trimmed = (xmlText || '').trim();
  if (!trimmed) {
    throw new Error('빈 파일입니다.');
  }
  const isTcx = /<TrainingCenterDatabase/i.test(trimmed) || /<Trackpoint>/i.test(trimmed);
  return isTcx ? parseTcx(trimmed, timeWindow) : parseGpx(trimmed, timeWindow);
}

function parseGpx(xml, timeWindow) {
  const points = [];
  const heartRates = [];
  const trkptRegex = /<trkpt\b([^>]*)>([\s\S]*?)<\/trkpt>/gi;

  let match;
  while ((match = trkptRegex.exec(xml)) !== null) {
    const attrs = match[1];
    const body = match[2];
    const latMatch = /lat=["']([^"']+)["']/i.exec(attrs);
    const lonMatch = /lon=["']([^"']+)["']/i.exec(attrs);
    if (!latMatch || !lonMatch) continue;

    const latitude = parseFloat(latMatch[1]);
    const longitude = parseFloat(lonMatch[1]);
    if (Number.isNaN(latitude) || Number.isNaN(longitude)) continue;

    const timeMatch = /<time>([^<]+)<\/time>/i.exec(body);
    const timestamp = timeMatch ? Date.parse(timeMatch[1]) || Date.now() : Date.now();

    const hrMatch = /<(?:[\w-]+:)?hr>(\d+(?:\.\d+)?)<\/(?:[\w-]+:)?hr>/i.exec(body);
    const hr = hrMatch ? Math.round(parseFloat(hrMatch[1])) : 0;
    if (hr > 30 && hr < 240) heartRates.push(hr);

    points.push({ latitude, longitude, timestamp, speed: 0, hr });
  }

  return finalizeParsedTrack(points, heartRates, timeWindow);
}

function parseTcx(xml, timeWindow) {
  const points = [];
  const heartRates = [];
  const tpRegex = /<Trackpoint>([\s\S]*?)<\/Trackpoint>/gi;

  let match;
  while ((match = tpRegex.exec(xml)) !== null) {
    const body = match[1];
    const latMatch = /<LatitudeDegrees>([^<]+)<\/LatitudeDegrees>/i.exec(body);
    const lonMatch = /<LongitudeDegrees>([^<]+)<\/LongitudeDegrees>/i.exec(body);
    const timeMatch = /<Time>([^<]+)<\/Time>/i.exec(body);
    const hrMatch = /<HeartRateBpm[^>]*>[\s\S]*?<Value>(\d+(?:\.\d+)?)<\/Value>/i.exec(body);

    const hr = hrMatch ? Math.round(parseFloat(hrMatch[1])) : 0;
    if (hr > 30 && hr < 240) heartRates.push(hr);

    if (latMatch && lonMatch) {
      const latitude = parseFloat(latMatch[1]);
      const longitude = parseFloat(lonMatch[1]);
      if (!Number.isNaN(latitude) && !Number.isNaN(longitude)) {
        const timestamp = timeMatch ? Date.parse(timeMatch[1]) || Date.now() : Date.now();
        points.push({ latitude, longitude, timestamp, speed: 0, hr });
      }
    }
  }

  return finalizeParsedTrack(points, heartRates, timeWindow);
}

function finalizeParsedTrack(rawPoints, heartRates, timeWindow) {
  // Anti-cheat match-window filter: if the room has a recorded match start time and the workout
  // overlaps that window, trim points recorded before match start (e.g. walking 2km to the field!).
  let filteredPoints = rawPoints;
  let trimmedByMatchWindow = false;
  if (timeWindow?.startMs && rawPoints.length > 0) {
    const padMs = 2 * 60 * 1000; // 2-minute buffer
    const minTs = timeWindow.startMs - padMs;
    const maxTs = (timeWindow.endMs || Date.now()) + padMs;
    const inside = rawPoints.filter((p) => p.timestamp >= minTs && p.timestamp <= maxTs);
    if (inside.length >= 2) {
      filteredPoints = inside;
      trimmedByMatchWindow = inside.length < rawPoints.length;
    }
  }

  const effectiveHrs = trimmedByMatchWindow
    ? filteredPoints.map((p) => p.hr).filter((h) => h > 30 && h < 240)
    : heartRates;

  let totalDistanceMeters = 0;
  let maxSpeedMps = 0;

  for (let i = 1; i < filteredPoints.length; i++) {
    const prev = filteredPoints[i - 1];
    const curr = filteredPoints[i];
    const dist = haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude);
    const dtSec = Math.max(0.5, (curr.timestamp - prev.timestamp) / 1000);
    const speed = dist / dtSec;
    if (dist > 0.2 && speed <= 13) {
      totalDistanceMeters += dist;
      curr.speed = Number(speed.toFixed(2));
      if (speed > maxSpeedMps) maxSpeedMps = speed;
    }
  }

  const step = Math.max(1, Math.ceil(filteredPoints.length / 600));
  const sampledPoints = filteredPoints
    .filter((_, idx) => idx % step === 0)
    .map(({ latitude, longitude, timestamp, speed }) => ({
      latitude,
      longitude,
      timestamp,
      speed,
    }));

  const avgHeartRate = effectiveHrs.length
    ? Math.round(effectiveHrs.reduce((acc, v) => acc + v, 0) / effectiveHrs.length)
    : 0;
  const maxHeartRate = effectiveHrs.length ? Math.max(...effectiveHrs) : 0;

  return {
    points: sampledPoints,
    totalDistanceMeters: Number(totalDistanceMeters.toFixed(1)),
    avgHeartRate,
    maxHeartRate,
    maxSpeedMps: Number(maxSpeedMps.toFixed(2)),
    rawPointCount: filteredPoints.length,
    trimmedByMatchWindow,
  };
}
