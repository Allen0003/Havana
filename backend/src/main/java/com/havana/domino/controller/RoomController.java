package com.havana.domino.controller;

import com.havana.domino.dto.*;
import com.havana.domino.model.GameRoom;
import com.havana.domino.model.GameStatus;
import com.havana.domino.model.Player;
import com.havana.domino.service.MatchmakingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST API：遊戲房間管理。
 *
 * <pre>
 * POST  /api/rooms               建立房間
 * POST  /api/rooms/solo          建立單人 VS AI 房間
 * POST  /api/rooms/{roomId}/join 加入房間
 * GET   /api/rooms/{roomId}      查詢房間狀態
 * GET   /api/rooms/{roomId}/hand 查詢個人手牌
 * DELETE /api/rooms/{roomId}/players/{playerId} 玩家離開遊戲
 * </pre>
 */
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private static final String TOPIC_PREFIX = "/topic/room/";

    private final MatchmakingService matchmakingService;
    private final SimpMessagingTemplate messagingTemplate;

    public RoomController(MatchmakingService matchmakingService,
                          SimpMessagingTemplate messagingTemplate) {
        this.matchmakingService = matchmakingService;
        this.messagingTemplate  = messagingTemplate;
    }

    /**
     * 建立單人對戰房間（1 人 + 3 AI），立即開始遊戲。
     * 回傳 201 Created 與 {@link CreateRoomResponse}。
     */
    @PostMapping("/solo")
    public ResponseEntity<CreateRoomResponse> createSoloRoom(
            @Valid @RequestBody CreateRoomRequest request) {

        GameRoom room = matchmakingService.createSoloRoom(request.hostName());
        String hostPlayerId = room.getPlayers().stream()
                .filter(p -> !p.isAi())
                .findFirst()
                .map(Player::getId)
                .orElseThrow();

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new CreateRoomResponse(room.getRoomId(), room.getStatus(), hostPlayerId));
    }

    /**
     * 建立新遊戲房間。
     * 回傳 201 Created 與 {@link CreateRoomResponse}。
     */
    @PostMapping
    public ResponseEntity<CreateRoomResponse> createRoom(
            @Valid @RequestBody CreateRoomRequest request) {

        GameRoom room = matchmakingService.createRoom(request.hostName());
        String hostPlayerId = room.getPlayers().get(0).getId();

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new CreateRoomResponse(room.getRoomId(), room.getStatus(), hostPlayerId));
    }

    /**
     * 加入現有房間。
     * 回傳 200 OK 與 {@link JoinRoomResponse}。
     * 若房間不存在回 404；若房間已滿回 409。
     */
    @PostMapping("/{roomId}/join")
    public ResponseEntity<JoinRoomResponse> joinRoom(
            @PathVariable String roomId,
            @Valid @RequestBody JoinRoomRequest request) {

        GameRoom room = matchmakingService.joinRoom(roomId, request.playerName());
        String newPlayerId = room.getPlayers()
                .get(room.getPlayers().size() - 1).getId();

        return ResponseEntity.ok(new JoinRoomResponse(
                true,
                newPlayerId,
                room.getPlayers().stream().map(PlayerDTO::from).toList()
        ));
    }

    /**
     * 查詢房間目前狀態（廣播安全的 GameRoomDTO）。
     * 若房間不存在回 404。
     */
    @GetMapping("/{roomId}")
    public ResponseEntity<GameRoomDTO> getRoom(@PathVariable String roomId) {
        GameRoom room = matchmakingService.getRoom(roomId);
        return ResponseEntity.ok(GameRoomDTO.from(room));
    }

    /**
     * 取得指定玩家的個人手牌（僅限本人查詢）。
     *
     * @param roomId   房間 ID
     * @param playerId 查詢者的玩家 ID
     * @return 該玩家目前的手牌列表
     */
    @GetMapping("/{roomId}/hand")
    public ResponseEntity<List<TileDTO>> getHand(
            @PathVariable String roomId,
            @RequestParam String playerId) {

        GameRoom room = matchmakingService.getRoom(roomId);
        Player player = room.findPlayer(playerId);
        List<TileDTO> hand = player.getHand().stream()
                .map(TileDTO::from)
                .toList();
        return ResponseEntity.ok(hand);
    }

    /**
     * 玩家離開（放棄）遊戲。
     * 回傳 204 No Content；狀態變更透過 WebSocket 廣播至 /topic/room/{roomId}。
     * 若房間不存在回 404；玩家不存在於房間回 400。
     */
    @DeleteMapping("/{roomId}/players/{playerId}")
    public ResponseEntity<Void> playerLeaves(
            @PathVariable String roomId,
            @PathVariable String playerId) {

        GameRoom room = matchmakingService.playerLeavesRoom(roomId, playerId);

        // WAITING 房間（含被刪除者）沒有遊戲頁面訂閱者，無需廣播
        if (room.getStatus() != GameStatus.WAITING) {
            messagingTemplate.convertAndSend(
                    TOPIC_PREFIX + roomId, GameRoomDTO.from(room));
        }

        return ResponseEntity.noContent().build();
    }
}
