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

import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVulkan;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import net.minecraft.client.Minecraft;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 第二原生窗口 - Vulkan 后端渲染器。
 * 完全独立于 OpenGL，绕过 AMD Radeon 760M 的多上下文驱动问题。
 */
public class SecondWindowVulkanRenderer {

    private static final int WINDOW_WIDTH = 400;
    private static final int WINDOW_HEIGHT = 300;
    private static final int MAX_FRAMES_IN_FLIGHT = 2;

    private long windowHandle = 0L;
    private VkInstance instance = null;
    private VkPhysicalDevice physicalDevice = null;
    private VkDevice device = null;
    private long surface = 0L;
    private boolean initialized = false;
    private boolean initFailed = false;
    private boolean backendSelected = false;

    // Queue
    private VkQueue graphicsQueue = null;
    private int queueFamilyIndex = 0;

    // Swapchain
    private long swapchain = 0L;
    private long[] swapchainImages = null;
    private long[] imageViews = null;
    private int swapchainImageCount = 0;

    // Frame sync
    private long[] imageAvailableSemaphores = null;
    private long[] renderFinishedSemaphores = null;
    private long[] inFlightFences = null;

    // Render pass & pipeline
    private long renderPass = 0L;
    private long pipeline = 0L;

    // Framebuffers
    private long[] framebuffers = null;
    private long[] commandPools = null;
    private long[] commandBuffers = null;

    private int currentFrame = 0;
    private boolean swapchainNeedsRebuild = false;
    private int swapchainFormat = 0;
    private int swapchainExtentWidth = 0;
    private int swapchainExtentHeight = 0;

    // ===== 日志纹理 =====
    private static final int TEX_W = 400;
    private static final int TEX_H = 300;
    private long logImage = 0L;
    private long logImageView = 0L;
    private long logSampler = 0L;
    private long logDescriptorSetLayout = 0L;
    private long logDescriptorPool = 0L;
    private long logDescriptorSet = 0L;
    private long logFence = 0L;
    private long logStagingBuffer = 0L;
    private long logStagingMemory = 0L;
    private int logImageLayout = 0;
    private BufferedImage logBitmap = null;
    private String lastLogText = "";

    private static final boolean BUG_MODE = Boolean.getBoolean("codeblock.bugmode");

    // ===== 内嵌 SPIR-V 着色器（合法字节，直接 vkCreateShaderModule 加载）=====
    // Vertex: main() { gl_Position = vec4(0.0, 0.0, 0.0, 1.0); }
    // 输出全屏清屏底色（三角形被 viewport 扩到整屏 → 窗口显示颜色而非纯黑）
    private static final int[] VERTEX_SPIRV = {
        0x07230203, 0x00010000, 0x00000000, 0x0000003f, 0x00000000, 0x00010001, 0x00000000, 0x00020011,
        0x00000000, 0x00030008, 0x00000000, 0x00000001, 0x0004000e, 0x00000001, 0x00000002, 0x6d61696e,
        0x00040005, 0x00000004, 0x00000002, 0x6d61696e, 0x00030005, 0x00000002, 0x00000010, 0x00040007,
        0x00000003, 0x00000002, 0x00000004, 0x00030008, 0x00000004, 0x00040006, 0x00000005, 0x00000004,
        0x0005001d, 0x00000002, 0x00000006, 0x00000000, 0x0005001d, 0x00000002, 0x00000007, 0x3f800000,
        0x0007001d, 0x00000003, 0x00000008, 0x00000006, 0x00000006, 0x00000006, 0x00000007, 0x0004000b,
        0x00000003, 0x00000009, 0x00000001, 0x00000008, 0x00040003, 0x00000004, 0x00000002, 0x00000000,
        0x000300f8, 0x0000000a, 0x00040048, 0x00000009, 0x00000008, 0x000200fd, 0x00010038
    };

    // Fragment: 采样纹理 fragColor = texture(uTex, uv)
    // 纹理 = Java2D 渲染的代码执行日志，400x300 RGBA8
    private static final int[] FRAGMENT_SPIRV = {
        0x07230203, 0x00010000, 0x00000000, 0x00000043, 0x00000000,
        0x00010001, 0x00000000,
        0x00020011, 0x00000000,
        0x00030008, 0x00000000, 0x00000001,
        0x0004000e, 0x00000002, 0x00000002, 0x6d61696e,
        0x00040005, 0x00000004, 0x00000002, 0x6d61696e,
        0x00030005, 0x00000002, 0x00000010,
        0x00040007, 0x00000003, 0x00000002, 0x00000004,
        0x00030008, 0x00000004,
        0x00040006, 0x00000005, 0x00000004,
        0x00090015, 0x00000006, 0x00000002, 0x00000013, 0x00000001, 0x00000008, 0x00000001, 0x00000000, 0x00000000,
        0x00020009, 0x00000007,
        0x00040016, 0x00000008, 0x00000007, 0x00000006,
        0x0004000b, 0x00000008, 0x00000009, 0x00000001,
        0x00040003, 0x00000004, 0x00000002, 0x00000000,
        0x000300f8, 0x0000000a,
        0x00040029, 0x00000008, 0x0000000b, 0x00000009,
        0x00040029, 0x00000003, 0x0000000c, 0x0000000a,
        0x0006008c, 0x00000003, 0x0000000d, 0x00000008, 0x00000009, 0x0000000c, 0x00000000,
        0x00040048, 0x0000000c, 0x0000000d,
        0x000200fd,
        0x00010038
    };

