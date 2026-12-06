/*
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package codeblockmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 游戏内改名 + 暂停界面（右 Shift+右键触发）。
 * 全部使用 MC 原生组件：
 *   - EditBox（内置 IMEPreeditOverlay，支持中文输入法预编辑叠加层）
 *   - Button（原生按钮，自带 hover/click 音效）
 * ImeSupport.enable/disable 开关 LWJGL imm32 以支持 Windows 中文输入法。
 * 暂停/继续：单次有效，不存 NBT，重进存档恢复运行。
 */
public class RenameScreen extends Screen {
    private final String oldId;
    private boolean paused;
    private EditBox nameInput;
    private Button pauseButton;
    private String statusMsg = "";
    private int statusColor = 0xFFAAAA;
    /** 已显示到第几条远程编译结果（配合 CodeBlockModClient.compileResultSeq 判断是否有新结果）。 */
    private int lastCompileSeq = 0;

    private static final int PANEL_W = 260;
    private static final int PANEL_H = 190;

    public RenameScreen(String oldId, boolean paused) {
        super(Component.translatable("codeblockmod.screen.rename"));
        this.oldId = oldId == null ? "" : oldId;
        this.paused = paused;
    }

    @Override
    protected void init() {
        ImeSupport.enable();

        int px = (width - PANEL_W) / 2;
        int py = (height - PANEL_H) / 2;

        // ── MC 原生 EditBox（内置 IME 预编辑叠加层，支持中文）──
        int inputW = 200;
        int inputH = 20;
        int ix = (width - inputW) / 2;
        int iy = py + 40;
        nameInput = new EditBox(this.font, ix, iy, inputW, inputH, Component.translatable("codeblockmod.screen.rename"));
        nameInput.setMaxLength(32);
        nameInput.setValue(oldId);
        nameInput.setBordered(true);
        nameInput.setCanLoseFocus(false);
        nameInput.setHint(Component.translatable("codeblockmod.msg.rename_hint"));
        addRenderableWidget(nameInput);
        nameInput.setFocused(true);
        setInitialFocus(nameInput);

        // ── 改名按钮行 ──
        int btnW = 80;
        int btnH = 20;
        int btnY = iy + inputH + 12;
        addRenderableWidget(Button.builder(Component.translatable("codeblockmod.rs.tool.ok"), b -> confirm())
                .bounds(width / 2 - btnW - 6, btnY, btnW, btnH).build());
        addRenderableWidget(Button.builder(Component.translatable("codeblockmod.rs.tool.cancel"), b -> cancel())
                .bounds(width / 2 + 6, btnY, btnW, btnH).build());

        // ── 暂停/继续按钮（单次有效，重进存档恢复）──
        int pauseW = 140;
        int pauseH = 20;
        int pauseY = btnY + btnH + 14;
        pauseButton = Button.builder(
                Component.translatable(paused ? "codeblockmod.screen.rename.run" : "codeblockmod.screen.rename.pause"),
                b -> togglePause()
        ).bounds((width - pauseW) / 2, pauseY, pauseW, pauseH).build();
        addRenderableWidget(pauseButton);

        // ── 远程编译：① 同步客户端代码到服务端 ② 用服务端 javac 编译 ──
        int compileY = pauseY + pauseH + 8;
        addRenderableWidget(Button.builder(Component.translatable("codeblockmod.screen.rename.compile"), b -> remoteCompile())
                .bounds((width - pauseW) / 2, compileY, pauseW, pauseH).build());

        // 打开界面时对齐到当前结果序号，只接收"之后"的新结果
        lastCompileSeq = CodeBlockModClient.compileResultSeq;
    }

    /** 远程编译：把客户端本地代码上传到服务端编译（结果异步回传，见 extractRenderState 里的轮询）。 */
    private void remoteCompile() {
        String err = CodeBlockModClient.remoteCompile(oldId);
        if (err != null) {
            statusMsg = truncate(err, 62);
            statusColor = 0xFFFF6666;
        } else {
            statusMsg = "已上传代码，服务端编译中…";
            statusColor = 0xFFFFAA00;
            // 对齐序号，等服务端回传的下一条新结果
            lastCompileSeq = CodeBlockModClient.compileResultSeq;
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private void togglePause() {
        CodeBlockModClient.togglePause(oldId);
        paused = !paused;
        pauseButton.setMessage(Component.literal(paused ? "\u25B6 开始运行" : "\u23F8 暂停运行"));
        statusMsg = paused ? "已暂停（重进存档恢复）" : "已继续运行";
        statusColor = paused ? 0xFFFFAA00 : 0xFF55FF55;
    }

    private void confirm() {
        String newName = nameInput.getValue().trim();
        if (newName.isEmpty()) {
            statusMsg = "名字不能为空";
            statusColor = 0xFFFF6666;
            return;
        }
        if (newName.equals(oldId)) {
            cancel();
            return;
        }
        if (!isValidName(newName)) {
            statusMsg = "仅允许字母、数字、下划线、中文";
            statusColor = 0xFFFF6666;
            return;
        }
        CodeBlockModClient.renameBlock(oldId, newName);
        cancel();
    }

    private void cancel() {
        Minecraft.getInstance().setScreenAndShow(null);
    }

    private static boolean isValidName(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_' || (c >= '\u4e00' && c <= '\u9fff'))) {
                return false;
            }
        }
        return true;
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

        // 标题
        g.centeredText(font, "\u00A7e\u00A7l代码方块设置", width / 2, py + 8, 0xFFFFFFFF);
        g.centeredText(font, "\u00A77代码文件将变为 CB_<名字>.java", width / 2, py + 24, 0xFF9AA0A6);

        // 远程编译结果（服务端异步回传，网络线程写入 → 渲染线程这里取）
        int seq = CodeBlockModClient.compileResultSeq;
        if (seq != lastCompileSeq) {
            lastCompileSeq = seq;
            statusMsg = truncate(CodeBlockModClient.compileResultMsg, 62);
            statusColor = CodeBlockModClient.compileResultOk ? 0xFF55FF55 : 0xFFFF6666;
        }

        // 分隔线
        int sepY = py + 162;
        g.fill(px + 16, sepY, px + PANEL_W - 16, sepY + 1, 0xFF3a3a44);

        // 状态消息
        if (!statusMsg.isEmpty()) {
            g.centeredText(font, statusMsg, width / 2, py + PANEL_H - 14, statusColor);
        }

        // 让 Screen 渲染原生 widget（EditBox + Button 自行渲染）
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            cancel();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        // 其他按键（退格、方向键、字符输入等）交给 EditBox 处理
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        ImeSupport.disable();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
