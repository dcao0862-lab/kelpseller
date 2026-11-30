package com.dropfast;

// DropFast: mod Fabric (client-only) cho Minecraft Java 1.21.11, mappings Yarn.
// Thêm 3 nút vào màn hình rương, nằm phía trên khung rương:
//   Steal = lấy nhanh tất cả item trong rương vào túi đồ
//   Dump  = bỏ nhanh tất cả item trong túi đồ vào rương
//   Drop  = vứt tất cả item trong túi đồ ra ngoài
// Mỗi nút làm việc dần qua vài tick (không dồn một lúc) để đỡ bị server coi là spam.
// CHƯA ĐƯỢC BIÊN DỊCH/CHẠY THỬ trong game.

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public class DropFastClient implements ClientModInitializer {

    // ===== CẤU HÌNH =====
    static final int STEAL_X = 0;            // vị trí nút Steal tính từ mép trái khung rương
    static final int DUMP_X = 42;            // vị trí nút Dump
    static final int DROP_X = 84;            // vị trí nút Drop
    static final int BUTTON_Y = -23;         // vị trí nút tính từ mép trên khung rương (âm = nằm phía trên)
    static final int BUTTON_W = 38;          // chiều rộng nút
    static final int BUTTON_H = 18;          // chiều cao nút
    static final int CLICKS_PER_TICK = 9;    // số thao tác mỗi tick (9 = 36 ô xong trong 4 tick)
    static final boolean DUMP_HOTBAR = true; // true = Dump cả 9 ô thanh nhanh, false = chỉ Dump 27 ô túi đồ chính
    // =====================

    private record Click(int slot, int button, SlotActionType type) { }

    private final Deque<Click> queue = new ArrayDeque<>(); // các thao tác còn phải làm
    private int syncId = -1;                                // menu rương đang thao tác

    @Override
    public void onInitializeClient() {
        // Thêm 3 nút mỗi khi một màn hình rương được mở
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof GenericContainerScreen chestScreen)) return;
            int rows = chestScreen.getScreenHandler().getRows();
            int guiLeft = (scaledWidth - 176) / 2;
            int guiTop = (scaledHeight - (114 + rows * 18)) / 2;
            int y = guiTop + BUTTON_Y;
            List<ClickableWidget> buttons = Screens.getButtons(screen);
            buttons.add(makeButton("Steal", guiLeft + STEAL_X, y, b -> steal(client, chestScreen)));
            buttons.add(makeButton("Dump", guiLeft + DUMP_X, y, b -> dump(client, chestScreen)));
            buttons.add(makeButton("Drop", guiLeft + DROP_X, y, b -> drop(client, chestScreen)));
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static ButtonWidget makeButton(String label, int x, int y, ButtonWidget.PressAction action) {
        return ButtonWidget.builder(Text.literal(label), action)
                .dimensions(x, y, BUTTON_W, BUTTON_H)
                .build();
    }

    private void log(MinecraftClient mc, String msg) {
        if (mc.player != null) mc.player.sendMessage(Text.literal("[DropFast] " + msg), false);
    }

    /** Bắt đầu một thao tác mới: xóa hàng đợi cũ và ghi nhớ menu rương đang mở. */
    private GenericContainerScreenHandler begin(MinecraftClient mc, GenericContainerScreen screen) {
        if (mc.player == null) return null;
        queue.clear();
        GenericContainerScreenHandler h = screen.getScreenHandler();
        syncId = h.syncId;
        return h;
    }

    /** Steal: shift-click mọi ô có item trong rương để chuyển vào túi đồ. */
    private void steal(MinecraftClient mc, GenericContainerScreen screen) {
        GenericContainerScreenHandler h = begin(mc, screen);
        if (h == null) return;
        int chestSlots = h.getRows() * 9;
        for (int i = 0; i < chestSlots; i++) {
            if (!h.getSlot(i).getStack().isEmpty()) queue.add(new Click(i, 0, SlotActionType.QUICK_MOVE));
        }
        if (queue.isEmpty()) log(mc, "Rương đang trống");
    }

    /** Dump: shift-click mọi ô có item trong túi đồ để chuyển vào rương. */
    private void dump(MinecraftClient mc, GenericContainerScreen screen) {
        GenericContainerScreenHandler h = begin(mc, screen);
        if (h == null) return;
        int from = h.getRows() * 9;                                  // sau phần rương là 27 ô túi đồ rồi 9 ô thanh nhanh
        int to = DUMP_HOTBAR ? h.slots.size() : h.slots.size() - 9;
        for (int i = from; i < to; i++) {
            if (!h.getSlot(i).getStack().isEmpty()) queue.add(new Click(i, 0, SlotActionType.QUICK_MOVE));
        }
        if (queue.isEmpty()) log(mc, "Túi đồ đang trống");
    }

    /** Drop: vứt cả chồng ở mọi ô túi đồ (27 ô túi + 9 ô thanh nhanh). Không đụng tới giáp và tay trái. */
    private void drop(MinecraftClient mc, GenericContainerScreen screen) {
        GenericContainerScreenHandler h = begin(mc, screen);
        if (h == null) return;
        for (int i = h.slots.size() - 36; i < h.slots.size(); i++) {
            if (!h.getSlot(i).getStack().isEmpty()) queue.add(new Click(i, 1, SlotActionType.THROW)); // nút 1 = vứt cả chồng
        }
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
        for (int n = 0; n < CLICKS_PER_TICK && !queue.isEmpty(); n++) {
            Click c = queue.poll();
            mc.interactionManager.clickSlot(syncId, c.slot(), c.button(), c.type(), p);
        }
    }
}
