package com.dropfast;

// DropFast: mod Fabric (client-only) cho Minecraft Java 1.21.11, mappings Yarn.
// Thêm nút "Drop" vào màn hình rương (cạnh Steal và Dump). Bấm nút này sẽ vứt tất cả item trong túi đồ
// (27 ô túi đồ + 9 ô thanh nhanh) ra ngoài. Không đụng tới giáp và tay trái.
// CHƯA ĐƯỢC BIÊN DỊCH/CHẠY THỬ trong game.

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

import java.util.ArrayDeque;
import java.util.Deque;

public class DropFastClient implements ClientModInitializer {

    // ===== CẤU HÌNH =====
    static final int BUTTON_X = 84;         // vị trí nút tính từ mép trái khung rương (Steal ở 0, Dump ở 42)
    static final int BUTTON_Y = -23;        // vị trí nút tính từ mép trên khung rương (âm = nằm phía trên)
    static final int BUTTON_W = 38;         // chiều rộng nút
    static final int BUTTON_H = 18;         // chiều cao nút
    static final int DROPS_PER_TICK = 9;    // số ô vứt mỗi tick (9 = xong 36 ô trong 4 tick, đỡ bị server coi là spam)
    // =====================

    private final Deque<Integer> queue = new ArrayDeque<>(); // các ô còn phải vứt
    private int syncId = -1;                                  // menu rương đang vứt đồ

    @Override
    public void onInitializeClient() {
        // Thêm nút Drop mỗi khi một màn hình rương được mở
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof GenericContainerScreen chestScreen)) return;
            int rows = chestScreen.getScreenHandler().getRows();
            int guiLeft = (scaledWidth - 176) / 2;
            int guiTop = (scaledHeight - (114 + rows * 18)) / 2;
            ButtonWidget drop = ButtonWidget.builder(Text.literal("Drop"), b -> startDrop(client, chestScreen))
                    .dimensions(guiLeft + BUTTON_X, guiTop + BUTTON_Y, BUTTON_W, BUTTON_H)
                    .build();
            Screens.getButtons(screen).add(drop);
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void log(MinecraftClient mc, String msg) {
        if (mc.player != null) mc.player.sendMessage(Text.literal("[DropFast] " + msg), false);
    }

    /** Bấm nút Drop: lập danh sách các ô túi đồ đang có item rồi vứt dần. */
    private void startDrop(MinecraftClient mc, GenericContainerScreen screen) {
        if (mc.player == null) return;
        GenericContainerScreenHandler h = screen.getScreenHandler();
        queue.clear();
        // 36 ô cuối của menu rương là túi đồ của người chơi (27 ô túi + 9 ô thanh nhanh)
        for (int i = h.slots.size() - 36; i < h.slots.size(); i++) {
            if (!h.getSlot(i).getStack().isEmpty()) queue.add(i);
        }
        syncId = h.syncId;
        if (queue.isEmpty()) log(mc, "Túi đồ đang trống");
    }

    private void tick(MinecraftClient mc) {
        if (queue.isEmpty()) return;
        ClientPlayerEntity p = mc.player;
        // Đóng rương giữa chừng thì dừng, tránh bấm nhầm vào menu khác
        if (p == null || mc.interactionManager == null || p.currentScreenHandler.syncId != syncId) {
            queue.clear();
            return;
        }
        for (int n = 0; n < DROPS_PER_TICK && !queue.isEmpty(); n++) {
            int slot = queue.poll();
            // THROW với nút 1 = vứt cả chồng (giống Ctrl+Q)
            mc.interactionManager.clickSlot(syncId, slot, 1, SlotActionType.THROW, p);
        }
    }
}
