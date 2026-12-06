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

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import net.minecraft.client.Minecraft;

/**
 * 第二原生窗口渲染器 - OpenGL后端（AMD显卡专用）。
 *
 * AMD驱动下Vulkan多上下文不稳定，强制使用纯OpenGL。
 * 每次渲染前重新绑定上下文，确保AMD驱动稳定。
 */
public class SecondWindowOpenGLRenderer {

    private static final int WINDOW_WIDTH = 400;
    private static final int WINDOW_HEIGHT = 300;
    private static final int WINDOW_X = 100;
    private static final int WINDOW_Y = 100;

    private long windowHandle = 0L;
    private boolean initialized = false;

    public void initWindow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null || mc.getWindow().handle() == 0L) {
            System.err.println("[CodeBlockMod] 主窗口未就绪，跳过OpenGL窗口创建");
            return;
        }

        // 创建独立上下文窗口
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_TRUE);

        windowHandle = GLFW.glfwCreateWindow(WINDOW_WIDTH, WINDOW_HEIGHT,
                "CodeBlockMod (OpenGL)", MemoryUtil.NULL, MemoryUtil.NULL);

        if (windowHandle == 0L) {
            System.err.println("[CodeBlockMod] OpenGL窗口创建失败");
            return;
        }

        // 绑定上下文并设置视口
        GLFW.glfwMakeContextCurrent(windowHandle);
        GL11.glViewport(0, 0, WINDOW_WIDTH, WINDOW_HEIGHT);

        // 设置位置并显示
        GLFW.glfwSetWindowPos(windowHandle, WINDOW_X, WINDOW_Y);
        GLFW.glfwShowWindow(windowHandle);

        initialized = true;
        System.out.println("[CodeBlockMod] OpenGL第二窗口创建成功: " + WINDOW_WIDTH + "x" + WINDOW_HEIGHT);
    }

    /**
     * 每帧渲染（必须从MC主线程调用）
     */
    public void hudRender() {
        if (!initialized || windowHandle == 0L) {
            return;
        }

        // 每次渲染前重新绑定上下文（AMD驱动要求）
        GLFW.glfwMakeContextCurrent(windowHandle);

        // 只清屏
        GL11.glClearColor(0.1f, 0.2f, 0.4f, 1.0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GLFW.glfwSwapBuffers(windowHandle);
    }

    public void cleanup() {
        if (windowHandle != 0L) {
            GLFW.glfwDestroyWindow(windowHandle);
            windowHandle = 0L;
            initialized = false;
        }
    }

    public boolean isReady() {
        return initialized && windowHandle != 0L;
    }
}
