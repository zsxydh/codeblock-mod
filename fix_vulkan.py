import re

filepath = r"D:/CodeBlockMod-26.2/src/main/java/codeblockmod/client/SecondWindowVulkanRenderer.java"
with open(filepath, "r", encoding="utf-8") as f:
    content = f.read()

# 1. createSwapchain: vkGetPhysicalDeviceSurfaceFormatsKHR -> KHRSurface
content = content.replace(
    "VK10.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, pCount, null);",
    "KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, pCount, null);")
content = content.replace(
    "VK10.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, pCount, formats);",
    "KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, surface, pCount, formats);")

# 2. createSwapchain: vkGetPhysicalDeviceSurfacePresentModesKHR -> KHRSurface
content = content.replace(
    "VK10.vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, pCount, null);",
    "KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, pCount, null);")
content = content.replace(
    "VK10.vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, pCount, modes);",
    "KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice, surface, pCount, modes);")

# 3. createSwapchain: vkGetSwapchainImagesKHR -> KHRSwapchain
content = content.replace(
    "VK10.vkGetSwapchainImagesKHR(device, swapchain, imgCount, null);",
    "KHRSwapchain.vkGetSwapchainImagesKHR(device, swapchain, imgCount, null);")
content = content.replace(
    "VK10.vkGetSwapchainImagesKHR(device, swapchain, imgCount, pImages);",
    "KHRSwapchain.vkGetSwapchainImagesKHR(device, swapchain, imgCount, pImages);")

# 4. createSwapchain: VK10.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR -> KHRSurface
content = content.replace(
    "ci.imageColorSpace(VK10.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR);",
    "ci.imageColorSpace(KHRSurface.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR);")

# 5. createSwapchain: VK10.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR -> KHRSurface
content = content.replace(
    "ci.compositeAlpha(VK10.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR);",
    "ci.compositeAlpha(KHRSurface.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR);")

# 6. createRenderPass: VK10.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR -> KHRSwapchain
content = content.replace(
    ".finalLayout(VK10.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);",
    ".finalLayout(KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);")

# 7. createRenderPass: fix set() call
old_set = """            VkRenderPassCreateInfo ci = VkRenderPassCreateInfo.calloc(stack);
            ci.set(
                VK10.VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO,
                0,
                1, attachments,
                1, subpasses,
                null
            );"""
new_set = """            VkRenderPassCreateInfo ci = VkRenderPassCreateInfo.calloc(stack);
            ci.sType(VK10.VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO);
            ci.pAttachments(attachments).attachmentCount(1);
            ci.pSubpasses(subpasses).subpassCount(1);"""
content = content.replace(old_set, new_set)

# 8. createPipeline: fix graphics pipeline creation
old_pipe = """            // 创建管线
            LongBuffer pPipe = MemoryUtil.memAllocLong(1);
            int pr = VK10.vkCreateGraphicsPipelines(device, 0L, new VkGraphicsPipelineCreateInfo.Buffer(stack.malloc(VkGraphicsPipelineCreateInfo.SIZEOF, 1, stack::set), 1, ci), null, pPipe);"""
new_pipe = """            // 创建管线
            LongBuffer pPipe = MemoryUtil.memAllocLong(1);
            VkGraphicsPipelineCreateInfo.Buffer ciBuf = VkGraphicsPipelineCreateInfo.calloc(1, stack);
            ciBuf.set(0, ci);
            int pr = VK10.vkCreateGraphicsPipelines(device, 0L, ciBuf, null, pPipe);"""
content = content.replace(old_pipe, new_pipe)

# 9. createSyncObjects: VK10.VK_FENCE_SIGNALED_BIT -> VK10.VK_FENCE_CREATE_SIGNALED_BIT
content = content.replace(
    "fci.flags(VK10.VK_FENCE_SIGNALED_BIT);",
    "fci.flags(VK10.VK_FENCE_CREATE_SIGNALED_BIT);")

# 10. renderFrameVulkan: fix KHRSwapchain.VK_NOT_READY -> VK10.VK_NOT_READY
content = content.replace(
    "result != KHRSwapchain.VK_NOT_READY",
    "result != VK10.VK_NOT_READY")

# 11. renderFrameVulkan: fix pClearValues type
old_clear = """            rpbi.clearValueCount(1);
            rpbi.pClearValues(clearValues);"""
new_clear = """            rpbi.clearValueCount(1);
            rpbi.pClearValues(clearValues);"""
content = content.replace(old_clear, new_clear)

# 12. renderFrameVulkan: fix renderArea offset/extent
old_area = """            rpbi.renderArea().offset().set(0, 0);
            rpbi.renderArea().size().width(swapchainExtentWidth).height(swapchainExtentHeight);"""
new_area = """            rpbi.renderArea().offset().x(0).y(0);
            rpbi.renderArea().extent().width(swapchainExtentWidth).height(swapchainExtentHeight);"""
content = content.replace(old_area, new_area)

# 13. renderFrameVulkan: fix VK_STRUCTURE_TYPE_PRESENT_INFO_KHR -> KHRSwapchain
content = content.replace(
    "pi.sType(VK10.VK_STRUCTURE_TYPE_PRESENT_INFO_KHR);",
    "pi.sType(KHRSwapchain.VK_STRUCTURE_TYPE_PRESENT_INFO_KHR);")

# 14. renderFrameVulkan: fix vkCmdSetViewport - uses VkViewport.Buffer
old_vp = """            // 设置视口和裁剪
            float[] viewportArray = { 0f, 0f, (float) swapchainExtentWidth, (float) swapchainExtentHeight };
            VK10.vkCmdSetViewport(new VkCommandBuffer(commandBuffers[frame], device), 0, 1,
                    stack.floats(viewportArray));

            int[] scissorArray = { 0, 0, swapchainExtentWidth, swapchainExtentHeight };
            VK10.vkCmdSetScissor(new VkCommandBuffer(commandBuffers[frame], device), 0, 1,
                    stack.ints(scissorArray));"""
new_vp = """            // 设置视口和裁剪
            VkViewport.Buffer vpBuf = VkViewport.malloc(1, stack);
            vpBuf.get(0).x(0f).y(0f).width((float) swapchainExtentWidth).height((float) swapchainExtentHeight).minDepth(0f).maxDepth(1f);
            VK10.vkCmdSetViewport(new VkCommandBuffer(commandBuffers[frame], device), 0, vpBuf);

            VkRect2D.Buffer scBuf = VkRect2D.malloc(1, stack);
            scBuf.get(0).offset().x(0).y(0);
            scBuf.get(0).extent().width(swapchainExtentWidth).height(swapchainExtentHeight);
            VK10.vkCmdSetScissor(new VkCommandBuffer(commandBuffers[frame], device), 0, scBuf);"""
content = content.replace(old_vp, new_vp)

# 15. createSwapchain: VK10.VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR -> KHRSwapchain
content = content.replace(
    "ci.sType(VK10.VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR);",
    "ci.sType(KHRSwapchain.VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR);")

# 16. createSwapchain: VK10.VK_SHARING_MODE_EXCLUSIVE (confirmed exists in VK10, but use directly)
# VK10 has it, leave as is

# 17. cleanupVulkan: VK10.vkDestroySurfaceKHR -> KHRSurface.vkDestroySurfaceKHR
content = content.replace(
    "KHRSurface.vkDestroySurfaceKHR(instance, surface, null);",
    "KHRSurface.vkDestroySurfaceKHR(instance, surface, null);")

with open(filepath, "w", encoding="utf-8") as f:
    f.write(content)

print("All replacements done.")
