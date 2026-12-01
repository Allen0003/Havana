import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

/**
 * 遊戲 REST API 服務。
 *
 * 負責與後端 REST 端點溝通的集中管理，
 * 與 WebSocket 即時廣播互補（見專案規範 1.3）。
 */
@Injectable({
  providedIn: 'root'
})
export class GameApiService {
  private http = inject(HttpClient);
  private baseUrl = environment.apiBaseUrl;

  /** 通知後端玩家離開（放棄）遊戲：DELETE /api/rooms/{roomId}/players/{playerId} */
  playerLeavesRoom(roomId: string, playerId: string): Observable<void> {
    return this.http.delete<void>(
      `${this.baseUrl}/rooms/${roomId}/players/${playerId}`
    );
  }
}
