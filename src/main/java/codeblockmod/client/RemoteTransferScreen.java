package codeblockmod.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;

import codeblockmod.block.RemoteTransferBlockEntity;

public class RemoteTransferScreen extends Screen {

    private static final int PANEL_W = 260;
    private static final int PANEL_H = 140;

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

        // Own ID input
        this.ownIdInput = new EditBox(this.font, px + 30, py + 30, PANEL_W - 60, 20, Component.literal(""));
        this.ownIdInput.setValue(be.getOwnId());
        this.ownIdInput.setHint(Component.literal("本方块编号"));
        this.addRenderableWidget(this.ownIdInput);

        // Paired ID input
        this.pairedIdInput = new EditBox(this.font, px + 30, py + 56, PANEL_W - 60, 20, Component.literal(""));
        this.pairedIdInput.setValue(be.getPairedId());
        this.pairedIdInput.setHint(Component.literal("配对方块编号"));
        this.addRenderableWidget(this.pairedIdInput);

        // Send Face input (default 0)
        this.sendFaceInput = new EditBox(this.font, px + 30, py + 82, PANEL_W - 60, 20, Component.literal(""));
        this.sendFaceInput.setValue(be.getSendFace() >= 0 ? String.valueOf(be.getSendFace()) : "0");
        this.sendFaceInput.setHint(Component.literal("发送面 0-5"));
        this.addRenderableWidget(this.sendFaceInput);

        // Save button (taller)
        this.addRenderableWidget(Button.builder(Component.literal("保存"), b -> save())
                .bounds(px + 30, py + PANEL_H - 24, PANEL_W - 60, 20).build());
    }

    private void save() {
        be.setOwnId(ownIdInput.getValue());
        be.setPairedId(pairedIdInput.getValue());
        try { be.setSendFace(Integer.parseInt(sendFaceInput.getValue().trim())); } catch (Exception e) { be.setSendFace(0); }
        if (be.getLevel() != null) be.getLevel().updateNeighborsAt(be.getBlockPos(), codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // 半透明遮罩
        g.fill(0, 0, width, height, 0xC0101018);

        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        // 面板背景
        g.fill(px - 2, py - 2, px + PANEL_W + 2, py + PANEL_H + 2, 0xFF2a2a33);
        g.fill(px, py, px + PANEL_W, py + PANEL_H, 0xFF1c1c24);

        // 让 Screen 渲染原生 widget（同 RenameScreen 最后调用）
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
