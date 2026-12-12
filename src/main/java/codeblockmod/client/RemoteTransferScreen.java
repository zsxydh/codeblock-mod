package codeblockmod.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;

import codeblockmod.block.RemoteTransferBlockEntity;

public class RemoteTransferScreen extends Screen {

    private static final int PANEL_W = 320;
    private static final int PANEL_H = 240;

    private EditBox ownIdInput;
    private EditBox pairedIdInput;
    private EditBox sendFaceInput;
    private RemoteTransferBlockEntity be;

    public RemoteTransferScreen(RemoteTransferBlockEntity be) {
        super(Component.literal("远程传输方块"));
        this.be = be;
    }

    @Override
    protected void init() {
        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        // Own ID
        this.ownIdInput = new EditBox(this.font, px + 20, py + 36, PANEL_W - 40, 20, Component.literal(""));
        this.ownIdInput.setValue(be.getOwnId());
        this.ownIdInput.setHint(Component.literal("本方块编号"));
        this.addRenderableWidget(this.ownIdInput);

        // Paired ID
        this.pairedIdInput = new EditBox(this.font, px + 20, py + 80, PANEL_W - 40, 20, Component.literal(""));
        this.pairedIdInput.setValue(be.getPairedId());
        this.pairedIdInput.setHint(Component.literal("配对方块编号"));
        this.addRenderableWidget(this.pairedIdInput);

        // 端口（空 = 全向；填 0-5 = 该面既输入也输出）
        this.sendFaceInput = new EditBox(this.font, px + 20, py + 124, PANEL_W - 40, 20, Component.literal(""));
        this.sendFaceInput.setValue(be.getSendFace() >= 0 ? String.valueOf(be.getSendFace()) : "");
        this.sendFaceInput.setHint(Component.literal("端口（空=全向）"));
        this.addRenderableWidget(this.sendFaceInput);

        // Save button
        this.addRenderableWidget(Button.builder(Component.literal("保存"), b -> save())
                .bounds(px + 20, py + PANEL_H - 30, PANEL_W - 40, 22).build());
    }

    private void save() {
        String ownId = ownIdInput.getValue().trim();
        String pairedId = pairedIdInput.getValue().trim();
        String faceRaw = sendFaceInput.getValue().trim();
        int sendFace = -1; // -1 = 全向输出
        if (!faceRaw.isEmpty()) {
            try { sendFace = Integer.parseInt(faceRaw); } catch (Exception e) { sendFace = -1; }
        }

        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.server.IntegratedServer server = mc.getSingleplayerServer();
        System.err.println("[RTB] screen save pos=" + be.getBlockPos() + " ownId=" + ownId
                + " pairedId=" + pairedId + " face=" + sendFace + " singleplayer=" + (server != null));
        // 客户端 BE 立即更新（重开面板马上能看到刚保存的值）
        be.setOwnId(ownId);
        be.setPairedId(pairedId);
        be.setSendFace(sendFace);
        if (server != null) {
            // 单人模式：客户端与服务端同一 JVM，静态队列由服务端 tick 直接处理，不发网络包
            codeblockmod.block.RemoteTransferBlockEntity.queueUpdate(
                    be.getBlockPos(), ownId, pairedId, sendFace);
        } else {
            // 多人模式：C2S 包发到远端服务端处理；NBT 已写入，存档从单人拿到多人照样能用
            codeblockmod.client.RenamePacket.sendRemoteTransferConfig(
                    be.getBlockPos().getX(), be.getBlockPos().getY(), be.getBlockPos().getZ(),
                    ownId, pairedId, sendFace);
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

        // 标题
        g.centeredText(font, "\u00A7e\u00A7l远程传输方块", width / 2, py + 8, 0xFFFFFFFF);

        // 输入框标签
        g.text(font, "\u00A77本方块编号（与配对方互传用）", px + 20, py + 26, 0xFFAAAAAA);
        g.text(font, "\u00A77配对方块编号（两个都填才能互传）", px + 20, py + 56, 0xFFAAAAAA);
        g.text(font, "\u00A77端口（空=全向；0=下 1=上 2=北 3=南 4=西 5=东）", px + 20, py + 86, 0xFFAAAAAA);

        // 底部说明
        g.text(font, "\u00A77双方都填编号才能互传；不填无法互传", px + 20, py + 130, 0xFF888888);
        g.text(font, "\u00A77端口：该面既输入也输出，与配对方端口直接相连", px + 20, py + 144, 0xFF888888);
        g.text(font, "\u00A77例：A 填 1、B 填 2，则 A 的 1 面↔B 的 2 面互通", px + 20, py + 158, 0xFF888888);

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
