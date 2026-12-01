import React, { useEffect, useState } from 'react';
import { HomePage } from './pages/HomePage';
import { RoomPage } from './pages/RoomPage';

function getRoomCodeFromPath(): string | null {
  const match = window.location.pathname.match(/^\/room\/([A-Za-z0-9]+)/i);
  return match ? match[1].toUpperCase() : null;
}

export const App: React.FC = () => {
  const [roomCode, setRoomCode] = useState<string | null>(() => getRoomCodeFromPath());

  useEffect(() => {
    const onPop = () => setRoomCode(getRoomCodeFromPath());
    window.addEventListener('popstate', onPop);
    return () => window.removeEventListener('popstate', onPop);
  }, []);

  const enterRoom = (code: string) => {
    const upper = code.toUpperCase();
    window.history.pushState({}, '', `/room/${upper}`);
    setRoomCode(upper);
  };

  const goHome = () => {
    window.history.pushState({}, '', '/');
    setRoomCode(null);
  };

  if (roomCode) {
    return <RoomPage roomCode={roomCode} onGoHome={goHome} />;
  }
  return <HomePage onEnterRoom={enterRoom} />;
};

export default App;