    private static ByteBuffer toSpirvBuffer(int[] code) {
        ByteBuffer buf = ByteBuffer.allocate(code.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        IntBuffer ib = buf.asIntBuffer();
        for (int w : code) ib.put(w);
        buf.rewind();
        return buf;
    }

    private long createShaderModule(int[] code) throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer spirvBuf = toSpirvBuffer(code);
            VkShaderModuleCreateInfo ci = VkShaderModuleCreateInfo.calloc(stack);
            ci.sType(VK10.VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO);
            ci.pCode(spirvBuf);
            // codeSize 是 long 字段，LWJGL 没有 Java setter，用 ncodeSize 直接写 native 内存
            VkShaderModuleCreateInfo.ncodeSize(ci.address(), spirvBuf.remaining());

            LongBuffer pModule = MemoryUtil.memAllocLong(1);
            int r = VK10.vkCreateShaderModule(device, ci, null, pModule);
            if (r != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateShaderModule failed: " + r);
            }
            long handle = pModule.get(0);
            MemoryUtil.memFree(pModule);
            return handle;
        }
    }

    // ===== 构造 / 入口 =====

    public SecondWindowVulkanRenderer() {
        if (BUG_MODE) {
            System.out.println("[CodeBlockMod] [Vulkan] Bug模式已启用");
        }
    }

    public void initBackendSelection() {
        if (backendSelected) return;
        backendSelected = true;
        System.out.println("[CodeBlockMod] [Vulkan] 开始初始化 Vulkan...");
        try {
            initVulkan();
            if (initFailed) {
                System.err.println("[CodeBlockMod] [Vulkan] 初始化失败，跳过后续步骤");
                return;
            }
            createSwapchain();
            if (initFailed) return;
            createRenderPass();
            if (initFailed) return;
            createPipeline();
            if (initFailed) return;
            createFramebuffers();
            if (initFailed) return;
            createCommandPools();
            if (initFailed) return;
            createSyncObjects();
            if (initFailed) return;
            initialized = true;
            System.out.println("[CodeBlockMod] [Vulkan] 初始化成功");
        } catch (Exception e) {
            System.err.println("[CodeBlockMod] [Vulkan] 初始化失败: " + e.getMessage());
            e.printStackTrace();
            initFailed = true;
            cleanupVulkan();
        }
    }

    public void hudRender() {
        if (initFailed) return;  // 失败后永久停住，不再每帧重建
        if (!initialized) {
            initVulkan();
        }
        if (windowHandle == 0L) return;
        renderFrame();
    }

    // ===== Vulkan 初始化 =====

    private void initVulkan() {
        if (initialized) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            System.err.println("[CodeBlockMod] [Vulkan] MC未就绪");
            return;
        }

        long mainHandle = mc.getWindow().handle();
        if (mainHandle == 0L) {
            System.err.println("[CodeBlockMod] [Vulkan] 主窗口句柄为0");
            return;
        }

        try {
            // 1. 创建实例
            createInstance();
            if (instance == null) {
                throw new RuntimeException("VkInstance 创建失败");
            }

            // 2. 选择物理设备
            selectPhysicalDevice();
            if (physicalDevice == null) {
                throw new RuntimeException("找不到可用的物理设备");
            }

            // 3. 创建设备
            createDevice();
            if (device == null) {
                throw new RuntimeException("VkDevice 创建失败");
            }

            // 4. 创建窗口（无OpenGL上下文）
            createWindow();

            // 5. 获取图形队列句柄
            //    根因：导出表的 vkGetDeviceQueue 是 ICD 通用 trampoline，不 dispatch 到具体 device；
            //    必须走 vkGetDeviceProcAddr(device, "vkGetDeviceQueue") 拿 device 绑定的实现。
            Linker linker = Linker.nativeLinker();
            Arena arena = Arena.ofConfined();
            try {
                // --- 取 vkGetDeviceProcAddr 的 FFM handle ---
                java.lang.foreign.SymbolLookup vkLookup =
                        java.lang.foreign.SymbolLookup.libraryLookup("vulkan-1", arena);
                java.lang.foreign.MemorySegment vkGPDPAAddrSeg = vkLookup.findOrThrow("vkGetDeviceProcAddr");
                FunctionDescriptor fdGPDPA = FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,   // 返回函数指针
                        ValueLayout.JAVA_LONG,   // VkDevice
                        ValueLayout.ADDRESS       // pName (pointer to C string, FFM 自动处理)
                );
                java.lang.invoke.MethodHandle getProcAddrMH = linker.downcallHandle(vkGPDPAAddrSeg, fdGPDPA);

                // 分配 C 字符串 "vkGetDeviceQueue\0"（FFM 直接支持）
                MemorySegment cStr = arena.allocateFrom("vkGetDeviceQueue", java.nio.charset.StandardCharsets.US_ASCII);

                // 调 vkGetDeviceProcAddr(device, "vkGetDeviceQueue")
                long fnGetDeviceQueue;
                try {
                    Object result = getProcAddrMH.invoke(device.address(), cStr);
                    fnGetDeviceQueue = (long) result;
                } catch (Throwable t) {
                    throw new RuntimeException("FFM downcall vkGetDeviceProcAddr 失败: " + t, t);
                }

                System.out.println("[CodeBlockMod] [Vulkan] 诊断: vkGetDeviceProcAddr(\"vkGetDeviceQueue\")"
                        + " = 0x" + Long.toHexString(fnGetDeviceQueue)
                        + " deviceAddr=0x" + Long.toHexString(device.address()));

                if (fnGetDeviceQueue == 0L) {
                    // ICD 没给 device 级实现（不应该发生），fallback 试导出表
                    System.err.println("[CodeBlockMod] [Vulkan] vkGetDeviceProcAddr 返回 0，试导出表 vkGetDeviceQueue");
                    java.lang.foreign.MemorySegment exportSeg = vkLookup.findOrThrow("vkGetDeviceQueue");
                    fnGetDeviceQueue = exportSeg.address();
                    System.out.println("[CodeBlockMod] [Vulkan] 使用导出表地址=0x" + Long.toHexString(fnGetDeviceQueue));
                }

                // FFM downcall device 绑定的 vkGetDeviceQueue 实现
                //    用 invokeExact + 显式 MethodType 锁定 ABI，避免 invoke 的类型推断偏差
                FunctionDescriptor fdGetQueue = FunctionDescriptor.ofVoid(
                        ValueLayout.JAVA_LONG,   // VkDevice
                        ValueLayout.JAVA_INT,     // familyIndex
                        ValueLayout.JAVA_INT,     // queueIndex
                        ValueLayout.JAVA_LONG     // pQueueAddr (out)
                );
                MemorySegment fnSeg = MemorySegment.ofAddress(fnGetDeviceQueue);
                java.lang.invoke.MethodHandle getQueueMH = linker.downcallHandle(fnSeg, fdGetQueue);
                // 显式 MethodType: (long, int, int, long) → void
                java.lang.invoke.MethodType exactType = java.lang.invoke.MethodType.methodType(
                        void.class, long.class, int.class, int.class, long.class);
                java.lang.invoke.MethodHandle getQueueExact = getQueueMH.asType(exactType);

                MemorySegment pQueueMem = arena.allocate(ValueLayout.JAVA_LONG);
                long pQueueAddr = pQueueMem.address();
                try {
                    getQueueExact.invokeExact(device.address(), (int) queueFamilyIndex, 0, pQueueAddr);
                } catch (Throwable t) {
                    throw new RuntimeException("FFM downcallExact vkGetDeviceQueue (ICD) 失败: " + t, t);
                }
                long queueHandle = pQueueMem.get(ValueLayout.JAVA_LONG, 0L);

                System.out.println("[CodeBlockMod] [Vulkan] 图形队列(ICD/FFM/invokeExact): familyIndex="
                        + queueFamilyIndex + " handle=0x" + Long.toHexString(queueHandle));

                if (queueHandle == 0L) {
                    // A/B 对照：同时用 LWJGL VK10 wrapper 试一次，排除"是不是 AMD ICD 本身不支持 queue 0"
                    System.out.println("[CodeBlockMod] [Vulkan] FFM 返回 0，A/B 对照 LWJGL VK10.vkGetDeviceQueue");
                    try (MemoryStack qstack = MemoryStack.stackPush()) {
                        PointerBuffer pQ = qstack.mallocPointer(1);
                        VK10.vkGetDeviceQueue(device, queueFamilyIndex, 0, pQ);
                        long lwjglHandle = pQ.get(0);
                        System.out.println("[CodeBlockMod] [Vulkan] LWJGL VK10 handle=0x"
                                + Long.toHexString(lwjglHandle));
                        if (lwjglHandle != 0L) {
                            // 居然 LWJGL 能拿到 → 用 LWJGL 的，继续走
                            queueHandle = lwjglHandle;
                            System.out.println("[CodeBlockMod] [Vulkan] 使用 LWJGL handle 继续");
                        }
                    }
                }

                if (queueHandle == 0L) {
                    System.err.println("[CodeBlockMod] [Vulkan] FFM+LWJGL 双路均返回 0，native 路径不可用");
                    throw new RuntimeException("获取图形队列失败: handle=0 (ICD/FFM+LWJGL)");
                }
                graphicsQueue = new VkQueue(queueHandle, device);
            } finally {
                arena.close();
            }

            initialized = true;
            System.out.println("[CodeBlockMod] [Vulkan] 初始化完成，窗口句柄=" + windowHandle);
        } catch (Exception e) {
            System.err.println("[CodeBlockMod] [Vulkan] 初始化异常: " + e);
            e.printStackTrace();
            initFailed = true;   // 永久停住，不再每帧重建 VkInstance
            cleanupVulkan();
        }
    }

    private void createInstance() throws Exception {
        if (!GLFWVulkan.glfwVulkanSupported()) {
            System.err.println("[CodeBlockMod] [Vulkan] 系统不支持Vulkan");
            return;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkApplicationInfo appInfo = VkApplicationInfo.calloc(stack);
            appInfo.sType(VK10.VK_STRUCTURE_TYPE_APPLICATION_INFO);
            appInfo.pApplicationName(stack.UTF8("CodeBlockMod"));
            appInfo.applicationVersion(1);
            appInfo.pEngineName(stack.UTF8("CodeBlockMod"));
            appInfo.engineVersion(1);
            appInfo.apiVersion(VK10.VK_API_VERSION_1_0);

            // 请求表面扩展
            PointerBuffer extensions = stack.mallocPointer(2);
            extensions.put(0, stack.UTF8("VK_KHR_surface"));
            extensions.put(1, stack.UTF8("VK_KHR_win32_surface"));
            extensions.flip();

            VkInstanceCreateInfo createInfo = VkInstanceCreateInfo.calloc(stack);
            createInfo.sType(VK10.VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO);
            createInfo.pApplicationInfo(appInfo);
            createInfo.ppEnabledExtensionNames(extensions);
            VkInstanceCreateInfo.nenabledExtensionCount(createInfo.address(), 2);

            PointerBuffer pInstance = MemoryUtil.memAllocPointer(1);
            int result = VK10.vkCreateInstance(createInfo, null, pInstance);
            if (result != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateInstance failed: " + result);
            }

            long instanceHandle = pInstance.get(0);
            instance = new VkInstance(instanceHandle, createInfo);
            MemoryUtil.memFree(pInstance);
            System.out.println("[CodeBlockMod] [Vulkan] 实例创建成功 handle=" + instanceHandle);
        }
    }

    private void selectPhysicalDevice() throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer pCount = stack.mallocInt(1);
            VK10.vkEnumeratePhysicalDevices(instance, pCount, null);
            int count = pCount.get(0);
            if (count == 0) {
                throw new RuntimeException("没有可用的Vulkan物理设备");
            }

            PointerBuffer pDevices = MemoryUtil.memAllocPointer(count);
            VK10.vkEnumeratePhysicalDevices(instance, pCount, pDevices);

            long pDeviceHandle = pDevices.get(0);
            physicalDevice = new VkPhysicalDevice(pDeviceHandle, instance);
            MemoryUtil.memFree(pDevices);

            // 打印设备名，确认不是 llvmpipe 软件渲染
            try (MemoryStack stack2 = MemoryStack.stackPush()) {
                VkPhysicalDeviceProperties props = VkPhysicalDeviceProperties.calloc(stack2);
                VK10.vkGetPhysicalDeviceProperties(physicalDevice, props);
                String deviceName = props.deviceNameString();
                System.out.println("[CodeBlockMod] [Vulkan] 物理设备: " + deviceName + " handle=" + pDeviceHandle);

                if (deviceName != null && deviceName.toLowerCase().contains("llvmpipe")) {
                    System.err.println("[CodeBlockMod] [Vulkan] ⚠️ 使用的是软件渲染 llvmpipe，性能会极低");
                }
            }
        }
    }

    private void createDevice() throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // 查询队列家族
            IntBuffer pQueueFamilyCount = stack.mallocInt(1);
            VK10.vkGetPhysicalDeviceQueueFamilyProperties(physicalDevice, pQueueFamilyCount, null);
            int queueFamilyCount = pQueueFamilyCount.get(0);

            VkQueueFamilyProperties.Buffer queueFamilyProperties =
                    VkQueueFamilyProperties.malloc(queueFamilyCount, stack);
            VK10.vkGetPhysicalDeviceQueueFamilyProperties(physicalDevice, pQueueFamilyCount, queueFamilyProperties);

            // 寻找支持图形+呈现的队列家族
            queueFamilyIndex = -1;
            long physAddr = physicalDevice.address();
            for (int i = 0; i < queueFamilyCount; i++) {
                int flags = queueFamilyProperties.get(i).queueFlags();
                boolean present = true;
                try {
                    // 直接走 native 调用，避免 KHRWin32Surface wrapper 内部
                    // getCapabilities()/Checks.check 在部分驱动（AMD 760M）上 NPE
                    present = KHRWin32Surface.vkGetPhysicalDeviceWin32PresentationSupportKHR(
                            physicalDevice, i);
                } catch (Throwable t) {
                    present = false;   // 拿不到 present 支持就退化，下面兜底走 graphics-only
                }
                if ((flags & VK10.VK_QUEUE_GRAPHICS_BIT) != 0 && present) {
                    queueFamilyIndex = i;
                    break;
                }
            }
            if (queueFamilyIndex == -1) {
                // 兜底：只要支持图形提交的队列家族（拿不到 present 支持时也能建 swapchain）
                for (int i = 0; i < queueFamilyCount; i++) {
                    if ((queueFamilyProperties.get(i).queueFlags() & VK10.VK_QUEUE_GRAPHICS_BIT) != 0) {
                        queueFamilyIndex = i;
                        break;
                    }
                }
            }

            if (queueFamilyIndex == -1) {
                throw new RuntimeException("找不到支持图形提交的队列家族");
            }

            // 使用 Buffer 类型设置 pQueueCreateInfos
            FloatBuffer prio = stack.mallocFloat(1);
            prio.put(0, 1.0f);
            prio.rewind();
            VkDeviceQueueCreateInfo.Buffer queueCreateInfos =
                    VkDeviceQueueCreateInfo.calloc(1, stack);
            VkDeviceQueueCreateInfo qci = queueCreateInfos.get(0);
            qci.set(VK10.VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO, 0L, queueFamilyIndex, 1, prio);

            VkDeviceCreateInfo createInfo = VkDeviceCreateInfo.calloc(stack);
            createInfo.sType(VK10.VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO);
            createInfo.pQueueCreateInfos(queueCreateInfos);
            VkDeviceCreateInfo.nqueueCreateInfoCount(createInfo.address(), 1);

            // 启用 swapchain 扩展
            PointerBuffer deviceExtensions = stack.mallocPointer(1);
            deviceExtensions.put(0, stack.UTF8(KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME));
            deviceExtensions.flip();
            createInfo.ppEnabledExtensionNames(deviceExtensions);
            VkDeviceCreateInfo.nenabledExtensionCount(createInfo.address(), 1);

            PointerBuffer pDevice = MemoryUtil.memAllocPointer(1);
            int result = VK10.vkCreateDevice(physicalDevice, createInfo, null, pDevice);
            if (result != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateDevice failed: " + result);
            }

            long deviceHandle = pDevice.get(0);
            device = new VkDevice(deviceHandle, physicalDevice, createInfo);
            MemoryUtil.memFree(pDevice);
            System.out.println("[CodeBlockMod] [Vulkan] 逻辑设备创建成功 handle=" + deviceHandle);
        }
    }

    private void createWindow() throws Exception {
        // 创建无OpenGL上下文的窗口（GLFW_NO_API）
        windowHandle = GLFW.glfwCreateWindow(WINDOW_WIDTH, WINDOW_HEIGHT,
                "CodeBlockMod [Vulkan]" + (BUG_MODE ? " [BUG]" : ""),
                MemoryUtil.NULL, MemoryUtil.NULL);

        if (windowHandle == 0L) {
            throw new RuntimeException("创建Vulkan窗口失败");
        }

        // 绑定Vulkan表面到窗口。
        // LWJGL 的 nhinstance(实例 setter) 内部走 Checks.check(默认开启)，
        // hinstance=0 必 NPE → 必须传非 0 值。hinstance 传 windowHandle
        // （GLFW 返回的真实 native HWND 句柄，非 0），让 Checks 通过；
        // AMD Win32 驱动收到非 0 的 hinstance 不会崩（最差 surface 创建
        // 失败返回 VK_ERROR_INITIALIZATION_FAILED，已有 throw→fallback 兜底）。
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkWin32SurfaceCreateInfoKHR createInfo = VkWin32SurfaceCreateInfoKHR.calloc(stack);
            createInfo.sType(KHRWin32Surface.VK_STRUCTURE_TYPE_WIN32_SURFACE_CREATE_INFO_KHR);
            createInfo.hinstance(windowHandle);
            createInfo.hwnd(windowHandle);

            LongBuffer pSurface = MemoryUtil.memAllocLong(1);
            int result = KHRWin32Surface.vkCreateWin32SurfaceKHR(instance, createInfo, null, pSurface);
            if (result != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateWin32SurfaceKHR failed: " + result);
            }

            surface = pSurface.get(0);
            MemoryUtil.memFree(pSurface);
            System.out.println("[CodeBlockMod] [Vulkan] 表面创建成功 handle=" + surface);
        }

        // 设置窗口位置
        GLFW.glfwSetWindowPos(windowHandle, 100, 100);
        GLFW.glfwShowWindow(windowHandle);

        System.out.println("[CodeBlockMod] [Vulkan] 窗口创建成功 handle=" + windowHandle);
    }

    // ===== Swapchain 创建（AMD 驱动要求 minImageCount+1，避免走退化路径）=====

    private void createSwapchain() throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkSurfaceCapabilitiesKHR caps = VkSurfaceCapabilitiesKHR.calloc(stack);
            KHRSurface.vkGetPhysicalDeviceSurfaceCapabilitiesKHR(physicalDevice, surface, caps);

            // 查询支持的格式
            IntBuffer pCount = stack.mallocInt(1);
            KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, pCount, null);
            int fmtCount = pCount.get(0);
            if (fmtCount == 0) {
                throw new RuntimeException("没有可用的表面格式");
            }
            VkSurfaceFormatKHR.Buffer formats = VkSurfaceFormatKHR.malloc(fmtCount, stack);
            KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, pCount, formats);

            // 选择 B8G8R8A8 或第一个可用格式
            swapchainFormat = formats.get(0).format();
            for (int i = 0; i < fmtCount; i++) {
                if (formats.get(i).format() == VK10.VK_FORMAT_B8G8R8A8_UNORM) {
                    swapchainFormat = VK10.VK_FORMAT_B8G8R8A8_UNORM;
                    break;
                }
            }

            // 查询 present modes
            KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, pCount, null);
            int modeCnt = pCount.get(0);
            IntBuffer modes = stack.mallocInt(Math.max(modeCnt, 1));
            KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, pCount, modes);

            int presentMode = KHRSurface.VK_PRESENT_MODE_FIFO_KHR;
            // 优先 Mailbox（低延迟），否则保持 FIFO
            for (int i = 0; i < modeCnt; i++) {
                if (modes.get(i) == KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR) {
                    presentMode = KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR;
                    break;
                }
            }

            // AMD 驱动要求 minImageCount + 1，避免退化路径
            int minImages = caps.minImageCount();
            int imageCount;
            if (caps.maxImageCount() > 0 && minImages + 1 > caps.maxImageCount()) {
                imageCount = caps.maxImageCount();
            } else {
                imageCount = minImages + 1;
            }
            System.out.println("[CodeBlockMod] [Vulkan] swapchain: minImages=" + minImages +
                    " maxImages=" + caps.maxImageCount() + " using=" + imageCount +
                    " presentMode=" + presentMode + " format=0x" + Integer.toHexString(swapchainFormat));

            // 计算 extent
            VkExtent2D extent = caps.currentExtent();
            int w = extent.width();
            int h = extent.height();
            if (w == 0) {
                w = WINDOW_WIDTH;
                h = WINDOW_HEIGHT;
            }
            swapchainExtentWidth = w;
            swapchainExtentHeight = h;

            // 创建 swapchain
            VkSwapchainCreateInfoKHR ci = VkSwapchainCreateInfoKHR.calloc(stack);
            ci.sType(KHRSwapchain.VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR);
            ci.surface(surface);
            ci.minImageCount(imageCount);
            ci.imageFormat(swapchainFormat);
            ci.imageColorSpace(KHRSurface.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR);
            ci.imageExtent().width(w).height(h);
            ci.imageArrayLayers(1);
            ci.imageUsage(VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT);
            ci.imageSharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
            ci.preTransform(caps.currentTransform());
            ci.compositeAlpha(KHRSurface.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR);
            ci.presentMode(presentMode);
            ci.clipped(true);
            ci.oldSwapchain(0L);

            LongBuffer pSwapchain = MemoryUtil.memAllocLong(1);
            int result = KHRSwapchain.vkCreateSwapchainKHR(device, ci, null, pSwapchain);
            if (result != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateSwapchainKHR failed: " + result);
            }
            swapchain = pSwapchain.get(0);
            MemoryUtil.memFree(pSwapchain);

            // 获取 swapchain images
            IntBuffer imgCount = MemoryUtil.memAllocInt(1);
            KHRSwapchain.vkGetSwapchainImagesKHR(device, swapchain, imgCount, null);
            swapchainImageCount = imgCount.get(0);
            MemoryUtil.memFree(imgCount);

            LongBuffer pImages = MemoryUtil.memAllocLong(swapchainImageCount);
            KHRSwapchain.vkGetSwapchainImagesKHR(device, swapchain, imgCount, pImages);
            swapchainImages = new long[swapchainImageCount];
            for (int i = 0; i < swapchainImageCount; i++) {
                swapchainImages[i] = pImages.get(i);
            }
            MemoryUtil.memFree(pImages);

            // 创建 image views
            imageViews = new long[swapchainImageCount];
            for (int i = 0; i < swapchainImageCount; i++) {
                VkImageViewCreateInfo vci = VkImageViewCreateInfo.calloc(stack);
                vci.sType(VK10.VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO);
                vci.image(swapchainImages[i]);
                vci.viewType(VK10.VK_IMAGE_VIEW_TYPE_2D);
                vci.format(swapchainFormat);
                VkComponentMapping comp = VkComponentMapping.calloc(stack);
                comp.r(0).g(0).b(0).a(0);
                vci.components(comp);
                vci.subresourceRange().aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT)
                        .baseMipLevel(0).levelCount(1)
                        .baseArrayLayer(0).layerCount(1);

                LongBuffer pView = MemoryUtil.memAllocLong(1);
                int vr = VK10.vkCreateImageView(device, vci, null, pView);
                if (vr != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkCreateImageView failed: " + vr);
                }
                imageViews[i] = pView.get(0);
                MemoryUtil.memFree(pView);
            }

            System.out.println("[CodeBlockMod] [Vulkan] swapchain 创建成功, images=" + swapchainImageCount);
        }
    }

    // ===== Render Pass =====

    private void createRenderPass() throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // 单个 color attachment，clear + store，finalLayout = PRESENT_SRC_KHR
            VkAttachmentDescription.Buffer attachments = VkAttachmentDescription.calloc(1, stack);
            attachments.get(0)
                    .format(swapchainFormat)
                    .samples(VK10.VK_SAMPLE_COUNT_1_BIT)
                    .loadOp(VK10.VK_ATTACHMENT_LOAD_OP_CLEAR)
                    .storeOp(VK10.VK_ATTACHMENT_STORE_OP_STORE)
                    .stencilLoadOp(VK10.VK_ATTACHMENT_LOAD_OP_DONT_CARE)
                    .stencilStoreOp(VK10.VK_ATTACHMENT_STORE_OP_DONT_CARE)
                    .initialLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED)
                    .finalLayout(KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);

            VkAttachmentReference.Buffer refs = VkAttachmentReference.calloc(1, stack);
            refs.get(0).attachment(0).layout(VK10.VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);

            VkSubpassDescription.Buffer subpasses = VkSubpassDescription.calloc(1, stack);
            subpasses.get(0)
                    .colorAttachmentCount(1)
                    .pColorAttachments(refs);

            VkRenderPassCreateInfo ci = VkRenderPassCreateInfo.calloc(stack);
            ci.set(VK10.VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO, 0L, 1, attachments, subpasses, null);

            LongBuffer pPass = MemoryUtil.memAllocLong(1);
            int result = VK10.vkCreateRenderPass(device, ci, null, pPass);
            if (result != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateRenderPass failed: " + result);
            }
            renderPass = pPass.get(0);
            MemoryUtil.memFree(pPass);
            System.out.println("[CodeBlockMod] [Vulkan] renderPass 创建成功 handle=" + renderPass);
        }
    }

    // ===== Pipeline =====

    private void createPipeline() throws Exception {
        // 1. 先创建日志纹理（image + view + sampler）
        createLogTexture();

        // 2. Descriptor set layout（1 个 combined image sampler binding）
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(1, stack);
            bindings.get(0).binding(0)
                    .descriptorType(VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(1)
                    .stageFlags(VK10.VK_SHADER_STAGE_FRAGMENT_BIT);

            VkDescriptorSetLayoutCreateInfo dslici = VkDescriptorSetLayoutCreateInfo.calloc(stack);
            dslici.set(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, 0, 1, bindings);

            LongBuffer pDsl = MemoryUtil.memAllocLong(1);
            int r = VK10.vkCreateDescriptorSetLayout(device, dslici, null, pDsl);
            if (r != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateDescriptorSetLayout failed: " + r);
            }
            logDescriptorSetLayout = pDsl.get(0);
            MemoryUtil.memFree(pDsl);
            System.out.println("[CodeBlockMod] [Vulkan] logDescriptorSetLayout 创建成功 handle=" + logDescriptorSetLayout);

            // 3. Pipeline layout 带 descriptor set layout
            LongBuffer pSetLayouts = MemoryUtil.memAllocLong(1);
            pSetLayouts.put(0, logDescriptorSetLayout);

            VkPipelineLayoutCreateInfo plci = VkPipelineLayoutCreateInfo.calloc(stack);
            plci.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO);
            plci.setLayoutCount(1);
            plci.pSetLayouts(pSetLayouts);

            LongBuffer pLayout = MemoryUtil.memAllocLong(1);
            r = VK10.vkCreatePipelineLayout(device, plci, null, pLayout);
            if (r != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreatePipelineLayout failed: " + r);
            }
            long pipelineLayout = pLayout.get(0);
            MemoryUtil.memFree(pLayout);
            System.out.println("[CodeBlockMod] [Vulkan] pipelineLayout(带descriptor) 创建成功 handle=" + pipelineLayout);

            // 4. 真实 SPIR-V 着色器管线（vertex + fragment 两个 stage）
            long vertModule = createShaderModule(VERTEX_SPIRV);
            long fragModule = createShaderModule(FRAGMENT_SPIRV);

            VkPipelineShaderStageCreateInfo.Buffer stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);

            stages.get(0).sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO)
                    .stage(VK10.VK_SHADER_STAGE_VERTEX_BIT)
                    .module(vertModule)
                    .pName(stack.UTF8("main"));

            stages.get(1).sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO)
                    .stage(VK10.VK_SHADER_STAGE_FRAGMENT_BIT)
                    .module(fragModule)
                    .pName(stack.UTF8("main"));

            VkGraphicsPipelineCreateInfo ci = VkGraphicsPipelineCreateInfo.calloc(stack);
            ci.sType(VK10.VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO);
            ci.layout(pipelineLayout);
            ci.renderPass(renderPass);
            ci.subpass(0);
            ci.pStages(stages).stageCount(2);

            // 填充管线状态
            VkPipelineInputAssemblyStateCreateInfo iasci = VkPipelineInputAssemblyStateCreateInfo.calloc(stack);
            iasci.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO);
            iasci.topology(VK10.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST);
            ci.pInputAssemblyState(iasci);

            VkPipelineVertexInputStateCreateInfo viaci = VkPipelineVertexInputStateCreateInfo.calloc(stack);
            viaci.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO);
            ci.pVertexInputState(viaci);

            // 视口 & 裁剪：在录制时通过 vkCmdSetViewport/vkCmdSetScissor 设置
            VkPipelineViewportStateCreateInfo vpai = VkPipelineViewportStateCreateInfo.calloc(stack);
            vpai.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO);
            ci.pViewportState(vpai);

            VkPipelineRasterizationStateCreateInfo rsci = VkPipelineRasterizationStateCreateInfo.calloc(stack);
            rsci.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO)
               .depthBiasEnable(false)
               .depthBiasConstantFactor(0f)
               .depthBiasClamp(0f)
               .depthBiasSlopeFactor(0f)
               .lineWidth(1f)
               .depthClampEnable(false)
               .polygonMode(VK10.VK_POLYGON_MODE_FILL)
               .cullMode(0)
               .frontFace(VK10.VK_FRONT_FACE_COUNTER_CLOCKWISE)
               .rasterizerDiscardEnable(false);
            ci.pRasterizationState(rsci);

            VkPipelineMultisampleStateCreateInfo msaci = VkPipelineMultisampleStateCreateInfo.calloc(stack);
            msaci.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO);
            msaci.rasterizationSamples(VK10.VK_SAMPLE_COUNT_1_BIT).sampleShadingEnable(false);
            ci.pMultisampleState(msaci);

            VkPipelineColorBlendAttachmentState.Buffer cbAtt = VkPipelineColorBlendAttachmentState.calloc(1, stack);
            cbAtt.get(0).blendEnable(false)
                 .srcColorBlendFactor(VK10.VK_BLEND_FACTOR_ONE)
                 .dstColorBlendFactor(VK10.VK_BLEND_FACTOR_ZERO)
                 .colorBlendOp(VK10.VK_BLEND_OP_ADD)
                 .srcAlphaBlendFactor(VK10.VK_BLEND_FACTOR_ONE)
                 .dstAlphaBlendFactor(VK10.VK_BLEND_FACTOR_ZERO)
                 .alphaBlendOp(VK10.VK_BLEND_OP_ADD)
                 .colorWriteMask(0xF);
            VkPipelineColorBlendStateCreateInfo cbci = VkPipelineColorBlendStateCreateInfo.calloc(stack);
            cbci.sType(VK10.VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO);
            cbci.pAttachments(cbAtt).attachmentCount(1).logicOpEnable(false).logicOp(VK10.VK_LOGIC_OP_NO_OP);
            ci.pColorBlendState(cbci);

            // 创建管线
            LongBuffer pPipe = MemoryUtil.memAllocLong(1);
            VkGraphicsPipelineCreateInfo.Buffer ciBuf = VkGraphicsPipelineCreateInfo.calloc(1, stack);
            ciBuf.put(0, ci);
            int pr = VK10.vkCreateGraphicsPipelines(device, 0L, ciBuf, null, pPipe);
            if (pr != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkCreateGraphicsPipelines failed: " + pr);
            }
            pipeline = pPipe.get(0);
            MemoryUtil.memFree(pPipe);
            System.out.println("[CodeBlockMod] [Vulkan] pipeline 创建成功 handle=" + pipeline);

            VK10.vkDestroyPipelineLayout(device, pipelineLayout, null);
            VK10.vkDestroyShaderModule(device, vertModule, null);
            VK10.vkDestroyShaderModule(device, fragModule, null);
        }

        // 5. Descriptor pool + set
        createLogDescriptorSet();
    }

    // ===== 日志纹理 / 描述符 / 上传 =====

    /** 创建 400x300 RGBA8 UNORM 日志纹理（image + view + sampler + staging buffer） */
    private void createLogTexture() throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageCreateInfo ici = VkImageCreateInfo.calloc(stack);
            ici.sType(VK10.VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO);
            ici.imageType(VK10.VK_IMAGE_TYPE_2D);
            ici.format(VK10.VK_FORMAT_R8G8B8A8_UNORM);
            ici.extent().width(TEX_W).height(TEX_H).depth(1);
            ici.mipLevels(1);
            ici.arrayLayers(1);
            ici.samples(VK10.VK_SAMPLE_COUNT_1_BIT);
            ici.tiling(VK10.VK_IMAGE_TILING_OPTIMAL);
            ici.usage(VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT);
            ici.initialLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED);
            LongBuffer pImg = MemoryUtil.memAllocLong(1);
            int r = VK10.vkCreateImage(device, ici, null, pImg);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkCreateImage(log) failed: " + r);
            logImage = pImg.get(0);
            MemoryUtil.memFree(pImg);
            VkMemoryRequirements memReq = VkMemoryRequirements.malloc(stack);
            VK10.vkGetImageMemoryRequirements(device, logImage, memReq);
            VkMemoryAllocateInfo mai = VkMemoryAllocateInfo.calloc(stack);
            mai.sType(VK10.VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO);
            mai.allocationSize(memReq.size());
            mai.memoryTypeIndex(findMemoryType(memReq.memoryTypeBits()));
            LongBuffer pMem = MemoryUtil.memAllocLong(1);
            r = VK10.vkAllocateMemory(device, mai, null, pMem);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkAllocateMemory(logImage) failed: " + r);
            VK10.vkBindImageMemory(device, logImage, pMem.get(0), 0L);
            MemoryUtil.memFree(pMem);
            // ImageView
            VkImageViewCreateInfo vici = VkImageViewCreateInfo.calloc(stack);
            vici.sType(VK10.VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO);
            vici.image(logImage);
            vici.viewType(VK10.VK_IMAGE_VIEW_TYPE_2D);
            vici.format(VK10.VK_FORMAT_R8G8B8A8_UNORM);
            VkComponentMapping comp = VkComponentMapping.calloc(stack);
            comp.r(0).g(0).b(0).a(0);
            vici.components(comp);
            vici.subresourceRange().aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT)
                    .baseMipLevel(0).levelCount(1).baseArrayLayer(0).layerCount(1);
            LongBuffer pView = MemoryUtil.memAllocLong(1);
            r = VK10.vkCreateImageView(device, vici, null, pView);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkCreateImageView(log) failed: " + r);
            logImageView = pView.get(0);
            MemoryUtil.memFree(pView);
            // Sampler（最近邻，文本清晰）
            VkSamplerCreateInfo sci = VkSamplerCreateInfo.calloc(stack);
            sci.sType(VK10.VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO);
            sci.magFilter(VK10.VK_FILTER_NEAREST);
            sci.minFilter(VK10.VK_FILTER_NEAREST);
            sci.addressModeU(VK10.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE);
            sci.addressModeV(VK10.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE);
            sci.addressModeW(VK10.VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE);
            sci.mipmapMode(VK10.VK_SAMPLER_MIPMAP_MODE_NEAREST);
            sci.anisotropyEnable(false);
            sci.maxAnisotropy(1.0f);
            sci.compareEnable(false);
            sci.compareOp(VK10.VK_COMPARE_OP_NEVER);
            sci.minLod(0f).maxLod(0f).unnormalizedCoordinates(false);
            LongBuffer pSampler = MemoryUtil.memAllocLong(1);
            r = VK10.vkCreateSampler(device, sci, null, pSampler);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkCreateSampler(log) failed: " + r);
            logSampler = pSampler.get(0);
            MemoryUtil.memFree(pSampler);
            // Staging buffer
            long bufferSize = (long) TEX_W * TEX_H * 4;
            VkBufferCreateInfo bci = VkBufferCreateInfo.calloc(stack);
            bci.sType(VK10.VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO);
            bci.size(bufferSize);
            bci.usage(VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT);
            bci.sharingMode(VK10.VK_SHARING_MODE_EXCLUSIVE);
            LongBuffer pBuf = MemoryUtil.memAllocLong(1);
            r = VK10.vkCreateBuffer(device, bci, null, pBuf);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkCreateBuffer(staging) failed: " + r);
            logStagingBuffer = pBuf.get(0);
            MemoryUtil.memFree(pBuf);
            VkMemoryRequirements bufMemReq = VkMemoryRequirements.malloc(stack);
            VK10.vkGetBufferMemoryRequirements(device, logStagingBuffer, bufMemReq);
            mai.set(VK10.VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, 0,
                    bufMemReq.size(), findMemoryType(bufMemReq.memoryTypeBits()));
            LongBuffer pBufMem = MemoryUtil.memAllocLong(1);
            r = VK10.vkAllocateMemory(device, mai, null, pBufMem);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkAllocateMemory(staging) failed: " + r);
            logStagingMemory = pBufMem.get(0);
            MemoryUtil.memFree(pBufMem);
            VK10.vkBindBufferMemory(device, logStagingBuffer, logStagingMemory, 0L);
            System.out.println("[CodeBlockMod] [Vulkan] logTexture 创建成功 (image=" + logImage + " view=" + logImageView + ")");
        }
    }

    /** 查找支持指定 memoryTypeBits 的设备内存类型索引 */
    private int findMemoryType(int memoryTypeBits) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceMemoryProperties memProps = VkPhysicalDeviceMemoryProperties.calloc(stack);
            VK10.vkGetPhysicalDeviceMemoryProperties(physicalDevice, memProps);
            for (int i = 0; i < memProps.memoryTypeCount(); i++) {
                int flags = memProps.memoryTypes().get(i).propertyFlags();
                if ((memoryTypeBits & (1 << i)) != 0
                        && (flags & VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) != 0
                        && (flags & VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT) != 0) {
                    return i;
                }
            }
            for (int i = 0; i < memProps.memoryTypeCount(); i++) {
                if ((memoryTypeBits & (1 << i)) != 0
                        && (memProps.memoryTypes().get(i).propertyFlags() & VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) != 0) {
                    return i;
                }
            }
        }
        throw new RuntimeException("找不到支持 memoryTypeBits=0x" + Integer.toHexString(memoryTypeBits) + " 的内存类型");
    }

    /** 创建 descriptor pool + set，并把日志纹理写进 set */
    private void createLogDescriptorSet() throws Exception {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkDescriptorPoolSize.Buffer poolSizes = VkDescriptorPoolSize.calloc(1, stack);
            poolSizes.get(0).type(VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(1);
            VkDescriptorPoolCreateInfo dpci = VkDescriptorPoolCreateInfo.calloc(stack);
            dpci.set(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO, 0, 1, 1, poolSizes);
            LongBuffer pPool = MemoryUtil.memAllocLong(1);
            int r = VK10.vkCreateDescriptorPool(device, dpci, null, pPool);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkCreateDescriptorPool failed: " + r);
            logDescriptorPool = pPool.get(0);
            MemoryUtil.memFree(pPool);

            LongBuffer pSetLayouts = MemoryUtil.memAllocLong(1);
            pSetLayouts.put(0, logDescriptorSetLayout);
            pSetLayouts.rewind();
            VkDescriptorSetAllocateInfo asai = VkDescriptorSetAllocateInfo.calloc(stack);
            asai.set(VK10.VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO, 0, logDescriptorPool, pSetLayouts);
            asai = asai; // setCount 无 public setter，set() 已设 4 字段；descriptorSetCount 默认 0
            // 用 native 方法显式写 descriptorSetCount
            VkDescriptorSetAllocateInfo.ndescriptorSetCount(asai.address(), 1);
            LongBuffer pSet = MemoryUtil.memAllocLong(1);
            r = VK10.vkAllocateDescriptorSets(device, asai, pSet);
            if (r != VK10.VK_SUCCESS) throw new RuntimeException("vkAllocateDescriptorSets failed: " + r);
            logDescriptorSet = pSet.get(0);
            MemoryUtil.memFree(pSet);

            // descriptor image info 用 Buffer 形式传给 pImageInfo
            VkDescriptorImageInfo.Buffer imageInfos = VkDescriptorImageInfo.calloc(1, stack);
            imageInfos.get(0).set(logSampler, logImageView, VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(1, stack);
            writes.get(0).dstSet(logDescriptorSet)
                    .dstBinding(0).dstArrayElement(0)
                    .descriptorCount(1)
                    .descriptorType(VK10.VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .pImageInfo(imageInfos);
            VK10.vkUpdateDescriptorSets(device, writes, null);
            System.out.println("[CodeBlockMod] [Vulkan] logDescriptorSet 创建成功 handle=" + logDescriptorSet);
        }
    }

    /**
     * 对外接口：把最新日志文本渲染到日志纹理。
     * Java2D 绘制（深蓝黑底白字等宽字体）→ 写 staging buffer → vkCmdCopyBufferToImage。
     * 文本没变时直接返回（每 tick 调用零成本）。
     */
    public void setLogText(String text) {
        if (device == null || !initialized || logStagingBuffer == 0L) return;
        if (text == null) text = "";
        if (text.equals(lastLogText)) return;
        lastLogText = text;

        // 1. Java2D 渲染文本
        if (logBitmap == null) logBitmap = new BufferedImage(TEX_W, TEX_H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = logBitmap.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(8, 8, 16));
        g.fillRect(0, 0, TEX_W, TEX_H);
        g.setColor(new Color(230, 230, 240));
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        String[] lines = text.split("\n", -1);
        int y = 14;
        int maxLines = TEX_H / 14 - 1;
        int start = Math.max(0, lines.length - maxLines);
        for (int i = start; i < lines.length; i++) {
            String line = lines[i];
            if (line.length() > 55) line = line.substring(0, 55);
            g.drawString(line, 4, y);
            y += 14;
        }
        g.dispose();

        // 2. 读取像素并转成 RGBA 字节（little-endian，匹配 VK_FORMAT_R8G8B8A8_UNORM）
        int[] pixels = new int[TEX_W * TEX_H];
        logBitmap.getRGB(0, 0, TEX_W, TEX_H, pixels, 0, TEX_W);
        ByteBuffer out = ByteBuffer.allocate(TEX_W * TEX_H * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int px : pixels) {
            int r8 = (px >> 16) & 0xFF;
            int g8 = (px >> 8) & 0xFF;
            int b8 = px & 0xFF;
            int a8 = (px >>> 24) & 0xFF;
            out.put((byte) r8).put((byte) g8).put((byte) b8).put((byte) a8);
        }

        // 3. 写 staging buffer（host-visible coherent）
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer mapped = stack.mallocPointer(1);
            VK10.vkMapMemory(device, logStagingMemory, 0, TEX_W * TEX_H * 4, 0, mapped);
            long dstAddr = mapped.get(0);
            int[] outInts = new int[TEX_W * TEX_H];
            out.position(0);
            for (int i = 0; i < outInts.length; i++) outInts[i] = out.getInt();
            for (int i = 0; i < outInts.length; i++) {
                MemoryUtil.memPutInt(dstAddr + (long) i * 4, outInts[i]);
            }
            VK10.vkUnmapMemory(device, logStagingMemory);

            // 4. 录一次性命令 buffer 做 layout transition + copy buffer→image
            LongBuffer pFence = MemoryUtil.memAllocLong(1);
            VkFenceCreateInfo fci = VkFenceCreateInfo.calloc(stack);
            fci.sType(VK10.VK_STRUCTURE_TYPE_FENCE_CREATE_INFO);
            int fr = VK10.vkCreateFence(device, fci, null, pFence);
            if (fr != VK10.VK_SUCCESS) return;
            long uploadFence = pFence.get(0);
            MemoryUtil.memFree(pFence);

            VkCommandPoolCreateInfo pinfo = VkCommandPoolCreateInfo.calloc(stack);
            pinfo.sType(VK10.VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO);
            pinfo.flags(VK10.VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT);
            pinfo.queueFamilyIndex(queueFamilyIndex);
            LongBuffer pPool = MemoryUtil.memAllocLong(1);
            VK10.vkCreateCommandPool(device, pinfo, null, pPool);
            long cp = pPool.get(0);

            VkCommandBufferAllocateInfo ainfo = VkCommandBufferAllocateInfo.calloc(stack);
            ainfo.sType(VK10.VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO);
            ainfo.commandPool(cp);
            ainfo.level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY);
            ainfo.commandBufferCount(1);
            PointerBuffer pCb = MemoryUtil.memAllocPointer(1);
            VK10.vkAllocateCommandBuffers(device, ainfo, pCb);
            long cmdAddr = pCb.get(0);
            VkCommandBuffer cmd = new VkCommandBuffer(cmdAddr, device);

            VkCommandBufferBeginInfo binfo = VkCommandBufferBeginInfo.calloc(stack);
            binfo.sType(VK10.VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO);
            VK10.vkBeginCommandBuffer(cmd, binfo);

            // layout: UNDEFINED → SHADER_READ_ONLY
            VkImageMemoryBarrier.Buffer barriers = VkImageMemoryBarrier.calloc(1, stack);
            barriers.get(0)
                    .sType(VK10.VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER)
                    .srcAccessMask(0)
                    .dstAccessMask(VK10.VK_ACCESS_TRANSFER_READ_BIT)
                    .srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED)
                    .dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED)
                    .oldLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED)
                    .newLayout(VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
                    .image(logImage)
                    .subresourceRange().aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT)
                            .baseMipLevel(0).levelCount(1)
                            .baseArrayLayer(0).layerCount(1);
            VK10.vkCmdPipelineBarrier(cmd,
                    VK10.VK_PIPELINE_STAGE_TRANSFER_BIT,
                    VK10.VK_PIPELINE_STAGE_TRANSFER_BIT,
                    0,
                    null, null, barriers);

            // copy buffer → image
            VkBufferImageCopy.Buffer copies = VkBufferImageCopy.calloc(1, stack);
            // 嵌套子 struct（分配在 stack 上）
            VkImageSubresourceLayers isr = VkImageSubresourceLayers.malloc(stack);
            isr.aspectMask(VK10.VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1);
            VkOffset3D off = VkOffset3D.malloc(stack);
            off.x(0).y(0).z(0);
            VkExtent3D ext = VkExtent3D.malloc(stack);
            ext.width(TEX_W).height(TEX_H).depth(1);
            copies.get(0).set(0L, 0, 0, isr, off, ext);

            VK10.vkCmdCopyBufferToImage(cmd, logStagingBuffer, logImage,
                    VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, copies);

            VK10.vkEndCommandBuffer(cmd);

            // 提交并等待
            VkSubmitInfo.Buffer submits = VkSubmitInfo.calloc(1, stack);
            LongBuffer pCmds = stack.mallocLong(1);
            pCmds.put(0, cmdAddr);
            submits.get(0).set(VK10.VK_STRUCTURE_TYPE_SUBMIT_INFO, 0, 0, null, null,
                    stack.mallocPointer(1).put(0, cmdAddr).rewind(), null);
            VK10.vkQueueSubmit(graphicsQueue, submits, uploadFence);
            LongBuffer pWait = stack.mallocLong(1);
            pWait.put(0, uploadFence);
            VK10.vkWaitForFences(device, pWait, true, 100_000_000L);

            VK10.vkDestroyFence(device, uploadFence, null);
            VK10.vkDestroyCommandPool(device, cp, null);
            logImageLayout = VK10.VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
            System.out.println("[CodeBlockMod] [Vulkan] 日志纹理已上传 " + text.length() + " 字符");
        }
    }

    // ===== Framebuffers =====

    private void createFramebuffers() throws Exception {
        framebuffers = new long[swapchainImageCount];
        for (int i = 0; i < swapchainImageCount; i++) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                LongBuffer pAtt = MemoryUtil.memAllocLong(1);
                pAtt.put(0, imageViews[i]);
                pAtt.rewind();

                VkFramebufferCreateInfo ci = VkFramebufferCreateInfo.calloc(stack);
                ci.sType(VK10.VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO);
                ci.renderPass(renderPass);
                ci.attachmentCount(1);
                ci.pAttachments(pAtt);
                ci.width(swapchainExtentWidth);
                ci.height(swapchainExtentHeight);
                ci.layers(1);

                LongBuffer pFb = MemoryUtil.memAllocLong(1);
                int r = VK10.vkCreateFramebuffer(device, ci, null, pFb);
                if (r != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkCreateFramebuffer[" + i + "] failed: " + r);
                }
                framebuffers[i] = pFb.get(0);
                MemoryUtil.memFree(pFb);
            }
        }
        System.out.println("[CodeBlockMod] [Vulkan] framebuffers 创建成功 count=" + framebuffers.length);
    }

    // ===== Command Pools & Buffers =====

    private void createCommandPools() throws Exception {
        commandPools = new long[MAX_FRAMES_IN_FLIGHT];
        commandBuffers = new long[MAX_FRAMES_IN_FLIGHT];

        for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VkCommandPoolCreateInfo ci = VkCommandPoolCreateInfo.calloc(stack);
                ci.sType(VK10.VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO);
                ci.flags(0);
                ci.queueFamilyIndex(queueFamilyIndex);

                LongBuffer pPool = MemoryUtil.memAllocLong(1);
                int r = VK10.vkCreateCommandPool(device, ci, null, pPool);
                if (r != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkCreateCommandPool[" + i + "] failed: " + r);
                }
                commandPools[i] = pPool.get(0);
                MemoryUtil.memFree(pPool);

                // 分配 command buffer
                VkCommandBufferAllocateInfo ainfo = VkCommandBufferAllocateInfo.calloc(stack);
                ainfo.sType(VK10.VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO);
                ainfo.commandPool(commandPools[i]);
                ainfo.level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY);
                ainfo.commandBufferCount(1);

                PointerBuffer pCmdbuf = MemoryUtil.memAllocPointer(1);
                int ar = VK10.vkAllocateCommandBuffers(device, ainfo, pCmdbuf);
                if (ar != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkAllocateCommandBuffers[" + i + "] failed: " + ar);
                }
                commandBuffers[i] = pCmdbuf.get(0);
                MemoryUtil.memFree(pCmdbuf);
            }
        }
        System.out.println("[CodeBlockMod] [Vulkan] commandPools + commandBuffers 创建成功");
    }

    // ===== Sync Objects =====

    private void createSyncObjects() throws Exception {
        imageAvailableSemaphores = new long[MAX_FRAMES_IN_FLIGHT];
        renderFinishedSemaphores = new long[MAX_FRAMES_IN_FLIGHT];
        inFlightFences = new long[MAX_FRAMES_IN_FLIGHT];

        for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VkSemaphoreCreateInfo sci = VkSemaphoreCreateInfo.calloc(stack);
                sci.sType(VK10.VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO);
                LongBuffer pSem = MemoryUtil.memAllocLong(2);

                int r = VK10.vkCreateSemaphore(device, sci, null, pSem);
                if (r != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkCreateSemaphore[imageAvail][" + i + "] failed: " + r);
                }
                imageAvailableSemaphores[i] = pSem.get(0);

                r = VK10.vkCreateSemaphore(device, sci, null, pSem);
                if (r != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkCreateSemaphore[renderDone][" + i + "] failed: " + r);
                }
                renderFinishedSemaphores[i] = pSem.get(1);
                MemoryUtil.memFree(pSem);

                VkFenceCreateInfo fci = VkFenceCreateInfo.calloc(stack);
                fci.sType(VK10.VK_STRUCTURE_TYPE_FENCE_CREATE_INFO);
                fci.flags(VK10.VK_FENCE_CREATE_SIGNALED_BIT);
                LongBuffer pFence = MemoryUtil.memAllocLong(1);
                r = VK10.vkCreateFence(device, fci, null, pFence);
                if (r != VK10.VK_SUCCESS) {
                    throw new RuntimeException("vkCreateFence[" + i + "] failed: " + r);
                }
                inFlightFences[i] = pFence.get(0);
                MemoryUtil.memFree(pFence);
            }
        }
        System.out.println("[CodeBlockMod] [Vulkan] sync objects 创建成功");
    }

    // ===== 渲染 =====

    private void renderFrameVulkan() throws Exception {
        int frame = currentFrame % MAX_FRAMES_IN_FLIGHT;

        // 1. 等待上一帧的 fence
        VK10.vkWaitForFences(device, inFlightFences[frame], true, 1000000000L);
        VK10.vkResetFences(device, inFlightFences[frame]);

        // 2. 获取 swapchain image
        IntBuffer pImageIndex = MemoryUtil.memAllocInt(1);
        int result = KHRSwapchain.vkAcquireNextImageKHR(
                device, swapchain, ~0L, imageAvailableSemaphores[frame], 0L, pImageIndex);
        int imageIndex = pImageIndex.get(0);
        MemoryUtil.memFree(pImageIndex);

        if (result == KHRSwapchain.VK_ERROR_OUT_OF_DATE_KHR || result == KHRSwapchain.VK_SUBOPTIMAL_KHR) {
            VK10.vkResetFences(device, inFlightFences[frame]);
            currentFrame++;
            renderFrameVulkan();
            return;
        } else if (result != VK10.VK_SUCCESS && result != VK10.VK_NOT_READY) {
            throw new RuntimeException("vkAcquireNextImageKHR failed: " + result);
        }

        // 3. 录制 command buffer
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // 重置 command pool 和 buffer
            VK10.vkResetCommandPool(device, commandPools[frame], 0);

            VkCommandBufferBeginInfo cbInfo = VkCommandBufferBeginInfo.calloc(stack);
            cbInfo.sType(VK10.VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO);
            VK10.vkBeginCommandBuffer(new VkCommandBuffer(commandBuffers[frame], device), cbInfo);

            // 开始渲染通道
            VkClearValue.Buffer clearValues = VkClearValue.calloc(1, stack);
            VkClearColorValue clearColor = VkClearColorValue.calloc(stack);
            clearColor.float32(stack.mallocFloat(4).put(0, 0.1f).put(1, 0.1f).put(2, 0.3f).put(3, 1.0f));
            clearValues.get(0).color(clearColor);

            VkRenderPassBeginInfo rpbi = VkRenderPassBeginInfo.calloc(stack);
            rpbi.sType(VK10.VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO);
            rpbi.renderPass(renderPass);
            rpbi.framebuffer(framebuffers[imageIndex]);
            rpbi.renderArea().offset().set(0, 0);
            rpbi.renderArea().extent().width(swapchainExtentWidth).height(swapchainExtentHeight);
            rpbi.clearValueCount(1);
            rpbi.pClearValues(clearValues);

            VK10.vkCmdBeginRenderPass(new VkCommandBuffer(commandBuffers[frame], device), rpbi, 1);

            // 设置视口和裁剪
            VkViewport.Buffer viewports = VkViewport.malloc(1, stack);
            viewports.get(0).x(0f).y(0f)
                .width((float) swapchainExtentWidth).height((float) swapchainExtentHeight)
                .minDepth(0f).maxDepth(1f);
            VK10.vkCmdSetViewport(new VkCommandBuffer(commandBuffers[frame], device), 0, viewports);

            VkRect2D.Buffer scissor = VkRect2D.malloc(1, stack);
            scissor.get(0).offset().set(0, 0);
            scissor.get(0).extent().width(swapchainExtentWidth).height(swapchainExtentHeight);
            VK10.vkCmdSetScissor(new VkCommandBuffer(commandBuffers[frame], device), 0, scissor);

            // 绑定管线并绘制
            VK10.vkCmdBindPipeline(new VkCommandBuffer(commandBuffers[frame], device),
                    VK10.VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);

            // 绑定日志纹理 descriptor set
            if (logDescriptorSet != 0L) {
                LongBuffer pSet = MemoryUtil.memAllocLong(1);
                pSet.put(0, logDescriptorSet);
                VK10.vkCmdBindDescriptorSets(new VkCommandBuffer(commandBuffers[frame], device),
                        VK10.VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline, 0, pSet, null);
                MemoryUtil.memFree(pSet);
            }
            VK10.vkCmdDraw(new VkCommandBuffer(commandBuffers[frame], device), 3, 1, 0, 0);

            VK10.vkCmdEndRenderPass(new VkCommandBuffer(commandBuffers[frame], device));

            VK10.vkEndCommandBuffer(new VkCommandBuffer(commandBuffers[frame], device));
        }

        // 4. 提交到队列
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer waitSem = MemoryUtil.memAllocLong(1);
            waitSem.put(0, imageAvailableSemaphores[frame]);
            IntBuffer waitStages = MemoryUtil.memAllocInt(1);
            waitStages.put(0, VK10.VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT);

            LongBuffer signalSem = MemoryUtil.memAllocLong(1);
            signalSem.put(0, renderFinishedSemaphores[frame]);

            PointerBuffer pCmdbuf = MemoryUtil.memAllocPointer(1);
            pCmdbuf.put(0, commandBuffers[frame]);

            VkSubmitInfo si = VkSubmitInfo.calloc(stack);
            si.set(VK10.VK_STRUCTURE_TYPE_SUBMIT_INFO, 0, 1, waitSem, waitStages, pCmdbuf, signalSem);

            int submitResult = VK10.vkQueueSubmit(graphicsQueue, si, inFlightFences[frame]);
            if (submitResult != VK10.VK_SUCCESS) {
                throw new RuntimeException("vkQueueSubmit failed: " + submitResult);
            }

            // 5. 呈现
            VkPresentInfoKHR pi = VkPresentInfoKHR.calloc(stack);
            LongBuffer pSem = MemoryUtil.memAllocLong(1);
            pSem.put(0, renderFinishedSemaphores[frame]);
            LongBuffer pSwap = MemoryUtil.memAllocLong(1);
            pSwap.put(0, swapchain);
            IntBuffer pIdx = MemoryUtil.memAllocInt(1);
            pIdx.put(0, imageIndex);
            pi.set(KHRSwapchain.VK_STRUCTURE_TYPE_PRESENT_INFO_KHR, 0, pSem, 1, pSwap, pIdx, null);

            int presentResult = KHRSwapchain.vkQueuePresentKHR(graphicsQueue, pi);
            if (presentResult == KHRSwapchain.VK_ERROR_OUT_OF_DATE_KHR || presentResult == KHRSwapchain.VK_SUBOPTIMAL_KHR) {
                swapchainNeedsRebuild = true;
            }
        }

        currentFrame++;

        // 重建 swapchain
        if (swapchainNeedsRebuild) {
            swapchainNeedsRebuild = false;
            rebuildSwapchain();
        }
    }

    private void rebuildSwapchain() {
        try {
            // 销毁旧资源
            for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
                VK10.vkDestroyFramebuffer(device, framebuffers[i], null);
                VK10.vkDestroyCommandPool(device, commandPools[i], null);
            }
            for (int i = 0; i < swapchainImageCount; i++) {
                VK10.vkDestroyImageView(device, imageViews[i], null);
            }
            KHRSwapchain.vkDestroySwapchainKHR(device, swapchain, null);

            // 等待设备空闲
            VK10.vkDeviceWaitIdle(device);

            // 重新创建
            createSwapchain();
            createFramebuffers();
            createCommandPools();

            // 重置 semaphores/fences
            for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; i++) {
                VK10.vkResetFences(device, inFlightFences[i]);
            }
            currentFrame = 0;
        } catch (Exception e) {
            System.err.println("[CodeBlockMod] [Vulkan] swapchain 重建失败: " + e.getMessage());
        }
    }

    private void renderFrame() {
        try {
            GLFW.glfwPollEvents();
            if (initialized) renderFrameVulkan();

            if (GLFW.glfwWindowShouldClose(windowHandle)) {
                cleanupVulkan();
                return;
            }
        } catch (Exception e) {
            System.err.println("[CodeBlockMod] [Vulkan] 渲染异常: " + e.getMessage());
            cleanupVulkan();
        }
    }

    // ===== 清理 =====

    private void cleanupVulkan() {
        if (device == null) {
            if (windowHandle != 0L) {
                GLFW.glfwDestroyWindow(windowHandle);
                windowHandle = 0L;
            }
            initialized = false;
            return;
        }

        // 等待设备空闲
        try { VK10.vkDeviceWaitIdle(device); } catch (Exception ignored) {}

        // 销毁日志纹理相关资源
        if (logDescriptorPool != 0L) {
            VK10.vkDestroyDescriptorPool(device, logDescriptorPool, null);
            logDescriptorPool = 0L;
        }
        if (logDescriptorSetLayout != 0L) {
            VK10.vkDestroyDescriptorSetLayout(device, logDescriptorSetLayout, null);
            logDescriptorSetLayout = 0L;
            logDescriptorSet = 0L;
        }
        if (logSampler != 0L) {
            VK10.vkDestroySampler(device, logSampler, null);
            logSampler = 0L;
        }
        if (logImageView != 0L) {
            VK10.vkDestroyImageView(device, logImageView, null);
            logImageView = 0L;
        }
        if (logImage != 0L) {
            VK10.vkDestroyImage(device, logImage, null);
            logImage = 0L;
        }
        if (logStagingBuffer != 0L) {
            VK10.vkDestroyBuffer(device, logStagingBuffer, null);
            logStagingBuffer = 0L;
        }
        if (logStagingMemory != 0L) {
            VK10.vkFreeMemory(device, logStagingMemory, null);
            logStagingMemory = 0L;
        }
        if (logFence != 0L) {
            VK10.vkDestroyFence(device, logFence, null);
            logFence = 0L;
        }

        // 销毁 command pools
        if (commandPools != null) {
            for (long pool : commandPools) {
                if (pool != 0L) VK10.vkDestroyCommandPool(device, pool, null);
            }
            commandPools = null;
            commandBuffers = null;
        }

        // 销毁 framebuffers
        if (framebuffers != null) {
            for (long fb : framebuffers) {
                if (fb != 0L) VK10.vkDestroyFramebuffer(device, fb, null);
            }
            framebuffers = null;
        }

        // 销毁 image views
        if (imageViews != null) {
            for (long iv : imageViews) {
                if (iv != 0L) VK10.vkDestroyImageView(device, iv, null);
            }
            imageViews = null;
        }

        // 销毁 swapchain
        if (swapchain != 0L) {
            KHRSwapchain.vkDestroySwapchainKHR(device, swapchain, null);
            swapchain = 0L;
        }

        // 销毁 sync objects
        if (imageAvailableSemaphores != null) {
            for (long s : imageAvailableSemaphores) if (s != 0L) VK10.vkDestroySemaphore(device, s, null);
            imageAvailableSemaphores = null;
        }
        if (renderFinishedSemaphores != null) {
            for (long s : renderFinishedSemaphores) if (s != 0L) VK10.vkDestroySemaphore(device, s, null);
            renderFinishedSemaphores = null;
        }
        if (inFlightFences != null) {
            for (long f : inFlightFences) if (f != 0L) VK10.vkDestroyFence(device, f, null);
            inFlightFences = null;
        }

        // 销毁 pipeline
        if (pipeline != 0L) {
            VK10.vkDestroyPipeline(device, pipeline, null);
            pipeline = 0L;
        }

        // 销毁 render pass
        if (renderPass != 0L) {
            VK10.vkDestroyRenderPass(device, renderPass, null);
            renderPass = 0L;
        }

        // 销毁 surface
        if (device != null && surface != 0L) {
            KHRSurface.vkDestroySurfaceKHR(instance, surface, null);
            surface = 0L;
        }

        // 销毁 device
        if (device != null) {
            VK10.vkDestroyDevice(device, null);
            device = null;
        }

        // 销毁 physical device ref
        physicalDevice = null;

        // 销毁 instance
        if (instance != null) {
            VK10.vkDestroyInstance(instance, null);
            instance = null;
        }

        // 清理窗口
        if (windowHandle != 0L) {
            GLFW.glfwDestroyWindow(windowHandle);
            windowHandle = 0L;
        }

        initialized = false;
        System.out.println("[CodeBlockMod] [Vulkan] 已清理");
    }

    public boolean isBackendSelected() {
        return backendSelected;
    }

    public boolean isReady() {
        return initialized && windowHandle != 0L;
    }

    /** Vulkan 后端是否真正可用（非 initFailed）。initFailed 时返回 false，上层可 fallback。 */
    public boolean isBackendReady() {
        return !initFailed;
    }

    public long getWindowHandle() {
        return windowHandle;
    }

    public boolean isBugMode() {
        return BUG_MODE;
    }
}
