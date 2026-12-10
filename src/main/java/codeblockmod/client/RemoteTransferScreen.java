package codeblockmod.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;

import codeblockmod.CodeBlockMod;
import codeblockmod.block.RemoteTransferBlockEntity;

/**
 * V3.44 Remote Transfer Block management panel (Shift+Right-click).
 * Set own ID, paired block ID, send/recv face, change binding, unbind, rebind.
 */
public class RemoteTransferScreen extends Screen {

    private EditBox ownIdInput;
    private EditBox pairedIdInput;
    private EditBox sendFaceInput;
    private RemoteTransferBlockEntity be;

    public RemoteTransferScreen(RemoteTransferBlockEntity be) {
        super(Component.translatable("codeblockmod.screen.remote_transfer"));
        this.be = be;
        System.out.println("[CodeBlockMod] RemoteTransferScreen constructed, be=" + (be != null ? be.getBlockPos() : "null"));
    }

    @Override
    protected void init() {
        super.init();
        System.out.println("[CodeBlockMod] RemoteTransferScreen init() called, width=" + this.width + " height=" + this.height);
        int cx = this.width / 2;
        int y = 30;

        // Own ID
        this.addRenderableWidget(Button.builder(Component.literal("Own ID"), b -> {})
                .bounds(cx - 100, y, 200, 20).build());
        this.ownIdInput = new EditBox(this.font, cx - 100, y + 22, 200, 20, Component.literal(""));
        this.ownIdInput.setValue(be.getOwnId());
        this.addRenderableWidget(this.ownIdInput);
        y += 50;

        // Paired ID
        this.addRenderableWidget(Button.builder(Component.literal("Paired ID"), b -> {})
                .bounds(cx - 100, y, 200, 20).build());
        this.pairedIdInput = new EditBox(this.font, cx - 100, y + 22, 200, 20, Component.literal(""));
        this.pairedIdInput.setValue(be.getPairedId());
        this.addRenderableWidget(this.pairedIdInput);
        y += 50;

        // Send face
        this.addRenderableWidget(Button.builder(Component.literal("Send Face (0-5)"), b -> {})
                .bounds(cx - 100, y, 200, 20).build());
        this.sendFaceInput = new EditBox(this.font, cx - 100, y + 22, 200, 20, Component.literal(""));
        this.sendFaceInput.setValue(String.valueOf(be.getSendFace()));
        this.addRenderableWidget(this.sendFaceInput);
        y += 50;

        // Buttons
        this.addRenderableWidget(Button.builder(Component.literal("Save"), b -> save())
                .bounds(cx - 100, y, 98, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Unbind"), b -> unbind())
                .bounds(cx + 2, y, 98, 20).build());
        y += 24;
        this.addRenderableWidget(Button.builder(Component.literal("Rebind"), b -> rebind())
                .bounds(cx - 100, y, 98, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Close"), b -> this.onClose())
                .bounds(cx + 2, y, 98, 20).build());
    }

    private void save() {
        be.setOwnId(ownIdInput.getValue());
        be.setPairedId(pairedIdInput.getValue());
        try { be.setSendFace(Integer.parseInt(sendFaceInput.getValue().trim())); } catch (Exception e) { be.setSendFace(-1); }
        if (be.getLevel() != null) be.getLevel().updateNeighborsAt(be.getBlockPos(), codeblockmod.CodeBlockMod.REMOTE_TRANSFER_BLOCK);
    }

    private void unbind() {
        be.setPairedId("");
    }

    private void rebind() {
        save();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        System.out.println("[CodeBlockMod] RemoteTransferScreen extractRenderState called");
        super.extractRenderState(gfx, mouseX, mouseY, partialTick);
        gfx.fill(0, 0, this.width, this.height, 0xFF1B1B1B);
        gfx.centeredText(this.font, "Remote Transfer Block", this.width / 2, 10, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
