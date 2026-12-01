package com.havana.domino.service;

import com.havana.domino.model.GameRoom;

/**
 * 房間管理服務：建立房間、加入房間。
 * 當第 4 位玩家加入時自動觸發 {@link GameEngineService#initGame(GameRoom)}。
 */
public interface MatchmakingService {

    /**
     * 建立新房間，房主立即成為第一位玩家。
     *
     * @param hostName 房主顯示名稱
     * @return 初始化完成的 GameRoom（status = WAITING）
     */
    GameRoom createRoom(String hostName);

    /**
     * 加入現有房間。
     *
     * @param roomId     目標房間 ID
     * @param playerName 玩家顯示名稱
     * @return 更新後的 GameRoom（若 4 人滿員則 status = IN_PROGRESS）
     * @throws com.havana.domino.exception.RoomNotFoundException 房間不存在
     * @throws com.havana.domino.exception.RoomFullException    房間已滿
     */
    GameRoom joinRoom(String roomId, String playerName);

    /**
     * 建立單人對戰房間（1 人類 + 3 AI 玩家），立即初始化遊戲。
     *
     * @param hostName 玩家（人類）的顯示名稱
     * @return 初始化完成的 GameRoom（status = IN_PROGRESS）
     */
    GameRoom createSoloRoom(String hostName);

    /**
     * 取得房間狀態；若不存在拋出 {@link com.havana.domino.exception.RoomNotFoundException}。
     */
    GameRoom getRoom(String roomId);

    /**
     * 玩家離開（放棄）遊戲。
     *
     * <p>處理規則：
     * <ul>
     *   <li>將該玩家 {@code connected} 設為 {@code false}（不從 players 列表移除）</li>
     *   <li>WAITING 房間：若已無任何連線中的人類玩家，刪除該房間</li>
     *   <li>IN_PROGRESS 房間：若僅剩一位（或零位）連線中的人類玩家，
     *       遊戲結束（FINISHED），唯一剩餘者為勝者</li>
     *   <li>IN_PROGRESS 房間：若離開者為當前輪次玩家（或當前輪次玩家已斷線），
     *       推進回合至下一位連線中的玩家</li>
     * </ul>
     *
     * @param roomId   房間 ID
     * @param playerId 離開的玩家 ID
     * @return 更新後的 GameRoom（若房間被刪除，回傳刪除前的房間物件）
     * @throws com.havana.domino.exception.RoomNotFoundException   房間不存在
     * @throws IllegalArgumentException                              玩家不存在於房間
     */
    GameRoom playerLeavesRoom(String roomId, String playerId);
}
