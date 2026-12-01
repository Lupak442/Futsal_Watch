export type EventType = 'GOAL' | 'ASSIST' | 'MISTAKE' | 'POST';

export type WatchSource = 'WEAR_OS' | 'APPLE_STRAVA' | 'APPLE_SHORTCUT' | 'APPLE_GPX' | null;

export interface Player {
  id: string;
  name: string;
  teamId: string | null;
  isAutoFilled?: boolean;
  isHost?: boolean;
  goals: number;
  assists: number;
  mistakes: number;
  posts?: number;
  distanceMeters: number;
  currentHeartRate: number;
  avgHeartRate: number;
  maxHeartRate: number;
  maxSpeedMps: number;
  watchSource: WatchSource;
  isConnectedWatch: boolean;
}

export interface Team {
  id: string;
  name: string;
  colorHex: string;
  playerIds: string[];
}

export interface MatchSettings {
  totalPlayers: number;
  teamCount: number;
  gameDurationMinutes: number;
  isRandomAssignment: boolean;
  currentQuarter: number;
}

export interface MatchEvent {
  id: string;
  timestampSec: number;
  quarter?: number;
  playerId: string;
  playerName: string;
  teamId: string;
  type: EventType;
  assistPlayerId?: string | null;
  assistPlayerName?: string | null;
}

export interface QuarterSummary {
  quarter: number;
  durationSec: number;
  scores: { teamId: string; teamName: string; goals: number }[];
  endedAt: number;
}

export interface GpsPoint {
  latitude: number;
  longitude: number;
  timestamp: number;
  speed: number;
}

export interface PlayerRoute {
  playerId: string;
  playerName: string;
  points: GpsPoint[];
  totalDistanceMeters: number;
}

export interface MatchRoom {
  code: string;
  createdAt: number;
  updatedAt: number;
  settings: MatchSettings;
  players: Player[];
  teams: Team[];
  elapsedTimeSeconds: number;
  isTimerRunning: boolean;
  matchEndedAlerted?: boolean;
  isMatchFinished?: boolean;
  quarterHistory?: QuarterSummary[];
  eventLogs: MatchEvent[];
  gpsRoutes: Record<string, PlayerRoute>;
  connectedWatchDevices: string[];
  watchWearerPlayerId: string;
}
