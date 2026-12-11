package codeblockmod.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;

import codeblockmod.block.RemoteTransferBlockEntity;

public class RemoteTransferScreen extends Screen {

    private static final int PANEL_W = 300;
    private static final int PANEL_H = 200;

    private EditBox ownIdInput;
    private EditBox pairedIdInput;
    private EditBox sendFaceInput;
    private RemoteTransferBlockEntity be;

    public RemoteTransferScreen(RemoteTransferBlockEntity be) {
        super(Component.literal("Remote Transfer Block"));
        this.be = be;
    }

    @Override
    protected void init() {
        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        // Own ID label + EditBox
        this.addRenderableWidget(Button.builder(Component.literal("Own ID"), b -> {})
                .bounds(px + 20, py + 30, PANEL_W - 40, 18).build());
        this.ownIdInput = new EditBox(this.font, px + 20, py + 50, PANEL_W - 40, 20, Component.literal(""));
        this.ownIdInput.setValue(be.getOwnId());
        this.addRenderableWidget(this.ownIdInput);

        // Paired ID label + EditBox
        this.addRenderableWidget(Button.builder(Component.literal("Paired ID"), b -> {})
                .bounds(px + 20, py + 78, PANEL_W - 40, 18).build());
        this.pairedIdInput = new EditBox(this.font, px + 20, py + 98, PANEL_W - 40, 20, Component.literal(""));
        this.pairedIdInput.setValue(be.getPairedId());
        this.addRenderableWidget(this.pairedIdInput);

        // Send Face label + EditBox
        this.addRenderableWidget(Button.builder(Component.literal("Send Face (0-5)"), b -> {})
                .bounds(px + 20, py + 126, PANEL_W - 40, 18).build());
        this.sendFaceInput = new EditBox(this.font, px + 20, py + 146, PANEL_W - 40, 20, Component.literal(""));
        this.sendFaceInput.setValue(String.valueOf(be.getSendFace()));
        this.addRenderableWidget(this.sendFaceInput);

        // Save / Unbind buttons
        this.addRenderableWidget(Button.builder(Component.literal("Save"), b -> save())
                .bounds(px + 20, py + PANEL_H - 20, 130, 16).build());
        this.addRenderableWidget(Button.builder(Component.literal("Unbind"), b -> { be.setPairedId(""); })
                .bounds(px + 170, py + PANEL_H - 20, 110, 16).build());
    }

    private void save() {
        be.setOwnId(ownIdInput.getValue());
        be.setPairedId(pairedIdInput.getValue());
        try { be.setSendFace(Integer.parseInt(sendFaceInput.getValue().trim())); } catch (Exception e) { be.setSendFace(-1); }
        if (be.getLevel() != null) be.getLevel().updateNeighborsAt(be.getBlockPos(), codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // 半透明遮罩（同 RenameScreen）
        g.fill(0, 0, width, height, 0xC0101018);

        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        // 面板背景（外框+内框，同 RenameScreen）
        g.fill(px - 2, py - 2, px + PANEL_W + 2, py + PANEL_H + 2, 0xFF2a2a33);
        g.fill(px, py, px + PANEL_W, py + PANEL_H, 0xFF1c1c24);

        // 标题
        g.centeredText(font, "\u00A7e\u00A7lRemote Transfer Block", width / 2, py + 8, 0xFFFFFFFF);

        // 让 Screen 渲染原生 widget（同 RenameScreen 最后调用）
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
