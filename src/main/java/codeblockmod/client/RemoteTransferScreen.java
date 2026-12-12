package codeblockmod.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import codeblockmod.block.RemoteTransferBlockEntity;

import java.util.ArrayList;
import java.util.List;

public class RemoteTransferScreen extends Screen {

    private static final int PANEL_W = 340;
    private static final int PANEL_H = 400;
    private static final int ROW_H = 26;
    private static final int MAX_VISIBLE_ROWS = 8;

    private EditBox ownIdInput;
    private EditBox pairedIdInput;
    private RemoteTransferBlockEntity be;

    /** 组端口编辑副本（索引=组号，-1=空/忽略）。 */
    private final List<Integer> portList = new ArrayList<>();
    private final List<EditBox> portInputs = new ArrayList<>();
    private int scrollOffset = 0;

    public RemoteTransferScreen(RemoteTransferBlockEntity be) {
        super(Component.literal("远程传输方块"));
        this.be = be;
    }

    @Override
    protected void init() {
        portList.clear();
        portList.addAll(be.getPorts());
        scrollOffset = 0;
        refresh();
    }

    /** 全量重建控件（结构变化/打开时调用）。 */
    private void refresh() {
        clearWidgets();
        portInputs.clear();

        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        this.ownIdInput = new EditBox(this.font, px + 110, py + 30, PANEL_W - 130, 18, Component.literal(""));
        this.ownIdInput.setValue(be.getOwnId());
        this.ownIdInput.setHint(Component.literal("本方块编号"));
        this.addRenderableWidget(this.ownIdInput);

        this.pairedIdInput = new EditBox(this.font, px + 110, py + 54, PANEL_W - 130, 18, Component.literal(""));
        this.pairedIdInput.setValue(be.getPairedId());
        this.pairedIdInput.setHint(Component.literal("配对方块编号"));
        this.addRenderableWidget(this.pairedIdInput);

        int visibleCount = Math.max(0, Math.min(portList.size() - scrollOffset, MAX_VISIBLE_ROWS));
        for (int v = 0; v < visibleCount; v++) {
            int gi = scrollOffset + v;
            int y = rowY(v);

            EditBox box = new EditBox(this.font, px + 96, y + 3, 60, 18, Component.literal(""));
            Integer val = portList.get(gi);
            box.setValue(val == null || val < 0 ? "" : String.valueOf(val));
            box.setHint(Component.literal("0-5"));
            this.addRenderableWidget(box);
            portInputs.add(box);

            this.addRenderableWidget(Button.builder(Component.literal("↑"), b -> moveGroup(gi, -1))
                    .bounds(px + 170, y + 2, 20, 20).build());
            this.addRenderableWidget(Button.builder(Component.literal("↓"), b -> moveGroup(gi, 1))
                    .bounds(px + 194, y + 2, 20, 20).build());
            this.addRenderableWidget(Button.builder(Component.literal("✕"), b -> removeGroup(gi))
                    .bounds(px + 218, y + 2, 20, 20).build());
        }

        this.addRenderableWidget(Button.builder(Component.literal("+ 添加组"), b -> addGroup())
                .bounds(px + 96, py + 92 + MAX_VISIBLE_ROWS * ROW_H + 4, 142, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("保存"), b -> save())
                .bounds(px + 20, py + PANEL_H - 30, PANEL_W - 40, 22).build());
    }

    private int rowY(int visibleIndex) {
        int py = (height - PANEL_H) / 2;
        return py + 92 + visibleIndex * ROW_H;
    }

    /** 结构变化前把输入框当前值写回 portList。 */
    private void flushInputs() {
        for (int v = 0; v < portInputs.size(); v++) {
            int gi = scrollOffset + v;
            if (gi >= portList.size()) break;
            portList.set(gi, parsePort(portInputs.get(v).getValue()));
        }
    }

    private int parsePort(String s) {
        if (s == null || s.trim().isEmpty()) return -1;
        try {
            int v = Integer.parseInt(s.trim());
            return (v >= 0 && v <= 5) ? v : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    private void addGroup() {
        flushInputs();
        portList.add(-1);
        if (portList.size() > MAX_VISIBLE_ROWS) {
            scrollOffset = portList.size() - MAX_VISIBLE_ROWS;
        }
        refresh();
    }

    private void removeGroup(int index) {
        flushInputs();
        if (index >= 0 && index < portList.size()) {
            portList.remove(index);
        }
        if (portList.size() <= MAX_VISIBLE_ROWS) {
            scrollOffset = 0;
        } else if (scrollOffset > portList.size() - 1) {
            scrollOffset = portList.size() - 1;
        }
        refresh();
    }

    private void moveGroup(int index, int delta) {
        flushInputs();
        int target = index + delta;
        if (index < 0 || index >= portList.size()) return;
        if (target < 0 || target >= portList.size()) return;
        Integer v = portList.remove(index);
        portList.add(target, v);
        refresh();
    }

    private void save() {
        flushInputs();
        String ownId = ownIdInput.getValue().trim();
        String pairedId = pairedIdInput.getValue().trim();

        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.server.IntegratedServer server = mc.getSingleplayerServer();
        System.err.println("[RTB] screen save pos=" + be.getBlockPos() + " ownId=" + ownId
                + " pairedId=" + pairedId + " ports=" + portList + " singleplayer=" + (server != null));
        // 客户端 BE 立即更新（重开面板马上能看到刚保存的值）
        be.setOwnId(ownId);
        be.setPairedId(pairedId);
        be.setPorts(portList);
        if (server != null) {
            // 单人模式：静态队列由服务端 tick 直接处理
            codeblockmod.block.RemoteTransferBlockEntity.queueUpdate(
                    be.getBlockPos(), ownId, pairedId, portList);
        } else {
            // 多人模式：C2S 包（ports 序列化传输）
            codeblockmod.client.RenamePacket.sendRemoteTransferConfig(
                    be.getBlockPos().getX(), be.getBlockPos().getY(), be.getBlockPos().getZ(),
                    ownId, pairedId, codeblockmod.block.RemoteTransferBlockEntity.serializePorts(portList));
        }
        this.onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xC0101018);

        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        g.fill(px - 2, py - 2, px + PANEL_W + 2, py + PANEL_H + 2, 0xFF2a2a33);
        g.fill(px, py, px + PANEL_W, py + PANEL_H, 0xFF1c1c24);

        g.centeredText(font, "\u00A7e\u00A7l远程传输方块", width / 2, py + 8, 0xFFFFFFFF);

        g.text(font, "\u00A77本方块编号", px + 20, py + 34, 0xFFAAAAAA);
        g.text(font, "\u00A77配对方块编号", px + 20, py + 58, 0xFFAAAAAA);
        g.text(font, "\u00A77端口组（0下 1上 2北 3南 4西 5东）", px + 20, py + 80, 0xFFAAAAAA);

        int visibleCount = Math.max(0, Math.min(portList.size() - scrollOffset, MAX_VISIBLE_ROWS));
        for (int v = 0; v < visibleCount; v++) {
            int y = rowY(v);
            g.text(font, "\u00A77组 " + (scrollOffset + v + 1), px + 40, y + 9, 0xFFAAAAAA);
        }

        g.text(font, "\u00A77同组号互相桥接：A 组1 口 ↔ B 组1 口；单边缺组不生效", px + 20, py + PANEL_H - 62, 0xFF888888);
        g.text(font, "\u00A77空列表=全向模式；空端口=该组忽略", px + 20, py + PANEL_H - 48, 0xFF888888);

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
