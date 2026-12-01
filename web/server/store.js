// Firebase Firestore persistence adapter with automatic in-memory fallback
import admin from 'firebase-admin';

class RoomStore {
  constructor() {
    this.memory = new Map();
    this.db = null;
    this.initFirestore();
  }

  initFirestore() {
    const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
    if (!raw) {
      console.log('[Store] FIREBASE_SERVICE_ACCOUNT_JSON 미설정 → 메모리 모드로 동작합니다.');
      return;
    }
    try {
      const credObj = JSON.parse(raw);
      if (!admin.apps.length) {
        admin.initializeApp({
          credential: admin.credential.cert(credObj),
        });
      }
      this.db = admin.firestore();
      console.log('[Store] Firebase Firestore 연결 완료!');
    } catch (err) {
      console.error('[Store] Firestore 초기화 실패 (메모리 폴백 사용):', err.message);
      this.db = null;
    }
  }

  isFirestoreEnabled() {
    return Boolean(this.db);
  }

  async saveRoom(room) {
    this.memory.set(room.code, room);
    if (this.db) {
      try {
        await this.db.collection('futsal_rooms').doc(room.code).set(room, { merge: false });
      } catch (err) {
        console.error(`[Store] Firestore saveRoom(${room.code}) 실패:`, err.message);
      }
    }
  }

  async getRoom(code) {
    const upper = (code || '').toUpperCase();
    if (this.memory.has(upper)) {
      return this.memory.get(upper);
    }
    if (this.db) {
      try {
        const snap = await this.db.collection('futsal_rooms').doc(upper).get();
        if (snap.exists) {
          const data = snap.data();
          this.memory.set(upper, data);
          return data;
        }
      } catch (err) {
        console.error(`[Store] Firestore getRoom(${upper}) 실패:`, err.message);
      }
    }
    return null;
  }

  async listRecentRooms(limit = 10) {
    if (this.db) {
      try {
        const snap = await this.db
          .collection('futsal_rooms')
          .orderBy('updatedAt', 'desc')
          .limit(limit)
          .get();
        return snap.docs.map((d) => {
          const r = d.data();
          return {
            code: r.code,
            hostName: r.players?.[0]?.name || '방장',
            createdAt: r.createdAt,
            updatedAt: r.updatedAt,
            playerCount: r.players?.length || 0,
            teamCount: r.teams?.length || 0,
            elapsedTimeSeconds: r.elapsedTimeSeconds || 0,
            isMatchFinished: Boolean(r.isMatchFinished),
          };
        });
      } catch (err) {
        console.error('[Store] Firestore listRecentRooms 실패:', err.message);
      }
    }
    return [...this.memory.values()]
      .sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0))
      .slice(0, limit)
      .map((r) => ({
        code: r.code,
        hostName: r.players?.[0]?.name || '방장',
        createdAt: r.createdAt,
        updatedAt: r.updatedAt,
        playerCount: r.players?.length || 0,
        teamCount: r.teams?.length || 0,
        elapsedTimeSeconds: r.elapsedTimeSeconds || 0,
        isMatchFinished: Boolean(r.isMatchFinished),
      }));
  }
}

export const roomStore = new RoomStore();
