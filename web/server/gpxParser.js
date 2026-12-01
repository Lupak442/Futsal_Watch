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

export function parseWorkoutXml(xmlText) {
  const trimmed = (xmlText || '').trim();
  if (!trimmed) {
    throw new Error('빈 파일입니다.');
  }
  const isTcx = /<TrainingCenterDatabase/i.test(trimmed) || /<Trackpoint>/i.test(trimmed);
  return isTcx ? parseTcx(trimmed) : parseGpx(trimmed);
}

function parseGpx(xml) {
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

  return finalizeParsedTrack(points, heartRates);
}

function parseTcx(xml) {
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

  return finalizeParsedTrack(points, heartRates);
}

function finalizeParsedTrack(rawPoints, heartRates) {
  let totalDistanceMeters = 0;
  let maxSpeedMps = 0;

  for (let i = 1; i < rawPoints.length; i++) {
    const prev = rawPoints[i - 1];
    const curr = rawPoints[i];
    const dist = haversineMeters(prev.latitude, prev.longitude, curr.latitude, curr.longitude);
    const dtSec = Math.max(0.5, (curr.timestamp - prev.timestamp) / 1000);
    const speed = dist / dtSec;
    // Filter unrealistic GPS jumps (> 13 m/s)
    if (dist > 0.2 && speed <= 13) {
      totalDistanceMeters += dist;
      curr.speed = Number(speed.toFixed(2));
      if (speed > maxSpeedMps) maxSpeedMps = speed;
    }
  }

  // Downsample to max 600 points for smooth canvas heatmap rendering & Firestore size limit
  const step = Math.max(1, Math.ceil(rawPoints.length / 600));
  const sampledPoints = rawPoints
    .filter((_, idx) => idx % step === 0)
    .map(({ latitude, longitude, timestamp, speed }) => ({
      latitude,
      longitude,
      timestamp,
      speed,
    }));

  const avgHeartRate = heartRates.length
    ? Math.round(heartRates.reduce((acc, v) => acc + v, 0) / heartRates.length)
    : 0;
  const maxHeartRate = heartRates.length ? Math.max(...heartRates) : 0;

  return {
    points: sampledPoints,
    totalDistanceMeters: Number(totalDistanceMeters.toFixed(1)),
    avgHeartRate,
    maxHeartRate,
    maxSpeedMps: Number(maxSpeedMps.toFixed(2)),
    rawPointCount: rawPoints.length,
  };
}
